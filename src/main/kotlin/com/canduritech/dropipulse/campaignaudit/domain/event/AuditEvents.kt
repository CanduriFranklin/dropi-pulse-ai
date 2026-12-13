package com.canduritech.dropipulse.campaignaudit.domain.event

import com.canduritech.dropipulse.campaignaudit.domain.model.CampaignOrderAggregate
import com.canduritech.dropipulse.shared.domain.CampaignId
import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.OrderId
import com.canduritech.dropipulse.shared.domain.RiskLevel
import java.time.Instant

data class OrderAuditRequestedEvent(
    val eventId: String,
    val occurredAt: Instant,
    val order: CampaignOrderAggregate
)

data class OrderAuditCompletedEvent(
    val eventId: String,
    val correlationEventId: String,
    val occurredAt: Instant,
    val orderId: OrderId,
    val campaignId: CampaignId,
    val productQuery: String,
    val destinationCity: CityName,
    val salePrice: Money,
    val supplierCost: Money,
    val shippingCost: Money,
    val adSpend: Money,
    val netMargin: Money,
    val buyerDeliveryRate: Double,
    val riskLevel: RiskLevel,
    val recommendedAction: String,
    val graniteRationale: String
)

fun interface EventDeduplicationPort {
    fun markIfFirstSeen(eventKey: String): Boolean
}

fun interface AuditEventPublisherPort {
    fun publishCompleted(event: OrderAuditCompletedEvent)
}
