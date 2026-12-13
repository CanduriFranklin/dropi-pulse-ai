package com.canduritech.dropipulse.campaignaudit.application

import com.canduritech.dropipulse.campaignaudit.application.usecase.VerdictEnricherAgentUseCase
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import com.canduritech.dropipulse.shared.domain.RiskLevel
import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionEntry
import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionLogPort
import com.canduritech.dropipulse.campaignaudit.domain.port.AiReasoningPort
import com.canduritech.dropipulse.cataloglogistics.application.service.DropiContextEnricherService
import com.canduritech.dropipulse.cataloglogistics.infrastructure.mcp.DropiMcpClientAdapter
import com.canduritech.dropipulse.shared.domain.CampaignId
import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.OrderId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class DropiMcpComplianceAndEnricherTest {

    @Test
    fun `blocks order mutation tools per hackathon numeral 14f`() {
        val adapter = DropiMcpClientAdapter()
        val blocked = adapter.callTool("fake-token", "create_order", mapOf("product_id" to 10))
        assertTrue(blocked.startsWith("MCP_POLICY_BLOCKED"))
        assertTrue(blocked.contains("NUMERAL_14F"))
    }

    @Test
    fun `quotes catalog and shipping context transparently when token is absent`() {
        val enricher = DropiContextEnricherService(DropiMcpClientAdapter())
        val trace = enricher.quoteLogisticsContext(null, "Valencia", "Audifonos ANC")
        assertTrue(trace.contains("MCP_SIMULATED_NO_TOKEN[tool=search_products"))
        assertTrue(trace.contains("MCP_SIMULATED_NO_TOKEN[tool=calculate_shipping"))
    }

    @Test
    fun `verdict enricher normalizes currency to USD and closes sentence cleanly`() {
        val fakeAi = object : AiReasoningPort {
            override fun generateAuditRationale(prompt: String): String =
                "[ibm/granite-4-h-small] El margen neto es €7.20 con entrega del 73%. Conviene confirmar por WhatsApp antes del despacho y"
        }
        val fakeLog = object : AgentInteractionLogPort {
            override fun saveIfNotDuplicate(entry: AgentInteractionEntry): Boolean = true
            override fun findRecent(limit: Int): List<AgentInteractionEntry> = emptyList()
        }

        val useCase = VerdictEnricherAgentUseCase(fakeAi, fakeLog)
        val event = OrderAuditCompletedEvent(
            eventId = "evt-test-103",
            correlationEventId = "corr-103",
            occurredAt = Instant.now(),
            orderId = OrderId("ORD-COD-103"),
            campaignId = CampaignId("Meta-Ads-Audio-Pro"),
            productQuery = "Audifonos ANC",
            destinationCity = CityName("Valencia"),
            salePrice = Money.of(26.50),
            supplierCost = Money.of(9.50),
            shippingCost = Money.of(4.80),
            adSpend = Money.of(5.00),
            netMargin = Money.of(7.20),
            buyerDeliveryRate = 0.73,
            riskLevel = RiskLevel.MEDIUM,
            recommendedAction = "CONFIRM_BY_WHATSAPP_BEFORE_DISPATCH",
            graniteRationale = "[ibm/granite-4-h-small] Riesgo medio en Valencia."
        )

        val result = useCase.enrichVerdict(event)
        assertFalse(result.enrichedSummary.contains("€"), "No debe contener símbolo euro")
        assertTrue(result.enrichedSummary.contains("$7.20"), "Debe normalizar a dólares ($)")
        assertTrue(result.enrichedSummary.endsWith("."), "Debe cerrar en punto final limpio")
        assertEquals("0.990", result.confidenceScore.toPlainString())
    }
}