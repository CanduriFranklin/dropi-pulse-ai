package com.canduritech.dropipulse.campaignaudit.infrastructure.messaging

import com.canduritech.dropipulse.campaignaudit.application.usecase.EventDrivenOrderAuditUseCase
import com.canduritech.dropipulse.campaignaudit.domain.event.AuditEventPublisherPort
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditRequestedEvent
import com.canduritech.dropipulse.campaignaudit.domain.model.CampaignOrderAggregate
import com.canduritech.dropipulse.campaignaudit.domain.port.VerdictPersistencePort
import com.canduritech.dropipulse.shared.domain.CampaignId
import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.OrderId
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component
import java.time.Instant

@Component
class KafkaAuditMessagingAdapter(
    private val kafkaTemplate: KafkaTemplate<String, String>,
    private val verdictPersistence: VerdictPersistencePort,
    private val eventDrivenUseCaseProvider: ObjectProvider<EventDrivenOrderAuditUseCase>
) : AuditEventPublisherPort {

    private val logger = LoggerFactory.getLogger(javaClass)
    private val objectMapper = ObjectMapper()
    private val topicRequested = System.getenv("KAFKA_TOPIC_REQUESTED")?.takeIf { it.isNotBlank() } ?: "dropi.orders.audit-requested"
    private val topicCompleted = System.getenv("KAFKA_TOPIC_COMPLETED")?.takeIf { it.isNotBlank() } ?: "dropi.orders.audit-completed"

    fun publishRequested(event: OrderAuditRequestedEvent) {
        val payloadMap = mapOf(
            "eventId" to event.eventId,
            "occurredAt" to event.occurredAt.toString(),
            "orderId" to event.order.orderId.value,
            "campaignId" to event.order.campaignId.value,
            "productQuery" to event.order.productQuery,
            "destinationCity" to event.order.destinationCity.value,
            "salePrice" to event.order.salePrice.scaled().toPlainString(),
            "supplierCost" to event.order.supplierCost.scaled().toPlainString(),
            "shippingCost" to event.order.shippingCost.scaled().toPlainString(),
            "adSpend" to event.order.adSpend.scaled().toPlainString(),
            "buyerDeliveryRate" to event.order.buyerDeliveryRate,
            "synthetic" to event.order.synthetic
        )
        kafkaTemplate.send(topicRequested, event.order.orderId.value, objectMapper.writeValueAsString(payloadMap))
        logger.info("Published OrderAuditRequestedEvent topic={} orderId={}", topicRequested, event.order.orderId.value)
    }

    override fun publishCompleted(event: OrderAuditCompletedEvent) {
        verdictPersistence.save(event)

        val payloadMap = mapOf(
            "eventId" to event.eventId,
            "correlationEventId" to event.correlationEventId,
            "occurredAt" to event.occurredAt.toString(),
            "orderId" to event.orderId.value,
            "campaignId" to event.campaignId.value,
            "destinationCity" to event.destinationCity.value,
            "netMargin" to event.netMargin.scaled().toPlainString(),
            "buyerDeliveryRate" to event.buyerDeliveryRate,
            "riskLevel" to event.riskLevel.name,
            "recommendedAction" to event.recommendedAction,
            "graniteRationale" to event.graniteRationale
        )
        kafkaTemplate.send(topicCompleted, event.orderId.value, objectMapper.writeValueAsString(payloadMap))
        logger.info("Persisted & published OrderAuditCompletedEvent topic={} orderId={}", topicCompleted, event.orderId.value)
    }

    @KafkaListener(
        topics = ["#{systemEnvironment['KAFKA_TOPIC_REQUESTED'] ?: 'dropi.orders.audit-requested'}"],
        groupId = "#{systemEnvironment['KAFKA_CONSUMER_GROUP_ID'] ?: 'dropi-pulse-audit-workers'}"
    )
    fun consumeAuditRequested(rawMessage: String) {
        try {
            val node = objectMapper.readTree(rawMessage)
            val eventId = node.path("eventId").asText().trim()
            val orderId = node.path("orderId").asText().trim()
            require(eventId.isNotBlank() && eventId.length <= 64) { "Invalid eventId" }
            require(orderId.isNotBlank() && orderId.length <= 64) { "Invalid orderId" }

            val evt = OrderAuditRequestedEvent(
                eventId = eventId,
                occurredAt = Instant.parse(node.path("occurredAt").asText()),
                order = CampaignOrderAggregate(
                    orderId = OrderId(orderId),
                    campaignId = CampaignId(node.path("campaignId").asText().trim().take(128)),
                    productQuery = node.path("productQuery").asText().trim().take(200),
                    destinationCity = CityName(node.path("destinationCity").asText().trim().take(128)),
                    salePrice = Money.of(node.path("salePrice").asText().toDouble()),
                    supplierCost = Money.of(node.path("supplierCost").asText().toDouble()),
                    shippingCost = Money.of(node.path("shippingCost").asText().toDouble()),
                    adSpend = Money.of(node.path("adSpend").asText().toDouble()),
                    buyerDeliveryRate = node.path("buyerDeliveryRate").asDouble().coerceIn(0.0, 1.0),
                    synthetic = node.path("synthetic").asBoolean(true)
                )
            )
            eventDrivenUseCaseProvider.getObject().processEventsParallel(listOf(evt))
        } catch (ex: Exception) {
            logger.warn("Rejected malformed inbound Kafka message: {}", ex.javaClass.simpleName)
        }
    }
}
