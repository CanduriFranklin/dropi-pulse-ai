package com.canduritech.dropipulse.cataloglogistics.infrastructure.mcp

import com.canduritech.dropipulse.cataloglogistics.domain.port.DropiMcpGatewayPort
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@Component
class DropiMcpClientAdapter : DropiMcpGatewayPort {

    private val dropiMcpUrl = System.getenv("DROPI_MCP_URL")?.takeIf { it.isNotBlank() } ?: "https://mcp.dropi.co/mcp"
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()
    private val objectMapper = ObjectMapper()
    private val cachedSessionId = AtomicReference<String?>(null)
    private val rpcIdCounter = AtomicInteger(10)

    private val readOnlyAllowedTools = setOf(
        "get_customer_fingerprint_profile",
        "get_order",
        "list_carriers",
        "list_categories",
        "list_departments",
        "list_orders",
        "list_products",
        "list_statuses",
        "quote_shipping",
        "search_cities"
    )

    private val blockedMutationTools = setOf(
        "create_order",
        "cancel_order",
        "update_order",
        "delete_order"
    )

    private sealed class RpcOutcome {
        data class Ok(val node: JsonNode) : RpcOutcome()
        data class Diagnostic(val code: String) : RpcOutcome()
    }

    override fun listTools(oauthToken: String?): List<String> {
        if (oauthToken.isNullOrBlank()) {
            return readOnlyAllowedTools.toList()
        }
        return when (val outcome = executeStreamableRpc(oauthToken, "tools/list", emptyMap())) {
            is RpcOutcome.Ok -> {
                val toolsNode = outcome.node.path("result").path("tools")
                if (toolsNode.isArray && toolsNode.size() > 0) {
                    toolsNode.map { it.path("name").asText() }
                        .filter { it.isNotBlank() && it !in blockedMutationTools }
                } else {
                    readOnlyAllowedTools.toList()
                }
            }
            is RpcOutcome.Diagnostic -> readOnlyAllowedTools.toList()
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
            when (val outcome = executeStreamableRpc(
                oauthToken = oauthToken,
                method = "tools/call",
                params = mapOf("name" to normalizedTool, "arguments" to arguments)
            )) {
                is RpcOutcome.Diagnostic -> "MCP_FALLBACK_${outcome.code}[tool=$normalizedTool, args=$arguments]"
                is RpcOutcome.Ok -> {
                    val contentNode = outcome.node.path("result").path("content")
                    if (contentNode.isArray && contentNode.size() > 0) {
                        val rawText = contentNode.joinToString(" | ") { item ->
                            val txt = item.path("text").asText("")
                            if (txt.isNotBlank()) txt else item.toString()
                        }
                            .replace(Regex("""\s+"""), " ")
                            .trim()
                            .take(280)
                        if (rawText.isBlank()) {
                            "MCP_LIVE_EMPTY[tool=$normalizedTool, args=$arguments]"
                        } else {
                            "MCP_LIVE[tool=$normalizedTool]: $rawText"
                        }
                    } else {
                        val errMsg = outcome.node.path("error").path("message").asText("").trim()
                        if (errMsg.isNotBlank()) {
                            "MCP_RPC_NOTE[tool=$normalizedTool, note=$errMsg]"
                        } else {
                            "MCP_LIVE_EMPTY[tool=$normalizedTool, args=$arguments]"
                        }
                    }
                }
            }
        } catch (_: HttpTimeoutException) {
            "MCP_TIMEOUT[tool=$normalizedTool, args=$arguments]"
        } catch (ex: Exception) {
            val detail = ex.message?.take(80) ?: ex.javaClass.simpleName
            "MCP_TRANSPORT_FALLBACK[tool=$normalizedTool, detail=$detail]"
        }
    }

