package com.example.data.ai

import com.example.data.local.ChatMessageEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.model.ModelInfo
import com.example.data.model.ProviderType
import com.example.data.model.RouterMode
import com.example.data.model.RouterResult
import com.example.security.ApiKeyStore

/**
 * Smart Router picks the best model & provider based on:
 * - User's explicit active selection (attempted first unless incompatible with Free Only)
 * - Priority-ordered fallback list across enabled providers
 * - "Free Models Only" filter
 * - Router mode bias (FAST / BALANCED / QUALITY)
 */
class SmartRouter(
    private val keyStore: ApiKeyStore,
    private val directAdapter: DirectProviderAdapter = DirectProviderAdapter(),
    private val openAiAdapter: OpenAICompatibleAdapter = OpenAICompatibleAdapter(),
) {

    fun adapterFor(config: ProviderConfigEntity): ChatProvider {
        return if (config.providerType == ProviderType.DIRECT.name) {
            directAdapter
        } else {
            // Custom APIs default to OpenAI-compatible, while respecting selected protocol
            if (config.protocol == "openai_compatible") openAiAdapter else directAdapter
        }
    }

    suspend fun routeAndSend(
        providers: List<ProviderConfigEntity>,
        preferredProviderId: String?,
        preferredModelId: String?,
        mode: RouterMode,
        freeModelsOnly: Boolean,
        messages: List<ChatMessageEntity>,
        isVoiceMode: Boolean,
    ): Result<RouterResult> {
        val enabled = providers
            .filter { it.isEnabled }
            .sortedBy { it.priority }

        if (enabled.isEmpty()) {
            return Result.failure(IllegalStateException("No enabled AI providers. Add one in AI Hub to start chatting."))
        }

        val candidates = buildCandidates(enabled, preferredProviderId, preferredModelId, mode, freeModelsOnly)
        if (candidates.isEmpty()) {
            val reason = if (freeModelsOnly) {
                "No FREE-tagged models found among enabled providers. Disable 'Free Models Only' or add a free provider (e.g. Gemini / Groq)."
            } else {
                "No usable models available. Check your provider configuration."
            }
            return Result.failure(IllegalStateException(reason))
        }

        val systemPrompt = if (isVoiceMode) {
            VesperPrompts.DEFAULT_SYSTEM_PROMPT + "\n" + VesperPrompts.VOICE_MODE_ADDON
        } else {
            VesperPrompts.DEFAULT_SYSTEM_PROMPT
        }

        val errors = mutableListOf<String>()
        candidates.forEachIndexed { idx, candidate ->
            val apiKey = keyStore.getKey(candidate.config.id)
            if (candidate.config.requiresApiKey && apiKey.isNullOrBlank()) {
                errors.add("${candidate.config.name}: missing API key")
                return@forEachIndexed
            }

            val start = System.currentTimeMillis()
            val response = adapterFor(candidate.config).sendMessage(
                config = candidate.config,
                apiKey = apiKey,
                modelId = candidate.modelId,
                messages = messages,
                systemPrompt = systemPrompt,
            )
            if (response.isSuccess) {
                val latency = System.currentTimeMillis() - start
                val usedFallback = idx > 0
                return Result.success(
                    RouterResult(
                        reply = response.getOrThrow(),
                        providerId = candidate.config.id,
                        providerName = candidate.config.name,
                        modelId = candidate.modelId,
                        latencyMs = latency,
                        usedFallback = usedFallback,
                        fallbackNote = if (usedFallback) "Switched to ${candidate.config.name} after primary error" else null,
                    )
                )
            } else {
                val msg = response.exceptionOrNull()?.message ?: "unknown error"
                errors.add("${candidate.config.name} (${candidate.modelId}): $msg")
            }
        }

        return Result.failure(
            IllegalStateException("All providers failed:\n${errors.joinToString("\n• ", prefix = "• ")}")
        )
    }

    private data class Candidate(val config: ProviderConfigEntity, val modelId: String)

    private fun buildCandidates(
        enabled: List<ProviderConfigEntity>,
        preferredProviderId: String?,
        preferredModelId: String?,
        mode: RouterMode,
        freeModelsOnly: Boolean,
    ): List<Candidate> {
        val result = mutableListOf<Candidate>()

        fun modelsFor(config: ProviderConfigEntity): List<ModelInfo> {
            val cached = ProviderRegistry.deserializeModels(
                json = config.cachedModelsJson,
                providerId = config.id,
                providerName = config.name,
                protocolLabel = config.providerType,
            )
            val curated = ProviderRegistry.curatedModelsFor(
                vendorKey = config.vendorKey,
                providerId = config.id,
                providerName = config.name,
                protocolLabel = config.providerType,
            )
            val merged = (cached + curated).distinctBy { it.id }.toMutableList()
            if (config.activeModelId.isNotBlank() && merged.none { it.id == config.activeModelId }) {
                merged.add(
                    0,
                    ModelInfo(
                        id = config.activeModelId,
                        displayName = ProviderRegistry.friendlyDisplayName(config.activeModelId),
                        providerId = config.id,
                        providerName = config.name,
                        protocolLabel = config.providerType,
                        contextWindow = ProviderRegistry.inferContextWindow(config.activeModelId),
                        isFree = ProviderRegistry.inferFree(config.activeModelId),
                        isLive = ProviderRegistry.inferLive(config.activeModelId),
                        isFast = ProviderRegistry.inferFast(config.activeModelId),
                        isQuality = ProviderRegistry.inferQuality(config.activeModelId),
                    )
                )
            }
            return merged
        }

        // 1. Try user's explicitly selected provider/model first if eligible
        if (preferredProviderId != null && !preferredModelId.isNullOrBlank()) {
            val prefConfig = enabled.firstOrNull { it.id == preferredProviderId }
            if (prefConfig != null) {
                val prefModelInfo = modelsFor(prefConfig).firstOrNull { it.id == preferredModelId }
                val isFree = prefModelInfo?.isFree ?: ProviderRegistry.inferFree(preferredModelId)
                if (!freeModelsOnly || isFree) {
                    result.add(Candidate(prefConfig, preferredModelId))
                }
            }
        }

        // 2. Priority-ordered fallback list biased by RouterMode
        enabled.forEach { config ->
            val allModels = modelsFor(config)
                .filter { !freeModelsOnly || it.isFree }
            val chosen = when (mode) {
                RouterMode.FAST -> allModels.firstOrNull { it.id == config.activeModelId && it.isFast }
                    ?: allModels.firstOrNull { it.isFast }
                    ?: allModels.firstOrNull { it.id == config.activeModelId }
                    ?: allModels.firstOrNull()
                RouterMode.QUALITY -> allModels.firstOrNull { it.isQuality }
                    ?: allModels.firstOrNull { it.id == config.activeModelId }
                    ?: allModels.firstOrNull()
                RouterMode.BALANCED -> allModels.firstOrNull { it.id == config.activeModelId }
                    ?: allModels.firstOrNull()
            }
            if (chosen != null) {
                val candidate = Candidate(config, chosen.id)
                if (result.none { it.config.id == candidate.config.id && it.modelId == candidate.modelId }) {
                    result.add(candidate)
                }
            }
        }

        return result
    }
}
