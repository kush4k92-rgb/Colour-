package com.example.data.ai

import com.example.data.model.ApiProtocol
import com.example.data.model.ModelInfo
import org.json.JSONArray
import org.json.JSONObject

data class VendorPreset(
    val vendorKey: String,
    val displayName: String,
    val groupTitle: String,
    val protocol: ApiProtocol,
    val defaultBaseUrl: String,
    val defaultModelId: String,
    val keyHint: String,
    val curatedModels: List<ModelTemplate>,
)

data class ModelTemplate(
    val id: String,
    val displayName: String,
    val contextWindow: String = "128K",
    val isFree: Boolean = false,
    val isLive: Boolean = false,
    val isFast: Boolean = false,
    val isQuality: Boolean = false,
)

/**
 * Open, extensible registry of Direct API vendors and Custom API protocols.
 * New providers or protocols can be registered here without breaking saved configs.
 */
object ProviderRegistry {

    val directVendors: List<VendorPreset> = listOf(
        VendorPreset(
            vendorKey = "gemini",
            displayName = "Gemini",
            groupTitle = "GOOGLE GEMINI",
            protocol = ApiProtocol.GEMINI_NATIVE,
            defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
            defaultModelId = "gemini-2.5-flash",
            keyHint = "AIza...",
            curatedModels = listOf(
                ModelTemplate("gemini-2.5-flash", "Gemini 2.5 Flash", "1M", isFree = true, isFast = true),
                ModelTemplate("gemini-2.5-pro", "Gemini 2.5 Pro", "1M", isQuality = true),
                ModelTemplate("gemini-2.0-flash-live-001", "Gemini 2.0 Flash Live", "1M", isFree = true, isLive = true, isFast = true),
                ModelTemplate("gemini-2.0-flash", "Gemini 2.0 Flash", "1M", isFree = true, isFast = true),
                ModelTemplate("gemini-2.0-flash-lite", "Gemini 2.0 Flash-Lite", "1M", isFree = true, isFast = true),
            ),
        ),
        VendorPreset(
            vendorKey = "openai",
            displayName = "OpenAI",
            groupTitle = "OPENAI DIRECT",
            protocol = ApiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.openai.com/v1",
            defaultModelId = "gpt-4o-mini",
            keyHint = "sk-...",
            curatedModels = listOf(
                ModelTemplate("gpt-4o-mini", "GPT-4o mini", "128K", isFast = true),
                ModelTemplate("gpt-4o", "GPT-4o", "128K", isQuality = true),
                ModelTemplate("gpt-4o-realtime-preview", "GPT-4o Realtime", "128K", isLive = true, isFast = true),
                ModelTemplate("gpt-4.1-mini", "GPT-4.1 mini", "1M", isFast = true),
                ModelTemplate("gpt-4.1", "GPT-4.1", "1M", isQuality = true),
                ModelTemplate("o4-mini", "o4-mini", "200K", isQuality = true),
            ),
        ),
        VendorPreset(
            vendorKey = "anthropic",
            displayName = "Anthropic",
            groupTitle = "ANTHROPIC DIRECT",
            protocol = ApiProtocol.ANTHROPIC_NATIVE,
            defaultBaseUrl = "https://api.anthropic.com/v1",
            defaultModelId = "claude-3-5-haiku-latest",
            keyHint = "sk-ant-...",
            curatedModels = listOf(
                ModelTemplate("claude-3-5-haiku-latest", "Claude 3.5 Haiku", "200K", isFast = true),
                ModelTemplate("claude-sonnet-4-20250514", "Claude Sonnet 4", "200K", isQuality = true),
                ModelTemplate("claude-3-7-sonnet-latest", "Claude 3.7 Sonnet", "200K", isQuality = true),
                ModelTemplate("claude-opus-4-20250514", "Claude Opus 4", "200K", isQuality = true),
            ),
        ),
        VendorPreset(
            vendorKey = "groq",
            displayName = "Groq",
            groupTitle = "GROQ CLOUD",
            protocol = ApiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.groq.com/openai/v1",
            defaultModelId = "llama-3.3-70b-versatile",
            keyHint = "gsk_...",
            curatedModels = listOf(
                ModelTemplate("llama-3.3-70b-versatile", "Llama 3.3 70B", "128K", isFree = true, isFast = true, isQuality = true),
                ModelTemplate("llama-3.1-8b-instant", "Llama 3.1 8B Instant", "128K", isFree = true, isFast = true),
                ModelTemplate("gemma2-9b-it", "Gemma 2 9B", "8K", isFree = true, isFast = true),
                ModelTemplate("qwen-qwq-32b", "Qwen QwQ 32B", "128K", isFree = true, isQuality = true),
            ),
        ),
        VendorPreset(
            vendorKey = "mistral",
            displayName = "Mistral",
            groupTitle = "MISTRAL AI",
            protocol = ApiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.mistral.ai/v1",
            defaultModelId = "mistral-small-latest",
            keyHint = "API key...",
            curatedModels = listOf(
                ModelTemplate("mistral-small-latest", "Mistral Small", "128K", isFree = true, isFast = true),
                ModelTemplate("mistral-large-latest", "Mistral Large", "128K", isQuality = true),
                ModelTemplate("codestral-latest", "Codestral", "256K", isFast = true),
                ModelTemplate("open-mistral-nemo", "Mistral Nemo", "128K", isFree = true, isFast = true),
            ),
        ),
    )

