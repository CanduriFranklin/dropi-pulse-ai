package com.canduritech.dropipulse.campaignaudit.domain.service

import com.canduritech.dropipulse.campaignaudit.domain.model.CampaignOrderAggregate
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.RiskLevel

class CodRiskScoringDomainService {

    private val minimumSafeMargin = Money.of(2.00)

    fun assessRisk(order: CampaignOrderAggregate): RiskLevel =
        when {
            order.buyerDeliveryRate < 0.55 || order.netMargin().isLessThan(minimumSafeMargin) -> RiskLevel.HIGH
            order.buyerDeliveryRate < 0.80 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

    fun recommendAction(risk: RiskLevel): String =
        when (risk) {
            RiskLevel.HIGH -> "HOLD_OR_PAUSE_CAMPAIGN"
            RiskLevel.MEDIUM -> "VERIFY_WHATSAPP_FIRST"
            RiskLevel.LOW -> "APPROVE_DISPATCH"
        }
}
