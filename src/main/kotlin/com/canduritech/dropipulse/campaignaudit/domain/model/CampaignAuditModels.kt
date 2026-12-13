package com.canduritech.dropipulse.campaignaudit.domain.model

import com.canduritech.dropipulse.shared.domain.CampaignId
import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.OrderId
import com.canduritech.dropipulse.shared.domain.RiskLevel
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotBlank

data class CampaignOrderAggregate(
    val orderId: OrderId,
    val campaignId: CampaignId,
    @field:NotBlank val productQuery: String,
    val destinationCity: CityName,
    val salePrice: Money,
    val supplierCost: Money,
    val shippingCost: Money,
    val adSpend: Money,
    @field:DecimalMin("0.0") @field:DecimalMax("1.0") val buyerDeliveryRate: Double,
    val synthetic: Boolean
) {
    fun netMargin(): Money =
        salePrice.subtract(supplierCost).subtract(shippingCost).subtract(adSpend)
}

data class AuditVerdict(
    val orderId: OrderId,
    val campaignId: CampaignId,
    val destinationCity: CityName,
    val projectedNetMargin: Money,
    val buyerDeliveryRate: Double,
    val riskLevel: RiskLevel,
    val recommendedAction: String,
    val mcpTrace: String,
    val aiRationale: String,
    val workerThreadName: String
)
