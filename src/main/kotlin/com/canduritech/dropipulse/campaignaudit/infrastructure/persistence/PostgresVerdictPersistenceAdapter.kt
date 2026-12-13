package com.canduritech.dropipulse.campaignaudit.infrastructure.persistence

import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import com.canduritech.dropipulse.campaignaudit.domain.port.VerdictPersistencePort
import com.canduritech.dropipulse.shared.domain.CampaignId
import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.OrderId
import com.canduritech.dropipulse.shared.domain.RiskLevel
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Component
import java.time.Instant

@Component
class PostgresVerdictPersistenceAdapter(
    private val jpaRepository: OrderAuditVerdictJpaRepository
) : VerdictPersistencePort {

    override fun save(verdict: OrderAuditCompletedEvent) {
        val entity = OrderAuditVerdictEntity(
            eventId = verdict.eventId,
            correlationEventId = verdict.correlationEventId,
            orderId = verdict.orderId.value,
            campaignId = verdict.campaignId.value,
            productQuery = verdict.productQuery,
            destinationCity = verdict.destinationCity.value,
            salePrice = verdict.salePrice.scaled(),
            supplierCost = verdict.supplierCost.scaled(),
            shippingCost = verdict.shippingCost.scaled(),
            adSpend = verdict.adSpend.scaled(),
            netMargin = verdict.netMargin.scaled(),
            buyerDeliveryRate = verdict.buyerDeliveryRate,
            riskLevel = verdict.riskLevel.name,
            recommendedAction = verdict.recommendedAction,
            graniteRationale = verdict.graniteRationale,
            recordStatus = "ACTIVE",
            occurredAt = verdict.occurredAt,
            createdAt = Instant.now()
        )
        jpaRepository.save(entity)
    }

    override fun findRecent(limit: Int): List<OrderAuditCompletedEvent> =
        jpaRepository.findAllByOrderByOccurredAtDesc(PageRequest.of(0, limit)).map { entity ->
            OrderAuditCompletedEvent(
                eventId = entity.eventId,
                correlationEventId = entity.correlationEventId,
                occurredAt = entity.occurredAt,
                orderId = OrderId(entity.orderId),
                campaignId = CampaignId(entity.campaignId),
                productQuery = entity.productQuery,
                destinationCity = CityName(entity.destinationCity),
                salePrice = Money(entity.salePrice),
                supplierCost = Money(entity.supplierCost),
                shippingCost = Money(entity.shippingCost),
                adSpend = Money(entity.adSpend),
                netMargin = Money(entity.netMargin),
                buyerDeliveryRate = entity.buyerDeliveryRate,
                riskLevel = RiskLevel.valueOf(entity.riskLevel),
                recommendedAction = entity.recommendedAction,
                graniteRationale = entity.graniteRationale
            )
        }
}
