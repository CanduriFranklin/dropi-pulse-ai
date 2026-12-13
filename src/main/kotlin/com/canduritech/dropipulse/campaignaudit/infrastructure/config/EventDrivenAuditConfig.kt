package com.canduritech.dropipulse.campaignaudit.infrastructure.config

import com.canduritech.dropipulse.campaignaudit.application.usecase.EventDrivenOrderAuditUseCase
import com.canduritech.dropipulse.campaignaudit.application.usecase.QueryAuditVerdictsUseCase
import com.canduritech.dropipulse.campaignaudit.domain.event.AuditEventPublisherPort
import com.canduritech.dropipulse.campaignaudit.domain.event.EventDeduplicationPort
import com.canduritech.dropipulse.campaignaudit.domain.port.AiReasoningPort
import com.canduritech.dropipulse.campaignaudit.domain.port.VerdictPersistencePort
import com.canduritech.dropipulse.cataloglogistics.application.service.DropiContextEnricherService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class EventDrivenAuditConfig {

    @Bean
    fun eventDrivenOrderAuditUseCase(
        dropiEnricher: DropiContextEnricherService,
        aiReasoning: AiReasoningPort,
        deduplication: EventDeduplicationPort,
        eventPublisher: AuditEventPublisherPort
    ): EventDrivenOrderAuditUseCase = EventDrivenOrderAuditUseCase(
        dropiEnricher = dropiEnricher,
        aiReasoning = aiReasoning,
        deduplication = deduplication,
        eventPublisher = eventPublisher
    )

    @Bean
    fun queryAuditVerdictsUseCase(
        persistencePort: VerdictPersistencePort
    ): QueryAuditVerdictsUseCase = QueryAuditVerdictsUseCase(persistencePort)
}
