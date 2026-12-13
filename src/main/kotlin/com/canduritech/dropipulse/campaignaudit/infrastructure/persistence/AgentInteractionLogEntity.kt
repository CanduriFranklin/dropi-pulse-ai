package com.canduritech.dropipulse.campaignaudit.infrastructure.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.math.BigDecimal
import java.time.Instant

@Entity
@Table(name = "agent_interaction_logs")
class AgentInteractionLogEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    val id: Long? = null,

    @Column(name = "interaction_id", length = 64, nullable = false, unique = true)
    val interactionId: String,

    @Column(name = "idempotency_key", length = 160, nullable = false, unique = true)
    val idempotencyKey: String,

    @Column(name = "agent_name", length = 64, nullable = false)
    val agentName: String,

    @Column(name = "order_id", length = 64)
    val orderId: String? = null,

    @Column(name = "campaign_id", length = 128)
    val campaignId: String? = null,

    @Column(name = "request_payload", columnDefinition = "TEXT", nullable = false)
    val requestPayload: String,

    @Column(name = "response_payload", columnDefinition = "TEXT", nullable = false)
    val responsePayload: String,

    @Column(name = "confidence_score", precision = 4, scale = 3, nullable = false)
    val confidenceScore: BigDecimal,

    @Column(name = "confidence_reason", length = 255, nullable = false)
    val confidenceReason: String,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)
