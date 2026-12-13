package com.canduritech.dropipulse.campaignaudit.domain.port

import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent

interface VerdictPersistencePort {
    fun save(verdict: OrderAuditCompletedEvent)
    fun findRecent(limit: Int = 20): List<OrderAuditCompletedEvent>
}
