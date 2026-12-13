package com.canduritech.dropipulse.cataloglogistics.domain.port

interface DropiMcpGatewayPort {
    fun listTools(oauthToken: String?): List<String>
    fun callTool(oauthToken: String?, toolName: String, arguments: Map<String, Any>): String
}
