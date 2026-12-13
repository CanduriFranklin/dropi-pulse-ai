package com.canduritech.dropipulse.campaignaudit.domain.port

fun interface AiReasoningPort {
    fun generateAuditRationale(prompt: String): String
}
