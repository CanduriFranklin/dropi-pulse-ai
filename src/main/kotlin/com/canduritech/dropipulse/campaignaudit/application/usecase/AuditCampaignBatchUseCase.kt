package com.canduritech.dropipulse.campaignaudit.application.usecase

import com.canduritech.dropipulse.campaignaudit.application.simulator.SyntheticOrderDatasetProvider
import com.canduritech.dropipulse.campaignaudit.domain.model.AuditVerdict
import com.canduritech.dropipulse.campaignaudit.domain.model.CampaignOrderAggregate
import com.canduritech.dropipulse.campaignaudit.domain.port.AiReasoningPort
import com.canduritech.dropipulse.campaignaudit.domain.service.CodRiskScoringDomainService
import com.canduritech.dropipulse.cataloglogistics.application.service.DropiContextEnricherService
import com.canduritech.dropipulse.shared.domain.AuditOutcome
import com.canduritech.dropipulse.shared.domain.BatchAuditExecution
import com.canduritech.dropipulse.shared.domain.OrderId
import org.springframework.stereotype.Service
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

@Service
class AuditCampaignBatchUseCase(
    private val dropiEnricher: DropiContextEnricherService,
    private val aiReasoning: AiReasoningPort,
    private val datasetProvider: SyntheticOrderDatasetProvider,
    private val maxConcurrentIoPermits: Int = 16,
    private val perOrderTimeoutSeconds: Long = 12
) {
    private val scoringService = CodRiskScoringDomainService()
    private val ioSemaphore = Semaphore(maxConcurrentIoPermits)

    fun listMcpTools(): List<String> =
        dropiEnricher.discoverMcpCapabilities(System.getenv("DROPI_MCP_TOKEN"))

    fun executeDefaultDemoAudit(): BatchAuditExecution =
        auditOrdersParallel(datasetProvider.defaultBatch())

    fun auditOrdersParallel(orders: List<CampaignOrderAggregate>): BatchAuditExecution {
        val token = System.getenv("DROPI_MCP_TOKEN")
        val startNs = System.nanoTime()

        Executors.newVirtualThreadPerTaskExecutor().use { executor ->
            val futures: List<CompletableFuture<AuditOutcome<AuditVerdict>>> = orders.map { order ->
                CompletableFuture.supplyAsync({
                    evaluateWithPermit(order, token)
                }, executor).completeOnTimeout(
                    AuditOutcome.Failed(order.orderId, "TIMEOUT_EXCEEDED_${perOrderTimeoutSeconds}S"),
                    perOrderTimeoutSeconds,
                    TimeUnit.SECONDS
                )
            }

            val outcomes = futures.map { future ->
                try {
                    future.get()
                } catch (ex: Exception) {
                    AuditOutcome.Failed(OrderId("UNKNOWN"), ex.message ?: "UNEXPECTED_CONCURRENCY_ERROR")
                }
            }

            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000
            val okCount = outcomes.count { it is AuditOutcome.Ok }
            val failCount = outcomes.count { it is AuditOutcome.Failed }

            return BatchAuditExecution(
                verdicts = outcomes,
                totalRequested = orders.size,
                succeededCount = okCount,
                failedCount = failCount,
                elapsedMs = elapsedMs
            )
        }
    }

    private fun evaluateWithPermit(order: CampaignOrderAggregate, token: String?): AuditOutcome<AuditVerdict> {
        ioSemaphore.acquire()
        return try {
            val threadLabel = Thread.currentThread().toString()
            val mcpTrace = dropiEnricher.quoteLogisticsContext(
                oauthToken = token,
                destinationCity = order.destinationCity.value,
                productQuery = order.productQuery
            )
            val risk = scoringService.assessRisk(order)
            val action = scoringService.recommendAction(risk)
            val netMargin = order.netMargin()

            val prompt = buildString {
                append("Order ${order.orderId.value} | Campaign ${order.campaignId.value} ")
                append("| City ${order.destinationCity.value} | NetMargin $${netMargin.scaled().toPlainString()} USD ")
                append("| DeliveryRate ${(order.buyerDeliveryRate * 100).toInt()}% | Action $action | MCP $mcpTrace")
            }
            val rationale = aiReasoning.generateAuditRationale(prompt)

            AuditOutcome.Ok(
                AuditVerdict(
                    orderId = order.orderId,
                    campaignId = order.campaignId,
                    destinationCity = order.destinationCity,
                    projectedNetMargin = netMargin,
                    buyerDeliveryRate = order.buyerDeliveryRate,
                    riskLevel = risk,
                    recommendedAction = action,
                    mcpTrace = mcpTrace,
                    aiRationale = rationale,
                    workerThreadName = threadLabel
                )
            )
        } catch (ex: Exception) {
            AuditOutcome.Failed(order.orderId, ex.message ?: "AUDIT_EVALUATION_FAILED")
        } finally {
            ioSemaphore.release()
        }
    }
}