    private fun ensureSession(oauthToken: String, forceRefresh: Boolean): String? {
        if (!forceRefresh) {
            cachedSessionId.get()?.takeIf { it.isNotBlank() }?.let { return it }
        } else {
            cachedSessionId.set(null)
        }

        val initPayload = objectMapper.writeValueAsString(
            mapOf(
                "jsonrpc" to "2.0",
                "id" to rpcIdCounter.incrementAndGet(),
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
            .timeout(Duration.ofSeconds(10))
            .header("Authorization", "Bearer $oauthToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .POST(HttpRequest.BodyPublishers.ofString(initPayload))
            .build()

        val initRes = httpClient.send(initReq, HttpResponse.BodyHandlers.ofString())
        if (initRes.statusCode() !in 200..299) {
            return null
        }
        val sessionId = initRes.headers().firstValue("mcp-session-id").orElse("").trim()

        val notifBuilder = HttpRequest.newBuilder()
            .uri(URI.create(dropiMcpUrl))
            .timeout(Duration.ofSeconds(10))
            .header("Authorization", "Bearer $oauthToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
        if (sessionId.isNotBlank()) {
            notifBuilder.header("mcp-session-id", sessionId)
        }
        val notifPayload = """{"jsonrpc":"2.0","method":"notifications/initialized","params":{}}"""
        httpClient.send(
            notifBuilder.POST(HttpRequest.BodyPublishers.ofString(notifPayload)).build(),
            HttpResponse.BodyHandlers.ofString()
        )

        if (sessionId.isNotBlank()) {
            cachedSessionId.set(sessionId)
            return sessionId
        }
        return ""
    }

    private fun executeStreamableRpc(
        oauthToken: String,
        method: String,
        params: Map<String, Any>
    ): RpcOutcome {
        var sessionId = ensureSession(oauthToken, forceRefresh = false)
            ?: return RpcOutcome.Diagnostic("INIT_FAILED")

        var rpcRes = sendRpcRequest(oauthToken, sessionId, method, params)
        if (rpcRes.statusCode() == 400 || rpcRes.statusCode() == 401 || rpcRes.statusCode() == 404) {
            sessionId = ensureSession(oauthToken, forceRefresh = true)
                ?: return RpcOutcome.Diagnostic("HTTP_${rpcRes.statusCode()}_REINIT_FAILED")
            rpcRes = sendRpcRequest(oauthToken, sessionId, method, params)
        }

        if (rpcRes.statusCode() !in 200..299) {
            return RpcOutcome.Diagnostic("HTTP_${rpcRes.statusCode()}")
        }

        val parsed = extractJsonNode(rpcRes.body())
            ?: return RpcOutcome.Diagnostic("NON_JSON_RESPONSE")
        return RpcOutcome.Ok(parsed)
    }

    private fun sendRpcRequest(
        oauthToken: String,
        sessionId: String,
        method: String,
        params: Map<String, Any>
    ): HttpResponse<String> {
        val rpcPayload = objectMapper.writeValueAsString(
            mapOf(
                "jsonrpc" to "2.0",
                "id" to rpcIdCounter.incrementAndGet(),
                "method" to method,
                "params" to params
            )
        )
        val rpcBuilder = HttpRequest.newBuilder()
            .uri(URI.create(dropiMcpUrl))
            .timeout(Duration.ofSeconds(10))
            .header("Authorization", "Bearer $oauthToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
        if (sessionId.isNotBlank()) {
            rpcBuilder.header("mcp-session-id", sessionId)
        }
        return httpClient.send(
            rpcBuilder.POST(HttpRequest.BodyPublishers.ofString(rpcPayload)).build(),
            HttpResponse.BodyHandlers.ofString()
        )
    }

    private fun extractJsonNode(rawBody: String): JsonNode? {
        val trimmed = rawBody.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("{")) {
            return runCatching { objectMapper.readTree(trimmed) }.getOrNull()
        }
        val dataPayloads = trimmed.lines()
            .map { it.trim() }
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .filter { it.startsWith("{") }
            .reversed()

        for (candidate in dataPayloads) {
            val node = runCatching { objectMapper.readTree(candidate) }.getOrNull() ?: continue
            if (node.has("result") || node.has("error")) {
                return node
            }
        }
        return dataPayloads.firstOrNull()?.let { runCatching { objectMapper.readTree(it) }.getOrNull() }
    }
}

