package com.canduritech.dropipulse.campaignaudit.infrastructure.cache

import com.canduritech.dropipulse.campaignaudit.domain.event.EventDeduplicationPort
import org.springframework.context.annotation.Primary
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

@Primary
@Component
class RedisEventDeduplicationAdapter(
    private val redisTemplate: StringRedisTemplate
) : EventDeduplicationPort {

    private val localFallback = ConcurrentHashMap.newKeySet<String>()

    override fun markIfFirstSeen(eventKey: String): Boolean {
        val namespacedKey = "dropipulse:dedup:$eventKey"
        return try {
            redisTemplate.opsForValue().setIfAbsent(namespacedKey, "1", Duration.ofHours(24)) ?: false
        } catch (_: Exception) {
            localFallback.add(namespacedKey)
        }
    }
}
