@file:OptIn(ExperimentalForeignApi::class)

package com.apkmodder

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import platform.posix.getenv

@Serializable
private data class AnalyzeProxyRequest(
    val code: String,
    val context: String
)

@Serializable
private data class ModPlanProxyRequest(
    val userPrompt: String,
    val fileStructureSummary: List<String>
)

@Serializable
private data class InteractionRequest(
    val model: String,
    val input: String,
    val system_instruction: String,
    val store: Boolean = false,
    val response_format: JsonObject
)

@Serializable
private data class InteractionResponse(
    val output_text: String? = null
)

/**
 * Gemini AI client for Kotlin/Native.
 * Prefers the backend proxy (APK_MODDER_API_URL) and optionally supports direct
 * Gemini Interactions API calls when GEMINI_API_KEY is supplied via environment variable.
 */
class GeminiClient {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val httpClient = HttpClient {
        install(ContentNegotiation) {
            json(json)
        }
    }

    private fun readEnv(name: String): String? = getenv(name)?.toKString()?.trim()?.takeIf { it.isNotEmpty() }

    private val proxyBaseUrl: String?
        get() = readEnv("APK_MODDER_API_URL")?.trimEnd('/')

    private val apiKey: String?
        get() = readEnv("GEMINI_API_KEY")

    suspend fun analyzeCode(code: String, context: String): AnalysisResult {
        val proxy = proxyBaseUrl
        if (proxy != null) {
            val response = httpClient.post("$proxy/api/gemini/analyze") {
                contentType(ContentType.Application.Json)
                setBody(AnalyzeProxyRequest(code, context))
            }
            if (!response.status.isSuccess()) {
                val errBody = response.bodyAsText()
                throw IllegalStateException("Backend analyze failed (${response.status.value}): $errBody")
            }
            return response.body()
        }

        val key = apiKey
            ?: throw IllegalStateException(
                "Configure APK_MODDER_API_URL (recommended backend proxy) or GEMINI_API_KEY environment variable."
            )

        val prompt = """
            Analyze the following Smali/Java/XML code snippet for architecture understanding and quality review.
            Context: $context

            Code:
            ```smali
            $code
            ```

            Return JSON with keys:
            - "explanation": concise summary of what the code does
            - "vulnerability": notable bugs or security weaknesses, or "None identified"
            - "patchSuggestion": constructive refactoring or authorized customization notes, or "N/A"
        """.trimIndent()

        val formatSchema = buildJsonObject {
            put("type", "text")
            put("mime_type", "application/json")
        }

        val response = httpClient.post("https://generativelanguage.googleapis.com/v1beta/interactions") {
            header("x-goog-api-key", key)
            header("User-Agent", "apk-modder-pro-kotlin-native")
            contentType(ContentType.Application.Json)
            setBody(
                InteractionRequest(
                    model = "gemini-helium",
                    input = prompt,
                    system_instruction = "You are an expert Android Engineer and Code Reviewer. Respond only with valid JSON.",
                    store = false,
                    response_format = formatSchema
                )
            )
        }

        if (!response.status.isSuccess()) {
            throw IllegalStateException("Gemini API error (${response.status.value}): ${response.bodyAsText()}")
        }
        val interaction = response.body<InteractionResponse>()
        val rawText = cleanJsonText(interaction.output_text)
        return json.decodeFromString<AnalysisResult>(rawText)
    }

    suspend fun generateModPlan(userPrompt: String, fileStructureSummary: List<String>): ModPlan {
        val proxy = proxyBaseUrl
        if (proxy != null) {
            val response = httpClient.post("$proxy/api/gemini/mod-plan") {
                contentType(ContentType.Application.Json)
                setBody(ModPlanProxyRequest(userPrompt, fileStructureSummary.take(100)))
            }
            if (!response.status.isSuccess()) {
                val errBody = response.bodyAsText()
                throw IllegalStateException("Backend mod-plan failed (${response.status.value}): $errBody")
            }
            return response.body()
        }

        val key = apiKey
            ?: throw IllegalStateException(
                "Configure APK_MODDER_API_URL (recommended backend proxy) or GEMINI_API_KEY environment variable."
            )

        val prompt = """
            User Command: "$userPrompt"

            Available Top-Level Files:
            ${fileStructureSummary.take(50).joinToString(", ")}

            Convert the command into specific file operations (REPLACE, APPEND, DELETE) on text/XML/Smali files.
            Return JSON matching ModPlan: { "summary": string, "actions": [ { "targetFile": string, "operation": "REPLACE|APPEND|DELETE", "searchPattern": string?, "replacementContent": string?, "description": string } ] }.
        """.trimIndent()

        val formatSchema = buildJsonObject {
            put("type", "text")
            put("mime_type", "application/json")
        }

        val response = httpClient.post("https://generativelanguage.googleapis.com/v1beta/interactions") {
            header("x-goog-api-key", key)
            header("User-Agent", "apk-modder-pro-kotlin-native")
            contentType(ContentType.Application.Json)
            setBody(
                InteractionRequest(
                    model = "gemini-helium",
                    input = prompt,
                    system_instruction = "You are an Android APK resource and manifest modification planner (Seyir Modu). Respond only with valid JSON.",
                    store = false,
                    response_format = formatSchema
                )
            )
        }

        if (!response.status.isSuccess()) {
            throw IllegalStateException("Gemini API error (${response.status.value}): ${response.bodyAsText()}")
        }
        val interaction = response.body<InteractionResponse>()
        val rawText = cleanJsonText(interaction.output_text)
        return json.decodeFromString<ModPlan>(rawText)
    }

    private fun cleanJsonText(raw: String?): String {
        val text = raw?.trim() ?: throw IllegalStateException("Empty AI response.")
        return text
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    fun close() {
        httpClient.close()
    }
}
