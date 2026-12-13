package com.canduritech.dropipulse.campaignaudit.application.usecase

import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import com.canduritech.dropipulse.campaignaudit.domain.port.VerdictPersistencePort

class QueryAuditVerdictsUseCase(
    private val persistencePort: VerdictPersistencePort
) {
    fun listRecentVerdicts(limit: Int = 20): List<OrderAuditCompletedEvent> {
        val safeLimit = limit.coerceIn(1, 100)
        return persistencePort.findRecent(safeLimit)
    }
}
