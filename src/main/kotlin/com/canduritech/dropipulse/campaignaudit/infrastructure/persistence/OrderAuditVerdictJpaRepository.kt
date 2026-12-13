package com.canduritech.dropipulse.campaignaudit.infrastructure.persistence

import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository

interface OrderAuditVerdictJpaRepository : JpaRepository<OrderAuditVerdictEntity, String> {
    fun findAllByOrderByOccurredAtDesc(pageable: Pageable): List<OrderAuditVerdictEntity>
}
