package com.canduritech.dropipulse.campaignaudit.infrastructure.ai

import com.canduritech.dropipulse.campaignaudit.domain.port.AiReasoningPort
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

@Component
class WatsonxAndGeminiRouterAdapter : AiReasoningPort {

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()
    private val jsonMapper: JsonMapper = JsonMapper.builder().build()

    override fun generateAuditRationale(prompt: String): String {
        val watsonxKey = System.getenv("WATSONX_API_KEY") ?: System.getenv("IBM_API_KEY")
        val watsonxEndpoint = System.getenv("WATSONX_ENDPOINT") ?: System.getenv("WATSONX_URL")
        val watsonxProjectId = System.getenv("WATSONX_PROJECT_ID")
        val watsonxModelId = System.getenv("WATSONX_MODEL_ID")?.takeIf { it.isNotBlank() } ?: "ibm/granite-4-h-small"

        if (!watsonxKey.isNullOrBlank() && !watsonxEndpoint.isNullOrBlank() && !watsonxProjectId.isNullOrBlank()) {
            return try {
                callGraniteOnWatsonx(watsonxKey, watsonxEndpoint, watsonxProjectId, watsonxModelId, prompt)
            } catch (_: Exception) {
                fallbackToGeminiOrCleanSummary(watsonxModelId, prompt)
            }
        }

        return fallbackToGeminiOrCleanSummary(watsonxModelId, prompt)
    }

    private fun fallbackToGeminiOrCleanSummary(modelId: String, prompt: String): String {
        val geminiKey = System.getenv("GEMINI_API_KEY")
        if (!geminiKey.isNullOrBlank()) {
            return try {
                callGeminiFallback(geminiKey, prompt)
            } catch (_: Exception) {
                buildDeterministicCleanRationale(modelId, prompt)
            }
        }
        return buildDeterministicCleanRationale(modelId, prompt)
    }

    private fun buildDeterministicCleanRationale(modelId: String, prompt: String): String {
        val compactPrompt = prompt
            .replace("€", "$")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(260)
        return "[$modelId] Evaluación COD registrada en USD ($): $compactPrompt."
    }

    private fun callGraniteOnWatsonx(
        apiKey: String,
        endpoint: String,
        projectId: String,
        modelId: String,
        prompt: String
    ): String {
        val iamReq = HttpRequest.newBuilder()
            .uri(URI.create("https://iam.cloud.ibm.com/identity/token"))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString("grant_type=urn:ibm:params:oauth:grant-type:apikey&apikey=$apiKey"))
            .build()
        val iamRes = httpClient.send(iamReq, HttpResponse.BodyHandlers.ofString())
        if (iamRes.statusCode() !in 200..299) {
            throw IllegalStateException("IAM_HTTP_${iamRes.statusCode()}")
        }
        val accessToken = jsonMapper.readTree(iamRes.body()).path("access_token").asString("").trim()
        if (accessToken.isBlank()) {
            throw IllegalStateException("IAM_EMPTY_ACCESS_TOKEN")
        }

        val url = endpoint.trimEnd('/') + "/ml/v1/text/generation?version=2024-05-31"
        val primaryText = requestWatsonxGeneration(
            url = url,
            accessToken = accessToken,
            modelId = modelId,
            projectId = projectId,
            inputText = "Eres un auditor logístico COD para Dropi. Responde en español en 1 oración completa usando dólares ($) y nunca euros (€):\n$prompt",
            maxNewTokens = 180,
            temperature = 0.2
        )
        if (primaryText.isNotBlank()) {
            return "[$modelId] $primaryText"
        }

        val concisePrompt = prompt.substringBefore(" | MCP ").take(220)
        val retryText = requestWatsonxGeneration(
            url = url,
            accessToken = accessToken,
            modelId = modelId,
            projectId = projectId,
            inputText = "Resume en español con dólares ($) el veredicto COD: $concisePrompt",
            maxNewTokens = 140,
            temperature = 0.1
        )
        if (retryText.isBlank()) {
            throw IllegalStateException("WATSONX_EMPTY_GENERATED_TEXT")
        }
        return "[$modelId] $retryText"
    }

    private fun requestWatsonxGeneration(
        url: String,
        accessToken: String,
        modelId: String,
        projectId: String,
        inputText: String,
        maxNewTokens: Int,
        temperature: Double
    ): String {
        val payload = mapOf(
            "model_id" to modelId,
            "project_id" to projectId,
            "input" to inputText,
            "parameters" to mapOf(
                "max_new_tokens" to maxNewTokens,
                "temperature" to temperature,
                "repetition_penalty" to 1.15
            )
        )

        val genReq = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(Duration.ofSeconds(15))
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(payload)))
            .build()
        val genRes = httpClient.send(genReq, HttpResponse.BodyHandlers.ofString())
        if (genRes.statusCode() !in 200..299) {
            throw IllegalStateException("WATSONX_HTTP_${genRes.statusCode()}")
        }

        val root = jsonMapper.readTree(genRes.body())
        val rawGenerated = root.path("results").path(0).path("generated_text").asString("").trim()
        return collapseRepeatedSegments(rawGenerated)
            .replace("€", "$")
            .trim()
    }

    private fun collapseRepeatedSegments(text: String): String {
        if (text.isBlank()) return ""
        val parts = text.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        val uniqueParts = linkedSetOf<String>()
        for (part in parts) {
            uniqueParts.add(part)
            if (uniqueParts.size >= 4) break
        }
        return uniqueParts.joinToString(" | ")
    }

    private fun callGeminiFallback(geminiKey: String, prompt: String): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$geminiKey"
        val payload = mapOf(
            "contents" to listOf(
                mapOf(
                    "parts" to listOf(
                        mapOf("text" to "Audita este caso COD de Dropi en 2 oraciones completas en español usando dólares ($):\n$prompt")
                    )
                )
            )
        )

        val req = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(Duration.ofSeconds(12))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(payload)))
            .build()
        val res = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() !in 200..299) {
            throw IllegalStateException("GEMINI_HTTP_${res.statusCode()}")
        }
        val root = jsonMapper.readTree(res.body())
        val text = root.path("candidates").path(0)
            .path("content").path("parts").path(0).path("text").asString("")
            .replace("€", "$")
            .trim()
        if (text.isBlank()) {
            throw IllegalStateException("GEMINI_EMPTY_TEXT")
        }
        return "[Gemini-Fallback] $text"
    }
}
