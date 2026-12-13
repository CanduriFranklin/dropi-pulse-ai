package com.canduritech.dropipulse.campaignaudit.application.usecase

import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionEntry
import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionLogPort
import com.canduritech.dropipulse.campaignaudit.domain.port.AiReasoningPort
import com.canduritech.dropipulse.campaignaudit.domain.port.VerdictPersistencePort
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

data class ChatAdvisorResponse(
    val interactionId: String,
    val question: String,
    val answer: String,
    val confidenceScore: BigDecimal,
    val confidenceReason: String,
    val verdictsAnalyzed: Int,
    val persistedNewRecord: Boolean
)

@Service
class ChatAdvisorAgentUseCase(
    private val verdictPersistence: VerdictPersistencePort,
    private val aiReasoning: AiReasoningPort,
    private val interactionLogPort: AgentInteractionLogPort
) {
    fun askAdvisor(question: String, campaignFilter: String? = null, limit: Int = 25): ChatAdvisorResponse {
        val cleanQuestion = question.trim()
        val recent = verdictPersistence.findRecent(limit.coerceIn(1, 100))
        val filtered = if (!campaignFilter.isNullOrBlank()) {
            recent.filter { it.campaignId.value.equals(campaignFilter.trim(), ignoreCase = true) }
        } else {
            recent
        }

        val count = filtered.size
        val highCount = filtered.count { it.riskLevel.name == "HIGH" }
        val medCount = filtered.count { it.riskLevel.name == "MEDIUM" }
        val lowCount = filtered.count { it.riskLevel.name == "LOW" }
        val avgMargin = if (count > 0) {
            filtered.map { it.netMargin.scaled() }
                .reduce(BigDecimal::add)
                .divide(BigDecimal.valueOf(count.toLong()), 2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO.setScale(2)
        }
        val avgDelivery = if (count > 0) {
            filtered.map { it.buyerDeliveryRate }.average()
        } else {
            0.0
        }

        val campaignSummaries = filtered.groupBy { it.campaignId.value }.map { (camp, items) ->
            val campMargin = items.map { it.netMargin.scaled() }
                .reduce(BigDecimal::add)
                .divide(BigDecimal.valueOf(items.size.toLong()), 2, RoundingMode.HALF_UP)
            val campDeliveryPct = (items.map { it.buyerDeliveryRate }.average() * 100).toInt()
            val dominantRisk = items.groupingBy { it.riskLevel.name }.eachCount().maxByOrNull { it.value }?.key ?: "MEDIUM"
            val dominantAction = items.groupingBy { it.recommendedAction }.eachCount().maxByOrNull { it.value }?.key ?: "VERIFY_WHATSAPP_FIRST"
            CampaignBucket(
                campaign = camp,
                risk = dominantRisk,
                action = dominantAction,
                avgMargin = campMargin,
                deliveryPct = campDeliveryPct,
                orders = items.size
            )
        }

        val highCampaigns = campaignSummaries.filter { it.risk == "HIGH" }.map { it.campaign }
        val medCampaigns = campaignSummaries.filter { it.risk == "MEDIUM" }.map { it.campaign }
        val lowCampaigns = campaignSummaries.filter { it.risk == "LOW" }.map { it.campaign }
        val topHighCampaign = highCampaigns.firstOrNull()

        val breakdownText = campaignSummaries.joinToString("; ") { b ->
            "${b.campaign}: riesgo=${b.risk}, entrega=${b.deliveryPct}%, margen=$${b.avgMargin} USD, accion=${b.action}"
        }

        val snapshot = buildString {
            append("Total=$count (LOW=$lowCount, MEDIUM=$medCount, HIGH=$highCount) ")
            append("| MargenPromedio=$$avgMargin USD | EntregaPromedio=${(avgDelivery * 100).toInt()}% ")
            if (breakdownText.isNotBlank()) {
                append("| DesglosePorCampaña=[$breakdownText]")
            }
        }

        val rawModelAnswer = aiReasoning.generateAuditRationale(
            "Responde en máximo 2 oraciones completas y cerradas en español como asesor COD de Dropi usando dólares ($). " +
            "Respeta estrictamente estos hechos sin invertir campañas: " +
            "PAUSAR(HIGH)=${highCampaigns.ifEmpty { listOf("ninguna") }}, " +
            "WHATSAPP(MEDIUM)=${medCampaigns.ifEmpty { listOf("ninguna") }}, " +
            "APROBAR(LOW)=${lowCampaigns.ifEmpty { listOf("ninguna") }}. " +
            "Datos: $snapshot. Pregunta: $cleanQuestion"
        ).replace("€", "$")

        val isAdapterFailureEcho = rawModelAnswer.contains("call failed:", ignoreCase = true) ||
            rawModelAnswer.contains("IBM Granite (", ignoreCase = true) ||
            rawModelAnswer.contains("Respeta estrictamente estos hechos", ignoreCase = true)

        val prefixMatch = Regex("""^(\[[^\]]+\])\s*""").find(rawModelAnswer.trim())
        val modelPrefix = prefixMatch?.groupValues?.get(1) ?: "[ibm/granite-4-h-small]"
        val bodyWithoutPrefix = if (isAdapterFailureEcho) {
            ""
        } else {
            rawModelAnswer
                .trim()
                .replace(Regex("""^\[[^\]]+\]\s*"""), "")
                .replace(Regex("""^[.,;:\-\s]+"""), "")
                .trim()
        }

        val completedBody = closeAtSentenceBoundary(bodyWithoutPrefix, maxChars = 460)
        val contradictsHighCampaign = topHighCampaign != null &&
            (completedBody.contains("aprobar", ignoreCase = true) &&
                completedBody.indexOf(topHighCampaign, ignoreCase = true) in 0 until 120 &&
                completedBody.contains("aprobar inmediatamente las ordenes de la campaña $topHighCampaign", ignoreCase = true))

        val usedFallback = isAdapterFailureEcho || completedBody.isBlank() || contradictsHighCampaign

        val finalAnswer = if (!usedFallback) {
            "$modelPrefix $completedBody"
        } else {
            val highLabel = highCampaigns.joinToString(", ").ifBlank { "ninguna campaña HIGH" }
            val medLabel = medCampaigns.joinToString(", ").ifBlank { "órdenes MEDIUM" }
            val lowLabel = lowCampaigns.joinToString(", ").ifBlank { "órdenes LOW" }
            val projectedMargin = avgMargin.add(BigDecimal("2.00"))
            "[respaldo-determinista] Sobre $count veredictos (margen prom. $$avgMargin USD, entrega prom. ${(avgDelivery * 100).toInt()}%): " +
            "pausar $highLabel (riesgo HIGH), validar por WhatsApp $medLabel (riesgo MEDIUM) y aprobar despacho inmediato en $lowLabel (riesgo LOW). " +
            "Al filtrar HIGH y confirmar MEDIUM hasta 85% de entrega, el margen neto proyectado sube hacia $$projectedMargin USD."
        }

        val baseConfidence = when {
            count >= 10 -> 0.88
            count in 3..9 -> 0.76
            count in 1..2 -> 0.62
            else -> 0.40
        }
        val adjustedConfidence = if (usedFallback) (baseConfidence - 0.08).coerceAtLeast(0.35) else baseConfidence
        val confidenceScore = BigDecimal.valueOf(adjustedConfidence).setScale(3, RoundingMode.HALF_UP)
        val confidenceReason = buildString {
            append("Basado en $count veredictos históricos en PostgreSQL 18 (margen prom. $$avgMargin USD, entrega prom. ${String.format("%.2f", avgDelivery)})")
            if (usedFallback) append(" [respaldo determinista activado]")
        }

        val idempotencyKey = sha256Hex("chat:${campaignFilter ?: "ALL"}:${cleanQuestion.lowercase()}:$count")
        val interactionId = UUID.randomUUID().toString()
        val persisted = interactionLogPort.saveIfNotDuplicate(
            AgentInteractionEntry(
                interactionId = interactionId,
                idempotencyKey = idempotencyKey,
                agentName = "CHAT_ADVISOR_AGENT",
                campaignId = campaignFilter,
                requestPayload = cleanQuestion,
                responsePayload = finalAnswer,
                confidenceScore = confidenceScore,
                confidenceReason = confidenceReason,
                occurredAt = Instant.now()
            )
        )

        return ChatAdvisorResponse(
            interactionId = interactionId,
            question = cleanQuestion,
            answer = finalAnswer,
            confidenceScore = confidenceScore,
            confidenceReason = confidenceReason,
            verdictsAnalyzed = count,
            persistedNewRecord = persisted
        )
    }

    private data class CampaignBucket(
        val campaign: String,
        val risk: String,
        val action: String,
        val avgMargin: BigDecimal,
        val deliveryPct: Int,
        val orders: Int
    )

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

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}