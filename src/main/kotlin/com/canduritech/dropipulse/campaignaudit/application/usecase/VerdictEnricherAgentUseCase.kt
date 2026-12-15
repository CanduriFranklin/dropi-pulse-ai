package com.canduritech.dropipulse.campaignaudit.application.usecase

import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionEntry
import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionLogPort
import com.canduritech.dropipulse.campaignaudit.domain.port.AiReasoningPort
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

data class EnrichedVerdictResult(
    val interactionId: String,
    val orderId: String,
    val campaignId: String,
    val enrichedSummary: String,
    val confidenceScore: BigDecimal,
    val confidenceReason: String,
    val persistedNewRecord: Boolean
)

@Service
class VerdictEnricherAgentUseCase(
    private val aiReasoning: AiReasoningPort,
    private val interactionLogPort: AgentInteractionLogPort
) {
    fun enrichVerdict(event: OrderAuditCompletedEvent): EnrichedVerdictResult {
        val dedupKey = "enrich:${event.eventId}"
        val marginVal = event.netMargin.scaled()
        val deliveryRate = event.buyerDeliveryRate.coerceIn(0.0, 1.0)
        val deliveryRatePct = (deliveryRate * 100).toInt()

        val coherentWithRisk = when (event.riskLevel.name) {
            "LOW" -> marginVal >= BigDecimal("5.00") && deliveryRate >= 0.80
            "MEDIUM" -> marginVal > BigDecimal.ZERO && deliveryRate in 0.55..0.85
            "HIGH" -> marginVal <= BigDecimal("2.00") || deliveryRate < 0.60
            else -> false
        }

        val rationaleNonEmpty = event.graniteRationale.removePrefix("[ibm/granite-4-h-small]").isNotBlank()
        var score = 0.65
        if (coherentWithRisk) score += 0.20
        if (rationaleNonEmpty) score += 0.10
        if (event.productQuery.isNotBlank()) score += 0.05

        val confidenceScore = BigDecimal.valueOf(score.coerceIn(0.10, 0.99))
            .setScale(3, RoundingMode.HALF_UP)

        val confidenceReason = buildString {
            append("Coherencia reglas/riesgo=")
            append(if (coherentWithRisk) "OK" else "REVISAR")
            append("; dictamen_ia=")
            append(if (rationaleNonEmpty) "PRESENTE" else "RESPALDO")
            append("; entrega=$deliveryRatePct%")
        }

        val requestSummary =
            "Enrich order=${event.orderId.value} campaign=${event.campaignId.value} " +
            "city=${event.destinationCity.value} netMarginUSD=$${marginVal.toPlainString()} " +
            "deliveryRatePct=${deliveryRatePct}% risk=${event.riskLevel.name} action=${event.recommendedAction}"

        val rawNotes = aiReasoning.generateAuditRationale(
            "Enriquece en 1 o 2 oraciones completas y cerradas en español el veredicto COD y su impacto de caja en dólares ($), aclarando que deliveryRatePct es porcentaje de entrega y no dinero: $requestSummary"
        ).replace("€", "$").trim()

        val aiNotes = closeAtSentenceBoundary(rawNotes, maxChars = 420)
        val enrichedSummary =
            "[$confidenceScore] ${event.orderId.value} (${event.recommendedAction}): $aiNotes"

        val interactionId = UUID.randomUUID().toString()
        val persisted = interactionLogPort.saveIfNotDuplicate(
            AgentInteractionEntry(
                interactionId = interactionId,
                idempotencyKey = dedupKey,
                agentName = "VERDICT_ENRICHER_AGENT",
                orderId = event.orderId.value,
                campaignId = event.campaignId.value,
                requestPayload = requestSummary,
                responsePayload = enrichedSummary,
                confidenceScore = confidenceScore,
                confidenceReason = confidenceReason,
                occurredAt = Instant.now()
            )
        )

        return EnrichedVerdictResult(
            interactionId = interactionId,
            orderId = event.orderId.value,
            campaignId = event.campaignId.value,
            enrichedSummary = enrichedSummary,
            confidenceScore = confidenceScore,
            confidenceReason = confidenceReason,
            persistedNewRecord = persisted
        )
    }

    private fun closeAtSentenceBoundary(text: String, maxChars: Int): String {
        if (text.isBlank()) return ""
        val trimmed = text.trim()
        val slice = if (trimmed.length <= maxChars) trimmed else trimmed.take(maxChars)
        val endPunctRegex = Regex("""(?<!\d)[.!?](?!\d)""")
        val validEnd = endPunctRegex.findAll(slice).lastOrNull { match ->
            val idx = match.range.first
            if (idx < 45) return@lastOrNull false
            val before = slice.substring(0, idx).trimEnd()
            val lastWord = before.takeLastWhile { it.isLetter() }
            lastWord.length >= 4
        }

        val candidate = if (validEnd != null) {
            slice.substring(0, validEnd.range.last + 1).trim()
        } else {
            val lastSpace = slice.lastIndexOf(' ')
            if (lastSpace > 25) slice.substring(0, lastSpace).trim() else slice.trim()
        }

        val cleanedTail = candidate
            .replace(Regex("""(?i)\b(y|e|o|u|de|del|la|el|los|las|en|por|para|con|sin|al|se|es|un|una)[.!?]*$"""), "")
            .trim()
            .trimEnd(',', ';', ':')
            .trim()
        if (cleanedTail.isBlank()) return ""
        return if (cleanedTail.endsWith(".") || cleanedTail.endsWith("!") || cleanedTail.endsWith("?")) {
            cleanedTail
        } else {
            "$cleanedTail."
        }
    }
}
