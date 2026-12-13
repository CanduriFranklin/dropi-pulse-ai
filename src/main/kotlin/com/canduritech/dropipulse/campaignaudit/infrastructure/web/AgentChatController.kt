package com.canduritech.dropipulse.campaignaudit.infrastructure.web

import com.canduritech.dropipulse.campaignaudit.application.usecase.ChatAdvisorAgentUseCase
import com.canduritech.dropipulse.campaignaudit.application.usecase.ChatAdvisorResponse
import com.canduritech.dropipulse.campaignaudit.application.usecase.EnrichedVerdictResult
import com.canduritech.dropipulse.campaignaudit.application.usecase.VerdictEnricherAgentUseCase
import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionEntry
import com.canduritech.dropipulse.campaignaudit.domain.port.AgentInteractionLogPort
import com.canduritech.dropipulse.campaignaudit.domain.port.VerdictPersistencePort
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

data class ChatAdvisorRequest(
    val question: String,
    val campaignId: String? = null,
    val limit: Int = 25
)

@RestController
@RequestMapping("/api/v1/hackathon")
class AgentChatController(
    private val chatAdvisorAgent: ChatAdvisorAgentUseCase,
    private val verdictEnricherAgent: VerdictEnricherAgentUseCase,
    private val verdictPersistence: VerdictPersistencePort,
    private val interactionLogPort: AgentInteractionLogPort
) {
    @PostMapping("/chat-advisor")
    fun ask(@RequestBody req: ChatAdvisorRequest): ResponseEntity<ChatAdvisorResponse> {
        if (req.question.isBlank()) {
            return ResponseEntity.badRequest().build()
        }
        return ResponseEntity.ok(
            chatAdvisorAgent.askAdvisor(
                question = req.question,
                campaignFilter = req.campaignId,
                limit = req.limit
            )
        )
    }

    @PostMapping("/enrich-recent")
    fun enrichRecent(@RequestParam(defaultValue = "10") limit: Int): ResponseEntity<List<EnrichedVerdictResult>> {
        val recent = verdictPersistence.findRecent(limit.coerceIn(1, 50))
        val results = recent.map { verdictEnricherAgent.enrichVerdict(it) }
        return ResponseEntity.ok(results)
    }

    @GetMapping("/agent-interactions")
    fun recentInteractions(@RequestParam(defaultValue = "20") limit: Int): ResponseEntity<List<AgentInteractionEntry>> =
        ResponseEntity.ok(interactionLogPort.findRecent(limit.coerceIn(1, 20)))
}