    val customProtocols: List<ApiProtocol> = listOf(
        ApiProtocol.OPENAI_COMPATIBLE,
        ApiProtocol.GEMINI_NATIVE,
        ApiProtocol.ANTHROPIC_NATIVE,
    )

    val customBaseUrlSuggestions: List<Pair<String, String>> = listOf(
        "OpenRouter" to "https://openrouter.ai/api/v1",
        "Together AI" to "https://api.together.xyz/v1",
        "DeepSeek" to "https://api.deepseek.com/v1",
        "Ollama (Local)" to "http://127.0.0.1:11434/v1",
        "LM Studio (Local)" to "http://127.0.0.1:1234/v1",
    )

    fun presetFor(vendorKey: String): VendorPreset? =
        directVendors.firstOrNull { it.vendorKey.equals(vendorKey, ignoreCase = true) }

    fun curatedModelsFor(
        vendorKey: String,
        providerId: String,
        providerName: String,
        protocolLabel: String,
    ): List<ModelInfo> {
        val preset = presetFor(vendorKey)
        if (preset != null) {
            return preset.curatedModels.map { t ->
                ModelInfo(
                    id = t.id,
                    displayName = t.displayName,
                    providerId = providerId,
                    providerName = providerName,
                    protocolLabel = protocolLabel,
                    contextWindow = t.contextWindow,
                    isFree = t.isFree,
                    isLive = t.isLive,
                    isFast = t.isFast,
                    isQuality = t.isQuality,
                )
            }
        }
        return emptyList()
    }

    fun inferFree(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return lower.contains(":free") ||
            lower.contains("free") ||
            lower.contains("flash-lite") ||
            lower.contains("gemini-2.0-flash") ||
            lower.contains("gemini-2.5-flash") ||
            lower.contains("llama-3.1-8b-instant") ||
            lower.contains("gemma")
    }

    fun inferLive(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return lower.contains("live") || lower.contains("realtime") || lower.contains("audio")
    }

    fun inferFast(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return lower.contains("flash") ||
            lower.contains("mini") ||
            lower.contains("haiku") ||
            lower.contains("instant") ||
            lower.contains("small") ||
            lower.contains("lite") ||
            lower.contains("8b") ||
            lower.contains("turbo")
    }

    fun inferQuality(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return lower.contains("pro") ||
            lower.contains("opus") ||
            lower.contains("sonnet") ||
            lower.contains("large") ||
            lower.contains("70b") ||
            lower.contains("405b") ||
            lower.contains("gpt-4o") && !lower.contains("mini") ||
            lower.contains("gpt-4.1") && !lower.contains("mini") ||
            lower.contains("r1") ||
            lower.contains("qwq")
    }

    fun inferContextWindow(modelId: String): String {
        val lower = modelId.lowercase()
        return when {
            lower.contains("gemini-2") || lower.contains("gemini-1.5") || lower.contains("gpt-4.1") -> "1M"
            lower.contains("claude") || lower.contains("o4-mini") || lower.contains("o3") -> "200K"
            lower.contains("codestral") -> "256K"
            lower.contains("gemma2-9b") -> "8K"
            else -> "128K"
        }
    }

    fun friendlyDisplayName(modelId: String): String {
        val clean = modelId.substringAfterLast('/')
        return clean
            .replace("-latest", "")
            .replace(":free", " (Free)")
            .split('-', '_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                when (part.lowercase()) {
                    "gpt" -> "GPT"
                    "ai" -> "AI"
                    "llm" -> "LLM"
                    "it" -> "IT"
                    "qwq" -> "QwQ"
                    else -> part.replaceFirstChar { it.uppercase() }
                }
            }
    }

    fun serializeModels(models: List<ModelInfo>): String {
        val arr = JSONArray()
        models.forEach { m ->
            val obj = JSONObject()
            obj.put("id", m.id)
            obj.put("displayName", m.displayName)
            obj.put("contextWindow", m.contextWindow)
            obj.put("isFree", m.isFree)
            obj.put("isLive", m.isLive)
            obj.put("isFast", m.isFast)
            obj.put("isQuality", m.isQuality)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun deserializeModels(
        json: String,
        providerId: String,
        providerName: String,
        protocolLabel: String,
    ): List<ModelInfo> {
        return runCatching {
            val arr = JSONArray(json)
            val list = mutableListOf<ModelInfo>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    ModelInfo(
                        id = obj.getString("id"),
                        displayName = obj.optString("displayName", obj.getString("id")),
                        providerId = providerId,
                        providerName = providerName,
                        protocolLabel = protocolLabel,
                        contextWindow = obj.optString("contextWindow", "128K"),
                        isFree = obj.optBoolean("isFree", false),
                        isLive = obj.optBoolean("isLive", false),
                        isFast = obj.optBoolean("isFast", false),
                        isQuality = obj.optBoolean("isQuality", false),
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }
}
