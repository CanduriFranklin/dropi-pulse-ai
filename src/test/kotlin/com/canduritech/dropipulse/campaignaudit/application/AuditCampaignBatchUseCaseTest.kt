package com.canduritech.dropipulse.campaignaudit.application

import com.canduritech.dropipulse.campaignaudit.application.simulator.SyntheticOrderDatasetProvider
import com.canduritech.dropipulse.campaignaudit.application.usecase.AuditCampaignBatchUseCase
import com.canduritech.dropipulse.campaignaudit.domain.model.AuditVerdict
import com.canduritech.dropipulse.cataloglogistics.application.service.DropiContextEnricherService
import com.canduritech.dropipulse.cataloglogistics.domain.port.DropiMcpGatewayPort
import com.canduritech.dropipulse.shared.domain.AuditOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AuditCampaignBatchUseCaseTest {

    @Test
    fun `should audit default synthetic batch concurrently with typed outcomes`() {
        val enricher = DropiContextEnricherService(object : DropiMcpGatewayPort {
            override fun listTools(oauthToken: String?): List<String> = listOf("search_products")
            override fun callTool(oauthToken: String?, toolName: String, arguments: Map<String, Any>): String =
                "MOCK_MCP:$toolName"
        })
        val useCase = AuditCampaignBatchUseCase(
            dropiEnricher = enricher,
            aiReasoning = { "MOCK_AI_RATIONALE" },
            datasetProvider = SyntheticOrderDatasetProvider(),
            maxConcurrentIoPermits = 8
        )

        val execution = useCase.executeDefaultDemoAudit()
        assertEquals(3, execution.totalRequested)
        assertEquals(3, execution.succeededCount)
        assertEquals(0, execution.failedCount)

        val v0 = (execution.verdicts[0] as AuditOutcome.Ok<AuditVerdict>).data
        val v1 = (execution.verdicts[1] as AuditOutcome.Ok<AuditVerdict>).data
        val v2 = (execution.verdicts[2] as AuditOutcome.Ok<AuditVerdict>).data

        assertEquals("APPROVE_DISPATCH", v0.recommendedAction)
        assertEquals("HOLD_OR_PAUSE_CAMPAIGN", v1.recommendedAction)
        assertEquals("VERIFY_WHATSAPP_FIRST", v2.recommendedAction)
    }
}
