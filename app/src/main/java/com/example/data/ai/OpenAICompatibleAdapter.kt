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
import java.util.concurrent.TimeUnit

/**
 * Generic adapter for any endpoint implementing the OpenAI chat-completions schema.
 * Covers OpenAI, Groq, Mistral, OpenRouter, Together, DeepSeek, Ollama, LM Studio, and local servers.
 */
class OpenAICompatibleAdapter(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : ChatProvider {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun sendMessage(
        config: ProviderConfigEntity,
        apiKey: String?,
        modelId: String,
        messages: List<ChatMessageEntity>,
        systemPrompt: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(config.baseUrl)
            val url = "$base/chat/completions"

            val payloadMessages = JSONArray()
            if (systemPrompt.isNotBlank()) {
                payloadMessages.put(
                    JSONObject()
                        .put("role", "system")
                        .put("content", systemPrompt.trim())
                )
            }
            messages
                .filter { !it.isError && it.content.isNotBlank() && it.role != "system" }
                .takeLast(24)
                .forEach { msg ->
                    val role = if (msg.role == "assistant") "assistant" else "user"
                    val content = if (!msg.attachmentName.isNullOrBlank()) {
                        "[Attached: ${msg.attachmentName}]\n${msg.content}"
                    } else {
                        msg.content
                    }
                    payloadMessages.put(
                        JSONObject()
                            .put("role", role)
                            .put("content", content)
                    )
                }

            val bodyJson = JSONObject()
                .put("model", modelId.trim())
                .put("messages", payloadMessages)
                .put("temperature", 0.7)

            val requestBuilder = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))

            if (!apiKey.isNullOrBlank()) {
                requestBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }
            if (base.contains("openrouter.ai", ignoreCase = true)) {
                requestBuilder.header("HTTP-Referer", "https://vesper.local")
                requestBuilder.header("X-Title", "Vesper Assistant")
            }

            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseHttpError(response.code, raw, config.name))
                }
                val json = JSONObject(raw)
                val choices = json.optJSONArray("choices")
                    ?: throw IllegalStateException("${config.name} returned no choices.")
                if (choices.length() == 0) {
                    throw IllegalStateException("${config.name} returned an empty response.")
                }
                val first = choices.getJSONObject(0)
                val messageObj = first.optJSONObject("message")
                val content = when (val c = messageObj?.opt("content")) {
                    is String -> c
                    is JSONArray -> buildString {
                        for (i in 0 until c.length()) {
                            val item = c.optJSONObject(i)
                            if (item?.has("text") == true) append(item.optString("text"))
                        }
                    }
                    else -> first.optString("text", "")
                }
                content.trim().ifEmpty {
                    throw IllegalStateException("${config.name} returned empty message text.")
                }
            }
        }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, config.name), it) }
    }

    override suspend fun listModels(
        config: ProviderConfigEntity,
        apiKey: String?,
    ): Result<List<ModelInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(config.baseUrl)
            val url = "$base/models"

            val requestBuilder = Request.Builder()
                .url(url)
                .get()

            if (!apiKey.isNullOrBlank()) {
                requestBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }

            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseHttpError(response.code, raw, config.name))
                }
                val json = JSONObject(raw)
                val data = json.optJSONArray("data") ?: JSONArray()
                val protocolLabel = if (config.providerType == "DIRECT") "DIRECT" else ApiProtocol.fromId(config.protocol).shortLabel
                val result = mutableListOf<ModelInfo>()
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) continue
                    val ctxLen = obj.optInt("context_length", 0)
                    val ctxString = if (ctxLen > 0) formatContextWindow(ctxLen) else ProviderRegistry.inferContextWindow(id)
                    val pricingObj = obj.optJSONObject("pricing")
                    val promptPrice = pricingObj?.optString("prompt")?.toDoubleOrNull()
                    val isFree = ProviderRegistry.inferFree(id) || promptPrice == 0.0
                    val name = obj.optString("name").takeIf { it.isNotBlank() }
                        ?: ProviderRegistry.friendlyDisplayName(id)
                    result.add(
                        ModelInfo(
                            id = id,
                            displayName = name,
                            providerId = config.id,
                            providerName = config.name,
                            protocolLabel = protocolLabel,
                            contextWindow = ctxString,
                            isFree = isFree,
                            isLive = ProviderRegistry.inferLive(id),
                            isFast = ProviderRegistry.inferFast(id),
                            isQuality = ProviderRegistry.inferQuality(id),
                        )
                    )
                }
                result.sortedWith(
                    compareByDescending<ModelInfo> { it.isLive }
                        .thenByDescending { it.isFree }
                        .thenBy { it.displayName.lowercase() }
                )
            }
        }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, config.name), it) }
    }

    override suspend fun testConnection(
        config: ProviderConfigEntity,
        apiKey: String?,
        modelId: String,
    ): Result<Long> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val testMessage = listOf(
            ChatMessageEntity(
                sessionId = "test",
                role = "user",
                content = "Reply with only: OK",
            )
        )
        sendMessage(config, apiKey, modelId, testMessage, "Respond with OK only.")
            .map { System.currentTimeMillis() - start }
    }

    private fun normalizeBaseUrl(raw: String): String =
        raw.trim().trimEnd('/').ifEmpty { "https://api.openai.com/v1" }

    private fun formatContextWindow(tokens: Int): String = when {
        tokens >= 1_000_000 -> "${tokens / 1_000_000}M"
        tokens >= 1_000 -> "${tokens / 1_000}K"
        else -> "$tokens"
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
