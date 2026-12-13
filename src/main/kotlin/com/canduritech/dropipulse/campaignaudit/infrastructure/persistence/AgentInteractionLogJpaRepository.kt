package com.canduritech.dropipulse.campaignaudit.infrastructure.persistence

import org.springframework.data.jpa.repository.JpaRepository

interface AgentInteractionLogJpaRepository : JpaRepository<AgentInteractionLogEntity, Long> {
    fun existsByIdempotencyKey(idempotencyKey: String): Boolean
    fun findTop20ByOrderByCreatedAtDesc(): List<AgentInteractionLogEntity>
}
