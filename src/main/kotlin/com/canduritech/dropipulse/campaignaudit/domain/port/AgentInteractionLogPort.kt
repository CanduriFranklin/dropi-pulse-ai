package com.canduritech.dropipulse.campaignaudit.domain.port

import java.math.BigDecimal
import java.time.Instant

data class AgentInteractionEntry(
    val interactionId: String,
    val idempotencyKey: String,
    val agentName: String,
    val orderId: String? = null,
    val campaignId: String? = null,
    val requestPayload: String,
    val responsePayload: String,
    val confidenceScore: BigDecimal,
    val confidenceReason: String,
    val occurredAt: Instant
)

interface AgentInteractionLogPort {
    fun saveIfNotDuplicate(entry: AgentInteractionEntry): Boolean
    fun findRecent(limit: Int = 20): List<AgentInteractionEntry>
}
