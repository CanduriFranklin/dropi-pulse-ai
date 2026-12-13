package com.canduritech.dropipulse.shared.domain

import java.math.BigDecimal
import java.math.RoundingMode

@JvmInline
value class Money(val amount: BigDecimal) {
    init {
        require(amount.scale() >= 0) { "Invalid money scale" }
    }

    fun scaled(): BigDecimal = amount.setScale(2, RoundingMode.HALF_UP)
    fun add(other: Money): Money = Money(scaled().add(other.scaled()))
    fun subtract(other: Money): Money = Money(scaled().subtract(other.scaled()))
    fun isLessThan(other: Money): Boolean = scaled().compareTo(other.scaled()) < 0

    companion object {
        fun of(value: Double): Money = Money(BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP))
    }
}

@JvmInline
value class OrderId(val value: String) {
    init {
        require(value.isNotBlank()) { "OrderId cannot be blank" }
    }
}

@JvmInline
value class CampaignId(val value: String) {
    init {
        require(value.isNotBlank()) { "CampaignId cannot be blank" }
    }
}

@JvmInline
value class CityName(val value: String) {
    init {
        require(value.isNotBlank()) { "CityName cannot be blank" }
    }
}

enum class RiskLevel {
    LOW, MEDIUM, HIGH
}

sealed interface AuditOutcome<out T> {
    data class Ok<T>(val data: T) : AuditOutcome<T>
    data class Failed(val orderId: OrderId, val reason: String) : AuditOutcome<Nothing>
}

data class BatchAuditExecution(
    val verdicts: List<AuditOutcome<*>>,
    val totalRequested: Int,
    val succeededCount: Int,
    val failedCount: Int,
    val elapsedMs: Long,
    val executionMode: String = "JAVA25_VIRTUAL_THREADS_BOUNDED"
)
