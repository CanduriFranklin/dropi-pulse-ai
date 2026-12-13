package com.canduritech.dropipulse.campaignaudit.infrastructure.cache

import com.canduritech.dropipulse.campaignaudit.domain.event.EventDeduplicationPort
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

@Component
class ConcurrentDeduplicationAdapter : EventDeduplicationPort {
    private val seenKeys = ConcurrentHashMap.newKeySet<String>()

    override fun markIfFirstSeen(eventKey: String): Boolean = seenKeys.add(eventKey)
}
