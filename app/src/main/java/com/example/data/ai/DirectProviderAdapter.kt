package com.example.data.ai

import com.example.data.local.ChatMessageEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.model.ApiProtocol
import com.example.data.model.ModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Per-vendor adapter routing Gemini native API, Anthropic Messages API,
 * and delegating OpenAI-compatible vendors (OpenAI, Groq, Mistral) to OpenAICompatibleAdapter.
 */
class DirectProviderAdapter(
    private val httpClient: OkHttpClient = OpenAICompatibleAdapter.defaultHttpClient(),
    private val openAiAdapter: OpenAICompatibleAdapter = OpenAICompatibleAdapter(httpClient),
) : ChatProvider {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun sendMessage(
        config: ProviderConfigEntity,
        apiKey: String?,
        modelId: String,
        messages: List<ChatMessageEntity>,
        systemPrompt: String,
    ): Result<String> {
        return when (ApiProtocol.fromId(config.protocol)) {
            ApiProtocol.GEMINI_NATIVE -> sendGemini(config, apiKey, modelId, messages, systemPrompt)
            ApiProtocol.ANTHROPIC_NATIVE -> sendAnthropic(config, apiKey, modelId, messages, systemPrompt)
            ApiProtocol.OPENAI_COMPATIBLE -> openAiAdapter.sendMessage(config, apiKey, modelId, messages, systemPrompt)
        }
    }

    override suspend fun listModels(
        config: ProviderConfigEntity,
        apiKey: String?,
    ): Result<List<ModelInfo>> {
        return when (ApiProtocol.fromId(config.protocol)) {
            ApiProtocol.GEMINI_NATIVE -> listGeminiModels(config, apiKey)
            ApiProtocol.ANTHROPIC_NATIVE -> listAnthropicModels(config, apiKey)
            ApiProtocol.OPENAI_COMPATIBLE -> openAiAdapter.listModels(config, apiKey)
        }
    }

    override suspend fun testConnection(
        config: ProviderConfigEntity,
        apiKey: String?,
        modelId: String,
    ): Result<Long> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val ping = listOf(
            ChatMessageEntity(sessionId = "test", role = "user", content = "Reply with only: OK")
        )
        sendMessage(config, apiKey, modelId, ping, "Respond with OK only.")
            .map { System.currentTimeMillis() - start }
    }

    private suspend fun sendGemini(
        config: ProviderConfigEntity,
        apiKey: String?,
        modelId: String,
        messages: List<ChatMessageEntity>,
        systemPrompt: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val key = apiKey?.trim().orEmpty()
            if (key.isEmpty()) {
                throw IllegalStateException("${config.name} requires an API key.")
            }
            val cleanModel = modelId.trim().removePrefix("models/")
            val base = config.baseUrl.trim().trimEnd('/')
                .ifEmpty { "https://generativelanguage.googleapis.com/v1beta" }
            val url = "$base/models/$cleanModel:generateContent?key=$key"

            val contents = JSONArray()
            messages
                .filter { !it.isError && it.content.isNotBlank() && it.role != "system" }
                .takeLast(24)
                .forEach { msg ->
                    val role = if (msg.role == "assistant") "model" else "user"
                    val text = if (!msg.attachmentName.isNullOrBlank()) {
                        "[Attached: ${msg.attachmentName}]\n${msg.content}"
                    } else {
                        msg.content
                    }
                    contents.put(
                        JSONObject()
                            .put("role", role)
                            .put("parts", JSONArray().put(JSONObject().put("text", text)))
                    )
                }

            val body = JSONObject().put("contents", contents)
            if (systemPrompt.isNotBlank()) {
                body.put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt.trim())))
                )
            }
            body.put("generationConfig", JSONObject().put("temperature", 0.7))

            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseHttpError(response.code, raw, config.name))
                }
                val json = JSONObject(raw)
                val candidates = json.optJSONArray("candidates")
                    ?: throw IllegalStateException("${config.name} returned no candidates.")
                if (candidates.length() == 0) {
                    throw IllegalStateException("${config.name} returned an empty response.")
                }
                val parts = candidates.getJSONObject(0)
                    .optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: throw IllegalStateException("${config.name} returned no text content.")
                val text = buildString {
                    for (i in 0 until parts.length()) {
                        val partText = parts.optJSONObject(i)?.optString("text")
                        if (!partText.isNullOrEmpty()) append(partText)
                    }
                }.trim()
                text.ifEmpty { throw IllegalStateException("${config.name} returned blank text.") }
            }
        }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, config.name), it) }
    }

    private suspend fun listGeminiModels(
        config: ProviderConfigEntity,
        apiKey: String?,
    ): Result<List<ModelInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val key = apiKey?.trim().orEmpty()
            if (key.isEmpty()) throw IllegalStateException("Enter your Gemini API key first.")
            val base = config.baseUrl.trim().trimEnd('/')
                .ifEmpty { "https://generativelanguage.googleapis.com/v1beta" }
            val url = "$base/models?key=$key"

            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseHttpError(response.code, raw, config.name))
                }
                val json = JSONObject(raw)
                val models = json.optJSONArray("models") ?: JSONArray()
                val protocolLabel = if (config.providerType == "DIRECT") "DIRECT" else "GEMINI"
                val out = mutableListOf<ModelInfo>()
                for (i in 0 until models.length()) {
                    val obj = models.optJSONObject(i) ?: continue
                    val fullName = obj.optString("name")
                    val id = fullName.removePrefix("models/").trim()
                    if (id.isEmpty()) continue
                    val methods = obj.optJSONArray("supportedGenerationMethods")
                    val supportsGen = if (methods != null) {
                        (0 until methods.length()).any {
                            val m = methods.optString(it)
                            m == "generateContent" || m == "bidiGenerateContent"
                        }
                    } else true
                    if (!supportsGen) continue

                    val inputLimit = obj.optInt("inputTokenLimit", 0)
                    val ctx = when {
                        inputLimit >= 1_000_000 -> "${inputLimit / 1_000_000}M"
                        inputLimit >= 1_000 -> "${inputLimit / 1_000}K"
                        else -> ProviderRegistry.inferContextWindow(id)
                    }
                    out.add(
                        ModelInfo(
                            id = id,
                            displayName = obj.optString("displayName").ifBlank { ProviderRegistry.friendlyDisplayName(id) },
                            providerId = config.id,
                            providerName = config.name,
                            protocolLabel = protocolLabel,
                            contextWindow = ctx,
                            isFree = ProviderRegistry.inferFree(id),
                            isLive = ProviderRegistry.inferLive(id),
                            isFast = ProviderRegistry.inferFast(id),
                            isQuality = ProviderRegistry.inferQuality(id),
                        )
                    )
                }
                out.sortedWith(
                    compareByDescending<ModelInfo> { it.isLive }
                        .thenByDescending { it.isFree }
                        .thenBy { it.displayName.lowercase() }
                )
            }
        }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, config.name), it) }
    }

    private suspend fun sendAnthropic(
        config: ProviderConfigEntity,
        apiKey: String?,
        modelId: String,
        messages: List<ChatMessageEntity>,
        systemPrompt: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val key = apiKey?.trim().orEmpty()
            if (key.isEmpty()) throw IllegalStateException("${config.name} requires an API key.")
            val base = config.baseUrl.trim().trimEnd('/').ifEmpty { "https://api.anthropic.com/v1" }
            val url = "$base/messages"

            val arr = JSONArray()
            messages
                .filter { !it.isError && it.content.isNotBlank() && it.role != "system" }
                .takeLast(24)
                .forEach { msg ->
                    val role = if (msg.role == "assistant") "assistant" else "user"
                    val text = if (!msg.attachmentName.isNullOrBlank()) {
                        "[Attached: ${msg.attachmentName}]\n${msg.content}"
                    } else {
                        msg.content
                    }
                    arr.put(JSONObject().put("role", role).put("content", text))
                }

            val body = JSONObject()
                .put("model", modelId.trim())
                .put("max_tokens", 1024)
                .put("messages", arr)
            if (systemPrompt.isNotBlank()) {
                body.put("system", systemPrompt.trim())
            }

            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("x-api-key", key)
                .header("anthropic-version", "2023-06-01")
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseHttpError(response.code, raw, config.name))
                }
                val json = JSONObject(raw)
                val content = json.optJSONArray("content")
                    ?: throw IllegalStateException("${config.name} returned empty content.")
                val text = buildString {
                    for (i in 0 until content.length()) {
                        val block = content.optJSONObject(i)
                        if (block?.optString("type") == "text") {
                            append(block.optString("text"))
                        }
                    }
                }.trim()
                text.ifEmpty { throw IllegalStateException("${config.name} returned blank text.") }
            }
        }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, config.name), it) }
    }

    private suspend fun listAnthropicModels(
        config: ProviderConfigEntity,
        apiKey: String?,
    ): Result<List<ModelInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val key = apiKey?.trim().orEmpty()
            if (key.isEmpty()) throw IllegalStateException("Enter your Anthropic API key first.")
            val base = config.baseUrl.trim().trimEnd('/').ifEmpty { "https://api.anthropic.com/v1" }
            val url = "$base/models"

            val request = Request.Builder()
                .url(url)
                .header("x-api-key", key)
                .header("anthropic-version", "2023-06-01")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseHttpError(response.code, raw, config.name))
                }
                val json = JSONObject(raw)
                val data = json.optJSONArray("data") ?: JSONArray()
                val out = mutableListOf<ModelInfo>()
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) continue
                    out.add(
                        ModelInfo(
                            id = id,
                            displayName = obj.optString("display_name").ifBlank { ProviderRegistry.friendlyDisplayName(id) },
                            providerId = config.id,
                            providerName = config.name,
                            protocolLabel = "DIRECT",
                            contextWindow = "200K",
                            isFree = false,
                            isLive = false,
                            isFast = ProviderRegistry.inferFast(id),
                            isQuality = ProviderRegistry.inferQuality(id),
                        )
                    )
                }
                out
            }
        }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, config.name), it) }
    }
}
