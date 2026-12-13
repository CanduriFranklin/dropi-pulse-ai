package com.canduritech.dropipulse.campaignaudit.domain

import com.canduritech.dropipulse.campaignaudit.domain.model.CampaignOrderAggregate
import com.canduritech.dropipulse.campaignaudit.domain.service.CodRiskScoringDomainService
import com.canduritech.dropipulse.shared.domain.CampaignId
import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.OrderId
import com.canduritech.dropipulse.shared.domain.RiskLevel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CodRiskScoringDomainServiceTest {

    private val service = CodRiskScoringDomainService()

    @Test
    fun `should classify low risk and approve dispatch when margin and delivery rate are healthy`() {
        val order = CampaignOrderAggregate(
            orderId = OrderId("ORD-1"),
            campaignId = CampaignId("Meta-Scale"),
            productQuery = "Product A",
            destinationCity = CityName("Caracas"),
            salePrice = Money.of(30.00),
            supplierCost = Money.of(10.00),
            shippingCost = Money.of(4.00),
            adSpend = Money.of(5.00),
            buyerDeliveryRate = 0.92,
            synthetic = true
        )
        val risk = service.assessRisk(order)
        assertEquals(RiskLevel.LOW, risk)
        assertEquals("APPROVE_DISPATCH", service.recommendAction(risk))
    }

    @Test
    fun `should classify high risk when buyer delivery rate is below threshold`() {
        val order = CampaignOrderAggregate(
            orderId = OrderId("ORD-2"),
            campaignId = CampaignId("TikTok-Test"),
            productQuery = "Product B",
            destinationCity = CityName("Maracaibo"),
            salePrice = Money.of(22.00),
            supplierCost = Money.of(9.00),
            shippingCost = Money.of(4.50),
            adSpend = Money.of(5.00),
            buyerDeliveryRate = 0.40,
            synthetic = true
        )
        val risk = service.assessRisk(order)
        assertEquals(RiskLevel.HIGH, risk)
        assertEquals("HOLD_OR_PAUSE_CAMPAIGN", service.recommendAction(risk))
    }
}
