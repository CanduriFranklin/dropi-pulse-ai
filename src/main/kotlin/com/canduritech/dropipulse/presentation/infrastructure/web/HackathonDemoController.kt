package com.canduritech.dropipulse.presentation.infrastructure.web

import com.canduritech.dropipulse.campaignaudit.application.simulator.SyntheticOrderDatasetProvider
import com.canduritech.dropipulse.campaignaudit.application.usecase.AuditCampaignBatchUseCase
import com.canduritech.dropipulse.campaignaudit.application.usecase.QueryAuditVerdictsUseCase
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditRequestedEvent
import com.canduritech.dropipulse.campaignaudit.infrastructure.messaging.KafkaAuditMessagingAdapter
import com.canduritech.dropipulse.shared.domain.BatchAuditExecution
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1/hackathon")
class HackathonDemoController(
    private val auditUseCase: AuditCampaignBatchUseCase,
    private val queryVerdictsUseCase: QueryAuditVerdictsUseCase,
    private val datasetProvider: SyntheticOrderDatasetProvider,
    private val kafkaMessaging: KafkaAuditMessagingAdapter
) {

    @GetMapping("/mcp-tools")
    fun mcpTools(): McpToolsResponse = McpToolsResponse(
        solution = "DropiPulse AI — COD Campaign and Delivery Auditor",
        mcpServer = System.getenv("DROPI_MCP_URL")?.takeIf { it.isNotBlank() } ?: "https://mcp.dropi.co/mcp",
        tools = auditUseCase.listMcpTools()
    )

    @GetMapping("/audit-demo")
    fun auditDemo(): BatchAuditExecution =
        auditUseCase.executeDefaultDemoAudit()

    @PostMapping("/kafka-audit-demo")
    fun publishKafkaAuditDemo(): KafkaPublishResponse {
        val batch = datasetProvider.defaultBatch()
        val published = batch.map { agg ->
            val evt = OrderAuditRequestedEvent(
                eventId = UUID.randomUUID().toString(),
                occurredAt = Instant.now(),
                order = agg
            )
            kafkaMessaging.publishRequested(evt)
            PublishedEventSummary(orderId = agg.orderId.value, eventId = evt.eventId)
        }
        return KafkaPublishResponse(
            status = "PUBLISHED_TO_KAFKA",
            topic = System.getenv("KAFKA_TOPIC_REQUESTED")?.takeIf { it.isNotBlank() } ?: "dropi.orders.audit-requested",
            publishedEvents = published
        )
    }

    @GetMapping("/verdicts")
    fun listPersistedVerdicts(
        @RequestParam(defaultValue = "20") limit: Int
    ): List<PersistedVerdictResponse> =
        queryVerdictsUseCase.listRecentVerdicts(limit).map { it.toDto() }

    private fun OrderAuditCompletedEvent.toDto(): PersistedVerdictResponse = PersistedVerdictResponse(
        eventId = eventId,
        correlationEventId = correlationEventId,
        orderId = orderId.value,
        campaignId = campaignId.value,
        destinationCity = destinationCity.value,
        netMargin = netMargin.scaled(),
        buyerDeliveryRate = buyerDeliveryRate,
        riskLevel = riskLevel.name,
        recommendedAction = recommendedAction,
        graniteRationale = graniteRationale,
        occurredAt = occurredAt.toString()
    )
}

data class McpToolsResponse(
    val solution: String,
    val mcpServer: String,
    val tools: List<String>
)

data class PublishedEventSummary(
    val orderId: String,
    val eventId: String
)

data class KafkaPublishResponse(
    val status: String,
    val topic: String,
    val publishedEvents: List<PublishedEventSummary>
)

data class PersistedVerdictResponse(
    val eventId: String,
    val correlationEventId: String,
    val orderId: String,
    val campaignId: String,
    val destinationCity: String,
    val netMargin: BigDecimal,
    val buyerDeliveryRate: Double,
    val riskLevel: String,
    val recommendedAction: String,
    val graniteRationale: String,
    val occurredAt: String
)
