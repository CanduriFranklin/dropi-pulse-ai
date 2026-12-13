package com.canduritech.dropipulse.cataloglogistics.infrastructure.mcp

import com.canduritech.dropipulse.cataloglogistics.domain.port.DropiMcpGatewayPort
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

@Component
class DropiMcpClientAdapter : DropiMcpGatewayPort {

    private val dropiMcpUrl = System.getenv("DROPI_MCP_URL")?.takeIf { it.isNotBlank() } ?: "https://mcp.dropi.co/mcp"
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()
    private val objectMapper = ObjectMapper()

    // Solo herramientas de lectura permitidas (Numeral 14.f: prohibido crear órdenes de prueba o mutaciones sin confirmación)
    private val readOnlyAllowedTools = setOf(
        "search_products",
        "get_product_details",
        "check_inventory",
        "calculate_shipping",
        "get_order_status",
        "list_orders",
        "get_cities",
        "get_carriers",
        "get_wallet_balance"
    )

    private val blockedMutationTools = setOf(
        "create_order",
        "cancel_order",
        "update_order",
        "delete_order"
    )

    override fun listTools(oauthToken: String?): List<String> {
        if (oauthToken.isNullOrBlank()) {
            return readOnlyAllowedTools.toList()
        }
        return try {
            val responseNode = executeStreamableRpc(
                oauthToken = oauthToken,
                method = "tools/list",
                params = emptyMap()
            )
            val toolsNode = responseNode?.path("result")?.path("tools")
            if (toolsNode != null && toolsNode.isArray && toolsNode.size() > 0) {
                toolsNode.map { it.path("name").asText() }
                    .filter { it.isNotBlank() && it !in blockedMutationTools }
            } else {
                readOnlyAllowedTools.toList()
            }
        } catch (_: Exception) {
            readOnlyAllowedTools.toList()
        }
    }

    override fun callTool(oauthToken: String?, toolName: String, arguments: Map<String, Any>): String {
        val normalizedTool = toolName.trim().lowercase()
        if (normalizedTool in blockedMutationTools || normalizedTool !in readOnlyAllowedTools) {
            return "MCP_POLICY_BLOCKED[tool=$toolName, reason=READ_ONLY_AUDIT_GUARDRAIL_NUMERAL_14F]"
        }
        if (oauthToken.isNullOrBlank()) {
            return "MCP_SIMULATED_NO_TOKEN[tool=$normalizedTool, args=$arguments]"
        }
        return try {
            val responseNode = executeStreamableRpc(
                oauthToken = oauthToken,
                method = "tools/call",
                params = mapOf("name" to normalizedTool, "arguments" to arguments)
            )
            if (responseNode == null) {
                return "MCP_FALLBACK_NO_RESPONSE[tool=$normalizedTool, args=$arguments]"
            }
            val contentNode = responseNode.path("result").path("content")
            if (contentNode.isArray && contentNode.size() > 0) {
                val rawText = contentNode.joinToString(" | ") { it.path("text").asText(it.toString()) }
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                    .take(280)
                "MCP_LIVE[tool=$normalizedTool]: $rawText"
            } else {
                val errMsg = responseNode.path("error").path("message").asText("").trim()
                if (errMsg.isNotBlank()) {
                    "MCP_RPC_NOTE[tool=$normalizedTool, note=$errMsg]"
                } else {
                    "MCP_LIVE_EMPTY[tool=$normalizedTool, args=$arguments]"
                }
            }
        } catch (ex: Exception) {
            val detail = ex.message?.take(80) ?: ex.javaClass.simpleName
            "MCP_TRANSPORT_FALLBACK[tool=$normalizedTool, detail=$detail]"
        }
    }

    private fun executeStreamableRpc(
        oauthToken: String,
        method: String,
        params: Map<String, Any>
    ): JsonNode? {
        val initPayload = objectMapper.writeValueAsString(
            mapOf(
                "jsonrpc" to "2.0",
                "id" to 1,
                "method" to "initialize",
                "params" to mapOf(
                    "protocolVersion" to "2025-11-25",
                    "capabilities" to emptyMap<String, Any>(),
                    "clientInfo" to mapOf("name" to "dropi-pulse-ai", "version" to "1.0.0")
                )
            )
        )

        val initReq = HttpRequest.newBuilder()
            .uri(URI.create(dropiMcpUrl))
            .timeout(Duration.ofSeconds(8))
            .header("Authorization", "Bearer $oauthToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .POST(HttpRequest.BodyPublishers.ofString(initPayload))
            .build()

        val initRes = httpClient.send(initReq, HttpResponse.BodyHandlers.ofString())
        if (initRes.statusCode() !in 200..299) {
            return null
        }
        val sessionId = initRes.headers().firstValue("mcp-session-id").orElse(null)

        val notifBuilder = HttpRequest.newBuilder()
            .uri(URI.create(dropiMcpUrl))
            .timeout(Duration.ofSeconds(8))
            .header("Authorization", "Bearer $oauthToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
        if (!sessionId.isNullOrBlank()) {
            notifBuilder.header("mcp-session-id", sessionId)
        }
        val notifPayload = """{"jsonrpc":"2.0","method":"notifications/initialized","params":{}}"""
        httpClient.send(
            notifBuilder.POST(HttpRequest.BodyPublishers.ofString(notifPayload)).build(),
            HttpResponse.BodyHandlers.ofString()
        )

        val rpcPayload = objectMapper.writeValueAsString(
            mapOf(
                "jsonrpc" to "2.0",
                "id" to 2,
                "method" to method,
                "params" to params
            )
        )
        val rpcBuilder = HttpRequest.newBuilder()
            .uri(URI.create(dropiMcpUrl))
            .timeout(Duration.ofSeconds(8))
            .header("Authorization", "Bearer $oauthToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
        if (!sessionId.isNullOrBlank()) {
            rpcBuilder.header("mcp-session-id", sessionId)
        }

        val rpcRes = httpClient.send(rpcBuilder.POST(HttpRequest.BodyPublishers.ofString(rpcPayload)).build(), HttpResponse.BodyHandlers.ofString())
        if (rpcRes.statusCode() !in 200..299) {
            return null
        }

        val rawBody = rpcRes.body().trim()
        val jsonCandidate = rawBody.lines()
            .map { it.trim() }
            .lastOrNull { it.startsWith("data:") && it.removePrefix("data:").trim().startsWith("{") }
            ?.removePrefix("data:")
            ?.trim()
            ?: rawBody

        if (!jsonCandidate.startsWith("{")) {
            return null
        }
        return objectMapper.readTree(jsonCandidate)
    }
}