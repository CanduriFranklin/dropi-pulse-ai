package com.canduritech.dropipulse.campaignaudit.application.listener

import com.canduritech.dropipulse.campaignaudit.application.usecase.VerdictEnricherAgentUseCase
import com.canduritech.dropipulse.campaignaudit.domain.event.OrderAuditCompletedEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

@Component
class VerdictEnrichmentEventListener(
    private val verdictEnricherAgent: VerdictEnricherAgentUseCase
) {
    @EventListener
    fun onOrderAuditCompleted(event: OrderAuditCompletedEvent) {
        verdictEnricherAgent.enrichVerdict(event)
    }
}
