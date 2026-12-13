package com.canduritech.dropipulse.campaignaudit.application.usecase

import com.canduritech.dropipulse.campaignaudit.domain.event.AuditEventPublisherPort
import com.canduritech.dropipulse.campaignaudit.domain.event.EventDeduplicationPort
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditRequestedEvent
import com.canduritech.dropipulse.campaignaudit.domain.model.AuditVerdict
import com.canduritech.dropipulse.campaignaudit.domain.port.AiReasoningPort
import com.canduritech.dropipulse.campaignaudit.domain.service.CodRiskScoringDomainService
import com.canduritech.dropipulse.cataloglogistics.application.service.DropiContextEnricherService
import com.canduritech.dropipulse.shared.domain.AuditOutcome
import com.canduritech.dropipulse.shared.domain.OrderId
import org.springframework.context.ApplicationEventPublisher
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

class EventDrivenOrderAuditUseCase(
    private val dropiEnricher: DropiContextEnricherService,
    private val aiReasoning: AiReasoningPort,
    private val deduplication: EventDeduplicationPort,
    private val eventPublisher: AuditEventPublisherPort,
    private val applicationEventPublisher: ApplicationEventPublisher? = null,
    private val maxConcurrentIoPermits: Int = 16,
    private val perOrderTimeoutSeconds: Long = 12
) {
    private val scoringService = CodRiskScoringDomainService()
    private val ioSemaphore = Semaphore(maxConcurrentIoPermits)

    fun processEventsParallel(events: List<OrderAuditRequestedEvent>): List<AuditOutcome<OrderAuditCompletedEvent>> {
        val token = System.getenv("DROPI_MCP_TOKEN")

        Executors.newVirtualThreadPerTaskExecutor().use { executor ->
            val futures: List<CompletableFuture<AuditOutcome<OrderAuditCompletedEvent>>> = events.map { evt ->
                CompletableFuture.supplyAsync({
                    handleSingleEvent(evt, token)
                }, executor).completeOnTimeout(
                    AuditOutcome.Failed(evt.order.orderId, "EVENT_TIMEOUT_${perOrderTimeoutSeconds}S"),
                    perOrderTimeoutSeconds,
                    TimeUnit.SECONDS
                )
            }

            return futures.map { future ->
                try {
                    future.get()
                } catch (ex: Exception) {
                    AuditOutcome.Failed(OrderId("UNKNOWN"), ex.message ?: "EVENT_WORKER_ERROR")
                }
            }
        }
    }

    private fun handleSingleEvent(
        evt: OrderAuditRequestedEvent,
        token: String?
    ): AuditOutcome<OrderAuditCompletedEvent> {
        val dedupKey = "${evt.order.orderId.value}:${evt.eventId}"
        if (!deduplication.markIfFirstSeen(dedupKey)) {
            return AuditOutcome.Failed(evt.order.orderId, "DUPLICATE_EVENT_SKIPPED")
        }

        ioSemaphore.acquire()
        return try {
            val threadLabel = Thread.currentThread().toString()
            val mcpTrace = dropiEnricher.quoteLogisticsContext(
                oauthToken = token,
                destinationCity = evt.order.destinationCity.value,
                productQuery = evt.order.productQuery
            )
            val risk = scoringService.assessRisk(evt.order)
            val action = scoringService.recommendAction(risk)
            val netMargin = evt.order.netMargin()

            val prompt = buildString {
                append("Order ${evt.order.orderId.value} | Campaign ${evt.order.campaignId.value} ")
                append("| City ${evt.order.destinationCity.value} | NetMargin $${netMargin.scaled().toPlainString()} USD ")
                append("| DeliveryRate ${(evt.order.buyerDeliveryRate * 100).toInt()}% | Action $action | MCP $mcpTrace")
            }
            val graniteRationale = aiReasoning.generateAuditRationale(prompt)

            val verdict = AuditVerdict(
                orderId = evt.order.orderId,
                campaignId = evt.order.campaignId,
                destinationCity = evt.order.destinationCity,
                projectedNetMargin = netMargin,
                buyerDeliveryRate = evt.order.buyerDeliveryRate,
                riskLevel = risk,
                recommendedAction = action,
                mcpTrace = mcpTrace,
                aiRationale = graniteRationale,
                workerThreadName = threadLabel
            )

            val completedEvent = OrderAuditCompletedEvent(
                eventId = UUID.randomUUID().toString(),
                correlationEventId = evt.eventId,
                occurredAt = Instant.now(),
                orderId = verdict.orderId,
                campaignId = verdict.campaignId,
                productQuery = evt.order.productQuery,
                destinationCity = verdict.destinationCity,
                salePrice = evt.order.salePrice,
                supplierCost = evt.order.supplierCost,
                shippingCost = evt.order.shippingCost,
                adSpend = evt.order.adSpend,
                netMargin = verdict.projectedNetMargin,
                buyerDeliveryRate = verdict.buyerDeliveryRate,
                riskLevel = verdict.riskLevel,
                recommendedAction = verdict.recommendedAction,
                graniteRationale = verdict.aiRationale
            )

            eventPublisher.publishCompleted(completedEvent)
            applicationEventPublisher?.publishEvent(completedEvent)
            AuditOutcome.Ok(completedEvent)
        } catch (ex: Exception) {
            AuditOutcome.Failed(evt.order.orderId, ex.message ?: "EVENT_AUDIT_FAILED")
        } finally {
            ioSemaphore.release()
        }
    }
}