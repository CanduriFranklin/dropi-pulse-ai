package com.canduritech.dropipulse.campaignaudit.infrastructure.persistence

import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionEntry
import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionLogPort
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.util.UUID

@Component
class PostgresAgentInteractionLogAdapter(
    private val repository: AgentInteractionLogJpaRepository
) : AgentInteractionLogPort {

    override fun saveIfNotDuplicate(entry: AgentInteractionEntry): Boolean {
        if (repository.existsByIdempotencyKey(entry.idempotencyKey)) {
            return false
        }
        return try {
            repository.save(
                AgentInteractionLogEntity(
                    interactionId = entry.interactionId.ifBlank { UUID.randomUUID().toString() },
                    idempotencyKey = entry.idempotencyKey,
                    agentName = entry.agentName,
                    orderId = entry.orderId,
                    campaignId = entry.campaignId,
                    requestPayload = entry.requestPayload,
                    responsePayload = entry.responsePayload,
                    confidenceScore = entry.confidenceScore.coerceIn(BigDecimal.ZERO, BigDecimal.ONE),
                    confidenceReason = entry.confidenceReason.take(255),
                    createdAt = entry.occurredAt
                )
            )
            true
        } catch (_: DataIntegrityViolationException) {
            false
        }
    }

    override fun findRecent(limit: Int): List<AgentInteractionEntry> =
        repository.findTop20ByOrderByCreatedAtDesc()
            .take(limit.coerceIn(1, 20))
            .map { entity ->
                AgentInteractionEntry(
                    interactionId = entity.interactionId,
                    idempotencyKey = entity.idempotencyKey,
                    agentName = entity.agentName,
                    orderId = entity.orderId,
                    campaignId = entity.campaignId,
                    requestPayload = entity.requestPayload,
                    responsePayload = entity.responsePayload,
                    confidenceScore = entity.confidenceScore,
                    confidenceReason = entity.confidenceReason,
                    occurredAt = entity.createdAt
                )
            }
}
