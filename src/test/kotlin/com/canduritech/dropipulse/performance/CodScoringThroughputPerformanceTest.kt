package com.canduritech.dropipulse.performance

import com.canduritech.dropipulse.campaignaudit.application.simulator.SyntheticOrderDatasetProvider
import com.canduritech.dropipulse.campaignaudit.application.usecase.AuditCampaignBatchUseCase
import com.canduritech.dropipulse.campaignaudit.domain.model.CampaignOrderAggregate
import com.canduritech.dropipulse.cataloglogistics.application.service.DropiContextEnricherService
import com.canduritech.dropipulse.cataloglogistics.domain.port.DropiMcpGatewayPort
import com.canduritech.dropipulse.shared.domain.CampaignId
import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.OrderId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CodScoringThroughputPerformanceTest {

    @Test
    fun `should audit five thousand orders in parallel using virtual threads under three seconds`() {
        val enricher = DropiContextEnricherService(object : DropiMcpGatewayPort {
            override fun listTools(oauthToken: String?): List<String> = listOf("search_products")
            override fun callTool(oauthToken: String?, toolName: String, arguments: Map<String, Any>): String =
                "FAST_MCP:$toolName"
        })
        val useCase = AuditCampaignBatchUseCase(
            dropiEnricher = enricher,
            aiReasoning = { "FAST_AI_RATIONALE" },
            datasetProvider = SyntheticOrderDatasetProvider(),
            maxConcurrentIoPermits = 64,
            perOrderTimeoutSeconds = 5
        )

        val batch = (0 until 5_000).map { idx ->
            CampaignOrderAggregate(
                orderId = OrderId("PERF-$idx"),
                campaignId = CampaignId("Camp-${idx % 20}"),
                productQuery = "Sku-$idx",
                destinationCity = CityName("Caracas"),
                salePrice = Money.of(28.00),
                supplierCost = Money.of(10.00),
                shippingCost = Money.of(4.00),
                adSpend = Money.of(4.50),
                buyerDeliveryRate = (idx % 10) / 10.0,
                synthetic = true
            )
        }

        val result = useCase.auditOrdersParallel(batch)
        println(
            "VirtualThreads audit: total=${result.totalRequested}, ok=${result.succeededCount}, " +
                "fail=${result.failedCount}, elapsedMs=${result.elapsedMs}ms"
        )
        assertEquals(5_000, result.succeededCount)
        assertEquals(0, result.failedCount)
        assertTrue(result.elapsedMs < 3_000, "Expected <3000ms, got ${result.elapsedMs}ms")
    }
}
