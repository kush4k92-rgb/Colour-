package com.example.data

import com.example.data.ai.ProviderRegistry
import com.example.data.ai.SmartRouter
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.PinnedModelEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.VesperDao
import com.example.data.local.VesperPreferences
import com.example.data.model.ApiProtocol
import com.example.data.model.ModelInfo
import com.example.data.model.RouterMode
import com.example.data.model.RouterResult
import com.example.security.ApiKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class VesperRepository(
    private val dao: VesperDao,
    val keyStore: ApiKeyStore,
    val preferencesRepo: PreferencesRepository,
    val smartRouter: SmartRouter,
) {
    val sessions: Flow<List<ChatSessionEntity>> = dao.observeSessions()
    val providers: Flow<List<ProviderConfigEntity>> = dao.observeProviders()
    val pinnedModels: Flow<List<PinnedModelEntity>> = dao.observePinnedModels()
    val preferences: Flow<VesperPreferences> = preferencesRepo.preferences

    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>> =
        dao.observeMessages(sessionId)

    suspend fun getMessages(sessionId: String): List<ChatMessageEntity> =
        dao.getMessages(sessionId)

    suspend fun createSession(title: String = "New Chat"): ChatSessionEntity {
        val session = ChatSessionEntity(title = title)
        dao.insertSession(session)
        return session
    }

    suspend fun addMessage(
        sessionId: String,
        role: String,
        content: String,
        modelUsed: String? = null,
        providerName: String? = null,
        latencyMs: Long? = null,
        isVoice: Boolean = false,
        attachmentName: String? = null,
        isError: Boolean = false,
    ): ChatMessageEntity {
        val msg = ChatMessageEntity(
            sessionId = sessionId,
            role = role,
            content = content,
            modelUsed = modelUsed,
            providerName = providerName,
            latencyMs = latencyMs,
            isVoice = isVoice,
            attachmentName = attachmentName,
            isError = isError,
        )
        dao.insertMessage(msg)
        dao.touchSession(sessionId, System.currentTimeMillis())

        // Auto-generate chat title from first user message
        if (role == "user") {
            val session = dao.getSessionById(sessionId)
            if (session != null && (session.title == "New Chat" || session.title.isBlank())) {
                val generated = generateTitle(content)
                dao.renameSession(sessionId, generated)
            }
        }
        return msg
    }

    suspend fun renameSession(sessionId: String, title: String) {
        if (title.isNotBlank()) dao.renameSession(sessionId, title.trim())
    }

    suspend fun toggleBookmark(session: ChatSessionEntity) {
        dao.setSessionBookmarked(session.id, !session.isBookmarked)
    }

    suspend fun deleteSession(sessionId: String) = dao.deleteSession(sessionId)
    suspend fun clearAllSessions() = dao.deleteAllSessions()

    suspend fun saveProvider(
        existingId: String?,
        name: String,
        providerType: String,
        vendorKey: String,
        protocol: ApiProtocol,
        baseUrl: String,
        activeModelId: String,
        apiKey: String?,
        requiresApiKey: Boolean,
        isHealthy: Boolean? = null,
        lastLatencyMs: Long? = null,
        cachedModels: List<ModelInfo> = emptyList(),
    ): ProviderConfigEntity {
        val existing = existingId?.let { dao.getProviderById(it) }
        val allProviders = dao.getProviders()
        val priority = existing?.priority ?: ((allProviders.maxOfOrNull { it.priority } ?: 0) + 1)

        val entity = if (existing != null) {
            existing.copy(
                name = name.trim(),
                providerType = providerType,
                vendorKey = vendorKey,
                protocol = protocol.id,
                baseUrl = baseUrl.trim().trimEnd('/'),
                activeModelId = activeModelId.trim(),
                requiresApiKey = requiresApiKey,
                isHealthy = isHealthy ?: existing.isHealthy,
                lastLatencyMs = lastLatencyMs ?: existing.lastLatencyMs,
                lastTestedAt = if (isHealthy != null) System.currentTimeMillis() else existing.lastTestedAt,
                cachedModelsJson = if (cachedModels.isNotEmpty()) {
                    ProviderRegistry.serializeModels(cachedModels)
                } else existing.cachedModelsJson,
            )
        } else {
            val modelsJson = if (cachedModels.isNotEmpty()) {
                ProviderRegistry.serializeModels(cachedModels)
            } else {
                val curated = ProviderRegistry.curatedModelsFor(
                    vendorKey = vendorKey,
                    providerId = "",
                    providerName = name.trim(),
                    protocolLabel = if (providerType == "DIRECT") "DIRECT" else protocol.shortLabel,
                )
                ProviderRegistry.serializeModels(curated)
            }
            ProviderConfigEntity(
                name = name.trim(),
                providerType = providerType,
                vendorKey = vendorKey,
                protocol = protocol.id,
                baseUrl = baseUrl.trim().trimEnd('/'),
                activeModelId = activeModelId.trim(),
                priority = priority,
                isEnabled = true,
                isHealthy = isHealthy,
                lastLatencyMs = lastLatencyMs,
                lastTestedAt = if (isHealthy != null) System.currentTimeMillis() else null,
                requiresApiKey = requiresApiKey,
                cachedModelsJson = modelsJson,
            )
        }

        dao.insertProvider(entity)

        // Only overwrite API key if user entered a non-blank value (preserving existing encrypted key on edit)
        if (!apiKey.isNullOrBlank()) {
            keyStore.saveKey(entity.id, apiKey)
        }

        // If this is the first provider or nothing is currently selected, set it active
        val prefs = preferencesRepo.preferences.first()
        if (prefs.activeProviderId == null || prefs.activeModelId.isNullOrBlank()) {
            preferencesRepo.setActiveSelection(entity.id, entity.activeModelId)
        }
        return entity
    }

    suspend fun setProviderEnabled(id: String, enabled: Boolean) = dao.setProviderEnabled(id, enabled)

    suspend fun deleteProvider(id: String) {
        keyStore.deleteKey(id)
        dao.deleteProviderAndPins(id)
        val prefs = preferencesRepo.preferences.first()
        if (prefs.activeProviderId == id) {
            val remaining = dao.getProviders().firstOrNull { it.isEnabled }
            preferencesRepo.setActiveSelection(remaining?.id, remaining?.activeModelId)
        }
    }

    suspend fun reorderProviders(ordered: List<ProviderConfigEntity>) {
        val updated = ordered.mapIndexed { idx, item -> item.copy(priority = idx + 1) }
        dao.updateProviders(updated)
    }

    suspend fun togglePinModel(model: ModelInfo) {
        val existing = dao.findPinnedModel(model.providerId, model.id)
        if (existing != null) {
            dao.deletePinnedModel(model.providerId, model.id)
        } else {
            dao.insertPinnedModel(
                PinnedModelEntity(
                    providerId = model.providerId,
                    modelId = model.id,
                    displayName = model.displayName,
                    providerName = model.providerName,
                    protocolLabel = model.protocolLabel,
                    contextWindow = model.contextWindow,
                    isFree = model.isFree,
                    isLive = model.isLive,
                )
            )
        }
    }

    suspend fun setActiveModel(providerId: String, modelId: String) {
        dao.updateProviderActiveModel(providerId, modelId)
        preferencesRepo.setActiveSelection(providerId, modelId)
    }

    suspend fun testDraftProvider(
        tempId: String?,
        name: String,
        providerType: String,
        vendorKey: String,
        protocol: ApiProtocol,
        baseUrl: String,
        modelId: String,
        apiKeyInput: String?,
    ): Result<Long> {
        val keyToUse = when {
            !apiKeyInput.isNullOrBlank() -> apiKeyInput.trim()
            tempId != null -> keyStore.getKey(tempId)
            else -> null
        }
        val config = ProviderConfigEntity(
            id = tempId ?: "draft",
            name = name.ifBlank { "Provider" },
            providerType = providerType,
            vendorKey = vendorKey,
            protocol = protocol.id,
            baseUrl = baseUrl.trim().trimEnd('/'),
            activeModelId = modelId.trim(),
            priority = 1,
        )
        return smartRouter.adapterFor(config).testConnection(config, keyToUse, modelId.trim())
    }

    suspend fun fetchLiveModels(
        tempId: String?,
        name: String,
        providerType: String,
        vendorKey: String,
        protocol: ApiProtocol,
        baseUrl: String,
        apiKeyInput: String?,
    ): Result<List<ModelInfo>> {
        val keyToUse = when {
            !apiKeyInput.isNullOrBlank() -> apiKeyInput.trim()
            tempId != null -> keyStore.getKey(tempId)
            else -> null
        }
        val config = ProviderConfigEntity(
            id = tempId ?: "draft",
            name = name.ifBlank { "Provider" },
            providerType = providerType,
            vendorKey = vendorKey,
            protocol = protocol.id,
            baseUrl = baseUrl.trim().trimEnd('/'),
            activeModelId = "",
            priority = 1,
        )
        val result = smartRouter.adapterFor(config).listModels(config, keyToUse)
        if (result.isSuccess && tempId != null) {
            dao.updateProviderCachedModels(tempId, ProviderRegistry.serializeModels(result.getOrThrow()))
        }
        return result
    }

    suspend fun sendToAssistant(
        sessionId: String,
        userText: String,
        isVoice: Boolean,
        attachmentName: String? = null,
        attachmentSnippet: String? = null,
    ): Result<RouterResult> {
        val fullContent = if (!attachmentSnippet.isNullOrBlank()) {
            "$userText\n\n---\nFile content ($attachmentName):\n${attachmentSnippet.take(4000)}"
        } else {
            userText
        }
        addMessage(
            sessionId = sessionId,
            role = "user",
            content = fullContent,
            isVoice = isVoice,
            attachmentName = attachmentName,
        )

        val allProviders = dao.getProviders()
        val prefs = preferencesRepo.preferences.first()
        val history = dao.getMessages(sessionId)

        val routerResult = smartRouter.routeAndSend(
            providers = allProviders,
            preferredProviderId = prefs.activeProviderId,
            preferredModelId = prefs.activeModelId,
            mode = prefs.routerMode,
            freeModelsOnly = prefs.freeModelsOnly,
            messages = history,
            isVoiceMode = isVoice,
        )

        return if (routerResult.isSuccess) {
            val res = routerResult.getOrThrow()
            dao.updateProviderHealth(res.providerId, true, res.latencyMs, System.currentTimeMillis())
            addMessage(
                sessionId = sessionId,
                role = "assistant",
                content = res.reply,
                modelUsed = res.modelId,
                providerName = res.providerName,
                latencyMs = res.latencyMs,
                isVoice = isVoice,
            )
            Result.success(res)
        } else {
            val errMsg = routerResult.exceptionOrNull()?.message ?: "Unable to reach any AI provider."
            addMessage(
                sessionId = sessionId,
                role = "assistant",
                content = errMsg,
                isError = true,
            )
            Result.failure(IllegalStateException(errMsg))
        }
    }

    fun modelsForProvider(config: ProviderConfigEntity): List<ModelInfo> {
        val protocolLabel = if (config.providerType == "DIRECT") "DIRECT" else ApiProtocol.fromId(config.protocol).shortLabel
        val cached = ProviderRegistry.deserializeModels(
            json = config.cachedModelsJson,
            providerId = config.id,
            providerName = config.name,
            protocolLabel = protocolLabel,
        )
        val curated = ProviderRegistry.curatedModelsFor(
            vendorKey = config.vendorKey,
            providerId = config.id,
            providerName = config.name,
            protocolLabel = protocolLabel,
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
                    protocolLabel = protocolLabel,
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

    suspend fun setRouterMode(mode: RouterMode) = preferencesRepo.setRouterMode(mode)
    suspend fun setFreeModelsOnly(enabled: Boolean) = preferencesRepo.setFreeModelsOnly(enabled)
    suspend fun setVoiceAutoSpeak(enabled: Boolean) = preferencesRepo.setVoiceAutoSpeak(enabled)
    suspend fun setHandsFreeLoop(enabled: Boolean) = preferencesRepo.setHandsFreeLoop(enabled)
    suspend fun setVoiceEngineMode(mode: com.example.data.model.VoiceEngineMode) = preferencesRepo.setVoiceEngineMode(mode)
    suspend fun setVoicePersona(persona: String) = preferencesRepo.setVoicePersona(persona)

    suspend fun resolveVoiceContext(): com.example.voice.VoiceManager.VoiceProviderContext {
        val prefs = preferencesRepo.preferences.first()
        val enabled = dao.getProviders().filter { it.isEnabled }.sortedBy { it.priority }

        val activeProv = enabled.firstOrNull { it.id == prefs.activeProviderId } ?: enabled.firstOrNull()
        val activeModel = prefs.activeModelId ?: activeProv?.activeModelId

        fun hasKey(p: ProviderConfigEntity?): Boolean {
            if (p == null) return false
            if (!p.requiresApiKey) return true
            return !keyStore.getKey(p.id).isNullOrBlank()
        }

        // Live realtime provider (Gemini Live or OpenAI Realtime)
        val liveProv = enabled.firstOrNull { p ->
            val v = p.vendorKey.lowercase()
            (v == "gemini" || v == "openai" || p.protocol == ApiProtocol.GEMINI_NATIVE.id) &&
                p.id == activeProv?.id &&
                hasKey(p)
        }

        // STT-capable: Groq Whisper > OpenAI Whisper > Gemini Audio > custom OpenAI-compatible with key
        val sttProv = listOfNotNull(
            activeProv?.takeIf {
                (it.vendorKey.equals("groq", true) ||
                    it.vendorKey.equals("openai", true) ||
                    it.vendorKey.equals("gemini", true) ||
                    it.protocol == ApiProtocol.GEMINI_NATIVE.id) && hasKey(it)
            },
            enabled.firstOrNull { it.vendorKey.equals("groq", true) && hasKey(it) },
            enabled.firstOrNull { it.vendorKey.equals("gemini", true) && hasKey(it) },
            enabled.firstOrNull { it.vendorKey.equals("openai", true) && hasKey(it) },
            enabled.firstOrNull { it.protocol == ApiProtocol.GEMINI_NATIVE.id && hasKey(it) },
        ).firstOrNull()

        // TTS-capable: Active OpenAI/Gemini > OpenAI TTS > Gemini TTS
        val ttsProv = listOfNotNull(
            activeProv?.takeIf {
                (it.vendorKey.equals("openai", true) ||
                    it.vendorKey.equals("gemini", true) ||
                    it.protocol == ApiProtocol.GEMINI_NATIVE.id) && hasKey(it)
            },
            enabled.firstOrNull { it.vendorKey.equals("gemini", true) && hasKey(it) },
            enabled.firstOrNull { it.vendorKey.equals("openai", true) && hasKey(it) },
            enabled.firstOrNull { it.protocol == ApiProtocol.GEMINI_NATIVE.id && hasKey(it) },
        ).firstOrNull()

        return com.example.voice.VoiceManager.VoiceProviderContext(
            mode = prefs.voiceEngineMode,
            persona = prefs.voicePersona,
            activeModelId = activeModel,
            sttProvider = sttProv,
            sttApiKey = sttProv?.let { keyStore.getKey(it.id) },
            ttsProvider = ttsProv,
            ttsApiKey = ttsProv?.let { keyStore.getKey(it.id) },
            liveProvider = liveProv,
            liveApiKey = liveProv?.let { keyStore.getKey(it.id) },
        )
    }

    private fun generateTitle(firstMessage: String): String {
        val cleaned = firstMessage
            .lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        return when {
            cleaned.isEmpty() -> "New Chat"
            cleaned.length <= 40 -> cleaned
            else -> cleaned.take(38).substringBeforeLast(' ').ifBlank { cleaned.take(38) } + "…"
        }
    }
}
