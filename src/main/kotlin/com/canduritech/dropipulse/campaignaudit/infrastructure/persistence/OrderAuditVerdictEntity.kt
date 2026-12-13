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
@Table(name = "order_audit_verdicts")
class OrderAuditVerdictEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    val id: Long? = null,

    @Column(name = "event_id", length = 64, nullable = false, unique = true)
    val eventId: String,

    @Column(name = "correlation_event_id", length = 64, nullable = false)
    val correlationEventId: String,

    @Column(name = "order_id", length = 64, nullable = false)
    val orderId: String,

    @Column(name = "campaign_id", length = 128, nullable = false)
    val campaignId: String,

    @Column(name = "product_query", length = 200, nullable = false)
    val productQuery: String,

    @Column(name = "destination_city", length = 128, nullable = false)
    val destinationCity: String,

    @Column(name = "sale_price", precision = 12, scale = 2, nullable = false)
    val salePrice: BigDecimal,

    @Column(name = "supplier_cost", precision = 12, scale = 2, nullable = false)
    val supplierCost: BigDecimal,

    @Column(name = "shipping_cost", precision = 12, scale = 2, nullable = false)
    val shippingCost: BigDecimal,

    @Column(name = "ad_spend", precision = 12, scale = 2, nullable = false)
    val adSpend: BigDecimal,

    @Column(name = "net_margin", precision = 12, scale = 2, nullable = false)
    val netMargin: BigDecimal,

    @Column(name = "buyer_delivery_rate", nullable = false)
    val buyerDeliveryRate: Double,

    @Column(name = "risk_level", length = 32, nullable = false)
    val riskLevel: String,

    @Column(name = "recommended_action", length = 64, nullable = false)
    val recommendedAction: String,

    @Column(name = "granite_rationale", columnDefinition = "TEXT", nullable = false)
    val graniteRationale: String,

    @Column(name = "record_status", length = 24, nullable = false)
    val recordStatus: String = "ACTIVE",

    @Column(name = "occurred_at", nullable = false)
    val occurredAt: Instant,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)
