package com.example.execution.api

import com.example.core.database.CustomEndpointEntity
import com.example.core.model.ApiProviderFormat
import com.example.core.security.SensitiveContentDetector
import com.example.core.security.WorkspacePathGuard
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.UnknownServiceException
import java.util.concurrent.TimeUnit

data class ApiChatMessage(
    val role: String, // "system", "user", "assistant"
    val content: String
)

data class ApiCompletionResult(
    val content: String,
    val modelUsed: String,
    val latencyMs: Long,
    val usageSummary: String = ""
)

data class EndpointTestResult(
    val ok: Boolean,
    val message: String,
    val discoveredModels: List<String> = emptyList(),
    val latencyMs: Long = 0L
)

class CustomApiEndpointClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val jsonMapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )
    private val headerMapAdapter = moshi.adapter<Map<String, String>>(
        Types.newParameterizedType(Map::class.java, String::class.java, String::class.java)
    )
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun sendChatCompletion(
        endpoint: CustomEndpointEntity,
        apiKey: String?,
        systemPrompt: String,
        historyMessages: List<ApiChatMessage>,
        userPrompt: String,
        overrideModel: String? = null
    ): Result<ApiCompletionResult> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val format = parseFormat(endpoint.providerFormat)
        val model = resolveModel(endpoint, format, overrideModel)

        if (!WorkspacePathGuard.isSafeWebUrl(endpoint.baseUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("Base URL tidak valid (${endpoint.baseUrl}). Gunakan https:// atau http://127.0.0.1.")
            )
        }
        if (model.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Model ID kosong untuk endpoint '${endpoint.name}'. Isi Default Model di endpoint atau pilih model untuk agent.")
            )
        }

        val targetUrl = buildChatUrl(endpoint.baseUrl, format, model)
        val customHeaders = parseCustomHeaders(endpoint.customHeadersJson)
        val cleanKey = apiKey?.trim().orEmpty()

        val payloadMap: Map<String, Any?> = when (format) {
            ApiProviderFormat.OPENAI_COMPATIBLE -> {
                val msgs = buildList {
                    if (systemPrompt.isNotBlank()) {
                        add(mapOf("role" to "system", "content" to systemPrompt))
                    }
                    historyMessages.forEach { msg ->
                        val normRole = when (msg.role.lowercase()) {
                            "assistant", "model" -> "assistant"
                            "system" -> "system"
                            else -> "user"
                        }
                        if (msg.content.isNotBlank()) {
                            add(mapOf("role" to normRole, "content" to msg.content))
                        }
                    }
                    if (userPrompt.isNotBlank()) {
                        add(mapOf("role" to "user", "content" to userPrompt))
                    }
                }
                mapOf(
                    "model" to model,
                    "messages" to msgs
                )
            }

            ApiProviderFormat.ANTHROPIC -> {
                val msgs = normalizeAnthropicMessages(historyMessages, userPrompt)
                buildMap {
                    put("model", model)
                    put("max_tokens", 4096)
                    if (systemPrompt.isNotBlank()) {
                        put("system", systemPrompt)
                    }
                    put("messages", msgs)
                }
            }

            ApiProviderFormat.GEMINI -> {
                val contents = buildList {
                    historyMessages.forEach { msg ->
                        if (msg.content.isNotBlank() && !msg.role.equals("system", ignoreCase = true)) {
                            val role = if (msg.role.equals("assistant", ignoreCase = true) || msg.role.equals("model", ignoreCase = true)) {
                                "model"
                            } else {
                                "user"
                            }
                            add(mapOf("role" to role, "parts" to listOf(mapOf("text" to msg.content))))
                        }
                    }
                    if (userPrompt.isNotBlank()) {
                        add(mapOf("role" to "user", "parts" to listOf(mapOf("text" to userPrompt))))
                    }
                }
                buildMap {
                    put("contents", contents)
                    if (systemPrompt.isNotBlank()) {
                        put("systemInstruction", mapOf("parts" to listOf(mapOf("text" to systemPrompt))))
                    }
                }
            }
        }

        val requestBuilder = Request.Builder()
            .url(targetUrl)
            .post(jsonMapAdapter.toJson(payloadMap).toRequestBody(jsonMediaType))
            .header("Accept", "application/json")

        applyAuthAndCustomHeaders(requestBuilder, format, cleanKey, customHeaders)

        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val latency = System.currentTimeMillis() - started
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(rawBody).ifBlank { rawBody.take(300) }
                    val authHint = if ((response.code == 401 || response.code == 403) && cleanKey.isBlank()) {
                        " (API Key belum diisi untuk endpoint ini.)"
                    } else ""
                    return@withContext Result.failure(
                        IllegalStateException("HTTP ${response.code} dari '${endpoint.name}'$authHint: ${SensitiveContentDetector.redactForLog(detail)}")
                    )
                }
                val parsed = parseCompletionResponse(rawBody, format, model, latency)
                if (parsed.content.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("Endpoint '${endpoint.name}' mengembalikan respons kosong untuk model '$model'.")
                    )
                }
                Result.success(parsed)
            }
        } catch (e: UnknownServiceException) {
            Result.failure(
                IllegalStateException(
                    "HTTP non-HTTPS diblokir Android untuk host remote (${extractHost(endpoint.baseUrl)}). Gunakan URL https:// atau tunnel loopback http://127.0.0.1."
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Gagal menghubungi '${endpoint.name}': ${SensitiveContentDetector.redactForLog(e.message ?: e.javaClass.simpleName)}")
            )
        }
    }

    suspend fun fetchModels(
        endpoint: CustomEndpointEntity,
        apiKey: String?
    ): EndpointTestResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        if (!WorkspacePathGuard.isSafeWebUrl(endpoint.baseUrl)) {
            return@withContext EndpointTestResult(
                ok = false,
                message = "Base URL tidak valid (${endpoint.baseUrl}). Harus diawali https:// atau http://."
            )
        }
        val format = parseFormat(endpoint.providerFormat)
        val modelsUrl = buildModelsUrl(endpoint.baseUrl, format)
        val customHeaders = parseCustomHeaders(endpoint.customHeadersJson)
        val cleanKey = apiKey?.trim().orEmpty()

        val requestBuilder = Request.Builder()
            .url(modelsUrl)
            .get()
            .header("Accept", "application/json")
        applyAuthAndCustomHeaders(requestBuilder, format, cleanKey, customHeaders)

        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val latency = System.currentTimeMillis() - started
                if (response.isSuccessful) {
                    val models = parseModelsResponse(rawBody, format)
                    val msg = if (models.isNotEmpty()) {
                        "Terhubung ke '${endpoint.name}' (${latency}ms) · Ditemukan ${models.size} model."
                    } else {
                        "Terhubung ke '${endpoint.name}' (${latency}ms), tetapi daftar /models kosong. Isi Model ID manual."
                    }
                    EndpointTestResult(
                        ok = true,
                        message = msg,
                        discoveredModels = models,
                        latencyMs = latency
                    )
                } else {
                    val errDetail = extractErrorMessage(rawBody).ifBlank { rawBody.take(220) }
                    EndpointTestResult(
                        ok = false,
                        message = "HTTP ${response.code} saat cek model (${modelsUrl}): ${SensitiveContentDetector.redactForLog(errDetail)}",
                        latencyMs = latency
                    )
                }
            }
        } catch (e: UnknownServiceException) {
            EndpointTestResult(
                ok = false,
                message = "Cleartext HTTP hanya diizinkan untuk 127.0.0.1/localhost. Gunakan HTTPS untuk host '${extractHost(endpoint.baseUrl)}'.",
                latencyMs = System.currentTimeMillis() - started
            )
        } catch (e: Exception) {
            EndpointTestResult(
                ok = false,
                message = "Koneksi gagal ke '${endpoint.name}': ${SensitiveContentDetector.redactForLog(e.message ?: e.javaClass.simpleName)}",
                latencyMs = System.currentTimeMillis() - started
            )
        }
    }

    internal fun buildChatUrl(rawBaseUrl: String, format: ApiProviderFormat, model: String): String {
        val base = rawBaseUrl.trim().trimEnd('/')
        return when (format) {
            ApiProviderFormat.OPENAI_COMPATIBLE -> when {
                base.endsWith("/chat/completions", ignoreCase = true) -> base
                Regex(".*/v\\d+([a-z0-9_/-]*)?$", RegexOption.IGNORE_CASE).matches(base) -> "$base/chat/completions"
                else -> "$base/v1/chat/completions"
            }

            ApiProviderFormat.ANTHROPIC -> when {
                base.endsWith("/messages", ignoreCase = true) -> base
                Regex(".*/v\\d+$", RegexOption.IGNORE_CASE).matches(base) -> "$base/messages"
                else -> "$base/v1/messages"
            }

            ApiProviderFormat.GEMINI -> {
                val cleanModel = model.trim().removePrefix("models/")
                val versionedBase = when {
                    base.contains("/v1beta", ignoreCase = true) || Regex(".*/v\\d+$", RegexOption.IGNORE_CASE).matches(base) -> base
                    else -> "$base/v1beta"
                }
                "$versionedBase/models/$cleanModel:generateContent"
            }
        }
    }

    internal fun buildModelsUrl(rawBaseUrl: String, format: ApiProviderFormat): String {
        val base = rawBaseUrl.trim().trimEnd('/')
        return when (format) {
            ApiProviderFormat.OPENAI_COMPATIBLE -> {
                val stripped = base.removeSuffix("/chat/completions").removeSuffix("/completions")
                when {
                    stripped.endsWith("/models", ignoreCase = true) -> stripped
                    Regex(".*/v\\d+([a-z0-9_/-]*)?$", RegexOption.IGNORE_CASE).matches(stripped) -> "$stripped/models"
                    else -> "$stripped/v1/models"
                }
            }

            ApiProviderFormat.ANTHROPIC -> {
                val stripped = base.removeSuffix("/messages")
                when {
                    stripped.endsWith("/models", ignoreCase = true) -> stripped
                    Regex(".*/v\\d+$", RegexOption.IGNORE_CASE).matches(stripped) -> "$stripped/models"
                    else -> "$stripped/v1/models"
                }
            }

            ApiProviderFormat.GEMINI -> {
                val versionedBase = when {
                    base.contains("/v1beta", ignoreCase = true) || Regex(".*/v\\d+$", RegexOption.IGNORE_CASE).matches(base) -> base
                    else -> "$base/v1beta"
                }
                "$versionedBase/models"
            }
        }
    }

    internal fun parseModelsResponse(rawJson: String, format: ApiProviderFormat): List<String> {
        val root = runCatching { jsonMapAdapter.fromJson(rawJson) }.getOrNull() ?: return emptyList()
        return when (format) {
            ApiProviderFormat.OPENAI_COMPATIBLE, ApiProviderFormat.ANTHROPIC -> {
                val data = root["data"] as? List<*> ?: root["models"] as? List<*> ?: return emptyList()
                data.mapNotNull { entry ->
                    when (entry) {
                        is Map<*, *> -> (entry["id"] ?: entry["name"])?.toString()?.trim()?.takeIf { it.isNotBlank() }
                        is String -> entry.trim().takeIf { it.isNotBlank() }
                        else -> null
                    }
                }.distinct()
            }

            ApiProviderFormat.GEMINI -> {
                val models = root["models"] as? List<*> ?: return emptyList()
                models.mapNotNull { entry ->
                    val map = entry as? Map<*, *> ?: return@mapNotNull null
                    val supported = (map["supportedGenerationMethods"] as? List<*>)?.map { it.toString() }.orEmpty()
                    if (supported.isNotEmpty() && "generateContent" !in supported) return@mapNotNull null
                    map["name"]?.toString()?.removePrefix("models/")?.trim()?.takeIf { it.isNotBlank() }
                }.distinct()
            }
        }
    }

    internal fun parseCompletionResponse(
        rawJson: String,
        format: ApiProviderFormat,
        fallbackModel: String,
        latencyMs: Long
    ): ApiCompletionResult {
        val root = runCatching { jsonMapAdapter.fromJson(rawJson) }.getOrNull()
            ?: return ApiCompletionResult(content = rawJson.trim(), modelUsed = fallbackModel, latencyMs = latencyMs)

        return when (format) {
            ApiProviderFormat.OPENAI_COMPATIBLE -> {
                val modelUsed = root["model"]?.toString()?.takeIf { it.isNotBlank() } ?: fallbackModel
                val choices = root["choices"] as? List<*>
                val firstChoice = choices?.firstOrNull() as? Map<*, *>
                val message = firstChoice?.get("message") as? Map<*, *>
                val contentText = extractContentField(message?.get("content"))
                    .ifBlank { extractContentField(message?.get("reasoning_content")) }
                    .ifBlank { firstChoice?.get("text")?.toString().orEmpty() }
                val usage = (root["usage"] as? Map<*, *>)?.let { u ->
                    val total = (u["total_tokens"] as? Number)?.toLong()
                    if (total != null) "${total} tok" else ""
                }.orEmpty()
                ApiCompletionResult(content = contentText.trim(), modelUsed = modelUsed, latencyMs = latencyMs, usageSummary = usage)
            }

            ApiProviderFormat.ANTHROPIC -> {
                val modelUsed = root["model"]?.toString()?.takeIf { it.isNotBlank() } ?: fallbackModel
                val contentList = root["content"] as? List<*>
                val text = contentList.orEmpty().mapNotNull { block ->
                    val b = block as? Map<*, *> ?: return@mapNotNull null
                    if (b["type"]?.toString() == "text") b["text"]?.toString() else null
                }.joinToString("\n").trim()
                val usage = (root["usage"] as? Map<*, *>)?.let { u ->
                    val inp = (u["input_tokens"] as? Number)?.toLong() ?: 0L
                    val out = (u["output_tokens"] as? Number)?.toLong() ?: 0L
                    if (inp + out > 0) "${inp + out} tok" else ""
                }.orEmpty()
                ApiCompletionResult(content = text, modelUsed = modelUsed, latencyMs = latencyMs, usageSummary = usage)
            }

            ApiProviderFormat.GEMINI -> {
                val modelUsed = root["modelVersion"]?.toString()?.takeIf { it.isNotBlank() } ?: fallbackModel
                val candidates = root["candidates"] as? List<*>
                val firstCand = candidates?.firstOrNull() as? Map<*, *>
                val contentMap = firstCand?.get("content") as? Map<*, *>
                val parts = contentMap?.get("parts") as? List<*>
                val text = parts.orEmpty().mapNotNull { p ->
                    (p as? Map<*, *>)?.get("text")?.toString()
                }.joinToString("").trim()
                val usage = (root["usageMetadata"] as? Map<*, *>)?.let { u ->
                    val total = (u["totalTokenCount"] as? Number)?.toLong()
                    if (total != null) "$total tok" else ""
                }.orEmpty()
                ApiCompletionResult(content = text, modelUsed = modelUsed, latencyMs = latencyMs, usageSummary = usage)
            }
        }
    }

    private fun extractContentField(raw: Any?): String {
        return when (raw) {
            is String -> raw
            is List<*> -> raw.mapNotNull { part ->
                when (part) {
                    is Map<*, *> -> part["text"]?.toString()
                    is String -> part
                    else -> null
                }
            }.joinToString("")
            else -> ""
        }
    }

    private fun normalizeAnthropicMessages(
        historyMessages: List<ApiChatMessage>,
        userPrompt: String
    ): List<Map<String, String>> {
        val merged = mutableListOf<Pair<String, String>>()
        val allInputs = historyMessages.filter {
            it.content.isNotBlank() && !it.role.equals("system", ignoreCase = true)
        } + listOfNotNull(userPrompt.takeIf { it.isNotBlank() }?.let { ApiChatMessage("user", it) })

        for (msg in allInputs) {
            val role = if (msg.role.equals("assistant", ignoreCase = true) || msg.role.equals("model", ignoreCase = true)) {
                "assistant"
            } else {
                "user"
            }
            if (merged.isEmpty() && role == "assistant") {
                // Anthropic requires first turn to be user
                merged.add("user" to "(Konteks percakapan sebelumnya)")
            }
            if (merged.isNotEmpty() && merged.last().first == role) {
                val prev = merged.removeAt(merged.lastIndex)
                merged.add(role to "${prev.second}\n\n${msg.content}")
            } else {
                merged.add(role to msg.content)
            }
        }
        return merged.map { (role, content) -> mapOf("role" to role, "content" to content) }
    }

    private fun applyAuthAndCustomHeaders(
        builder: Request.Builder,
        format: ApiProviderFormat,
        apiKey: String,
        customHeaders: Map<String, String>
    ) {
        if (apiKey.isNotBlank()) {
            when (format) {
                ApiProviderFormat.OPENAI_COMPATIBLE -> builder.header("Authorization", "Bearer $apiKey")
                ApiProviderFormat.ANTHROPIC -> {
                    builder.header("x-api-key", apiKey)
                    builder.header("anthropic-version", "2023-06-01")
                }
                ApiProviderFormat.GEMINI -> builder.header("x-goog-api-key", apiKey)
            }
        } else if (format == ApiProviderFormat.ANTHROPIC) {
            builder.header("anthropic-version", "2023-06-01")
        }

        customHeaders.forEach { (k, v) ->
            val cleanKey = k.trim()
            val cleanVal = v.trim()
            if (cleanKey.isNotBlank() && !cleanKey.contains('\n') && !cleanKey.contains('\r') &&
                !cleanVal.contains('\n') && !cleanVal.contains('\r')
            ) {
                builder.header(cleanKey, cleanVal)
            }
        }
    }

    private fun parseCustomHeaders(rawJson: String): Map<String, String> {
        if (rawJson.isBlank() || rawJson.trim() == "{}") return emptyMap()
        return runCatching { headerMapAdapter.fromJson(rawJson) }.getOrNull().orEmpty()
    }

    private fun extractErrorMessage(rawBody: String): String {
        val root = runCatching { jsonMapAdapter.fromJson(rawBody) }.getOrNull() ?: return ""
        val err = root["error"]
        return when (err) {
            is Map<*, *> -> err["message"]?.toString().orEmpty()
            is String -> err
            else -> root["message"]?.toString().orEmpty()
        }
    }

    private fun resolveModel(
        endpoint: CustomEndpointEntity,
        format: ApiProviderFormat,
        overrideModel: String?
    ): String {
        val cleanOverride = overrideModel?.trim().orEmpty().takeIf {
            it.isNotBlank() &&
                !it.contains(" ") &&
                !it.contains("(") &&
                !it.equals("default", ignoreCase = true) &&
                !it.equals("Runtime default", ignoreCase = true)
        }
        return cleanOverride
            ?: endpoint.defaultModel.trim().ifBlank { format.defaultModelPlaceholder }
    }

    private fun parseFormat(raw: String): ApiProviderFormat {
        return runCatching { ApiProviderFormat.valueOf(raw) }.getOrDefault(ApiProviderFormat.OPENAI_COMPATIBLE)
    }

    private fun extractHost(url: String): String {
        return runCatching { URI(url.trim()).host ?: url }.getOrDefault(url)
    }
}
