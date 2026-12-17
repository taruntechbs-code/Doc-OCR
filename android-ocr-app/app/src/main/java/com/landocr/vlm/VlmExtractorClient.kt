package com.landocr.vlm

import android.util.Base64
import com.landocr.model.GeminiDocumentExtraction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

enum class VlmMode(val label: String) {
    OFFLINE_ONLY("Offline Only"),
    HTTP_PROXY("Proxy URL"),
    GEMINI_DIRECT("Gemini Direct")
}

/**
 * Runtime-only VLM endpoint configuration. Never hardcode API keys or secrets.
 */
data class VlmClientConfig(
    val mode: VlmMode = VlmMode.OFFLINE_ONLY,
    val proxyUrl: String = "",
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash"
)

interface VlmExtractorClient {
    suspend fun extract(job: VlmEscalationJob, imageBytes: ByteArray): Result<GeminiDocumentExtraction>
}

/**
 * HTTP proxy VLM client using `HttpURLConnection` (zero extra network dependencies).
 * Targets an explicitly configured backend proxy (e.g., laptop/hotspot LAN server).
 */
class HttpProxyVlmClient(
    private val endpointUrl: String,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 60_000
) : VlmExtractorClient {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun extract(
        job: VlmEscalationJob,
        imageBytes: ByteArray
    ): Result<GeminiDocumentExtraction> = withContext(Dispatchers.IO) {
        runCatching {
            require(endpointUrl.isNotBlank()) { "VLM proxy URL is blank" }
            val b64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
            val payload = buildJsonObject {
                put("jobId", JsonPrimitive(job.id))
                put("sourceFile", JsonPrimitive(job.sourceFile))
                put("pageIndex", JsonPrimitive(job.pageIndex))
                put("docTypeHint", JsonPrimitive(job.docTypeHint))
                put("rawOcrText", JsonPrimitive(job.rawOcrText))
                put("fallbackReasons", JsonArray(job.fallbackReasons.map { JsonPrimitive(it) }))
                put("imageBase64Jpeg", JsonPrimitive(b64))
                job.draftExtraction?.let {
                    put("draftExtraction", json.parseToJsonElement(json.encodeToString(it)))
                }
            }

            val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                } else {
                    val err = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
                    throw IllegalStateException("Proxy HTTP $code: $err")
                }
                json.decodeFromString<GeminiDocumentExtraction>(body)
            } finally {
                conn.disconnect()
            }
        }
    }
}

/**
 * Configurable direct Gemini multimodal JSON client reading runtime API key only.
 */
class GeminiDirectVlmClient(
    private val apiKey: String,
    private val model: String = "gemini-2.5-flash",
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 60_000
) : VlmExtractorClient {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun extract(
        job: VlmEscalationJob,
        imageBytes: ByteArray
    ): Result<GeminiDocumentExtraction> = withContext(Dispatchers.IO) {
        runCatching {
            require(apiKey.isNotBlank()) { "Gemini API key not configured at runtime" }
            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val b64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)

            val promptText = buildString {
                appendLine("Extract structured Tamil Nadu land record fields matching gemini_document_extraction.schema.json.")
                appendLine("source_file: ${job.sourceFile}")
                appendLine("doc_type_hint: ${job.docTypeHint}")
                appendLine("fallback_reasons: ${job.fallbackReasons.joinToString()}")
                appendLine("on_device_ocr_text:")
                appendLine(job.rawOcrText.take(4000))
            }

            val bodyJson = buildJsonObject {
                put(
                    "contents",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put(
                                    "parts",
                                    buildJsonArray {
                                        add(buildJsonObject { put("text", JsonPrimitive(promptText)) })
                                        add(
                                            buildJsonObject {
                                                put(
                                                    "inline_data",
                                                    buildJsonObject {
                                                        put("mime_type", JsonPrimitive("image/jpeg"))
                                                        put("data", JsonPrimitive(b64))
                                                    }
                                                )
                                            }
                                        )
                                    }
                                )
                            }
                        )
                    }
                )
                put(
                    "generationConfig",
                    buildJsonObject {
                        put("responseMimeType", JsonPrimitive("application/json"))
                        put("temperature", JsonPrimitive(0.1))
                    }
                )
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(bodyJson.toString())
                }
                val code = conn.responseCode
                val respText = if (code in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                } else {
                    val err = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
                    throw IllegalStateException("Gemini HTTP $code: $err")
                }

                val root = json.parseToJsonElement(respText).jsonObject
                val textPayload = root["candidates"]
                    ?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("content")
                    ?.jsonObject?.get("parts")
                    ?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("text")
                    ?.jsonPrimitive?.content
                    ?: throw IllegalStateException("Empty Gemini candidate response")

                json.decodeFromString<GeminiDocumentExtraction>(textPayload)
            } finally {
                conn.disconnect()
            }
        }
    }
}
