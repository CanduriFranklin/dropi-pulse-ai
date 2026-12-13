package com.canduritech.dropipulse.campaignaudit.application

import com.canduritech.dropipulse.campaignaudit.application.simulator.SyntheticOrderDatasetProvider
import com.canduritech.dropipulse.campaignaudit.application.usecase.EventDrivenOrderAuditUseCase
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditRequestedEvent
import com.canduritech.dropipulse.campaignaudit.infrastructure.cache.ConcurrentDeduplicationAdapter
import com.canduritech.dropipulse.cataloglogistics.application.service.DropiContextEnricherService
import com.canduritech.dropipulse.cataloglogistics.domain.port.DropiMcpGatewayPort
import com.canduritech.dropipulse.shared.domain.AuditOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

class EventDrivenOrderAuditUseCaseTest {

    @Test
    fun `should deduplicate duplicate events and publish completed verdicts in parallel`() {
        val published = CopyOnWriteArrayList<OrderAuditCompletedEvent>()
        val enricher = DropiContextEnricherService(object : DropiMcpGatewayPort {
            override fun listTools(oauthToken: String?): List<String> = listOf("search_products", "huella_digital_lite")
            override fun callTool(oauthToken: String?, toolName: String, arguments: Map<String, Any>): String =
                "DROPI_MCP:$toolName"
        })

        val useCase = EventDrivenOrderAuditUseCase(
            dropiEnricher = enricher,
            aiReasoning = { prompt -> "[IBM-Granite-3-8B] $prompt" },
            deduplication = ConcurrentDeduplicationAdapter(),
            eventPublisher = { published.add(it) }
        )

        val orders = SyntheticOrderDatasetProvider().defaultBatch()
        val first = OrderAuditRequestedEvent("EVT-1", Instant.now(), orders[0])
        val duplicate = OrderAuditRequestedEvent("EVT-1", Instant.now(), orders[0])
        val second = OrderAuditRequestedEvent("EVT-2", Instant.now(), orders[1])

        val results = useCase.processEventsParallel(listOf(first, duplicate, second))

        assertEquals(3, results.size)
        assertEquals(2, published.size)
        assertEquals(true, results[0] is AuditOutcome.Ok<*>)
        assertEquals(true, results[1] is AuditOutcome.Failed)
        assertEquals(true, results[2] is AuditOutcome.Ok<*>)
    }
}
