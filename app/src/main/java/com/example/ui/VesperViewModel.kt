package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VesperApp
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.PinnedModelEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.VesperPreferences
import com.example.data.model.ApiProtocol
import com.example.data.model.AppScreen
import com.example.data.model.AssistantStatus
import com.example.data.model.AttachmentItem
import com.example.data.model.ModelInfo
import com.example.data.model.RouterMode
import com.example.data.model.VoiceEngineMode
import com.example.overlay.SessionBridge
import com.example.voice.VoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class VesperViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VesperApp
    val repository = app.repository
    val voiceManager = VoiceManager(application)

    private val _currentScreen = MutableStateFlow(AppScreen.CHAT)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _assistantStatus = MutableStateFlow(AssistantStatus.READY)
    val assistantStatus: StateFlow<AssistantStatus> = _assistantStatus.asStateFlow()

    private val _attachment = MutableStateFlow<AttachmentItem?>(null)
    val attachment: StateFlow<AttachmentItem?> = _attachment.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    private val _showAddProviderSheet = MutableStateFlow(false)
    val showAddProviderSheet: StateFlow<Boolean> = _showAddProviderSheet.asStateFlow()

    private val _editingProvider = MutableStateFlow<ProviderConfigEntity?>(null)
    val editingProvider: StateFlow<ProviderConfigEntity?> = _editingProvider.asStateFlow()

    private val _showModelSelector = MutableStateFlow(false)
    val showModelSelector: StateFlow<Boolean> = _showModelSelector.asStateFlow()

    private val _showLiveVoiceOverlay = MutableStateFlow(false)
    val showLiveVoiceOverlay: StateFlow<Boolean> = _showLiveVoiceOverlay.asStateFlow()

    private var isInVoiceSession = false

    val isBubbleRunning: StateFlow<Boolean> = SessionBridge.isBubbleRunning
    val activeVoiceBackend: StateFlow<String> = voiceManager.activeVoiceBackend

    val sessions: StateFlow<List<ChatSessionEntity>> = repository.sessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val providers: StateFlow<List<ProviderConfigEntity>> = repository.providers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pinnedModels: StateFlow<List<PinnedModelEntity>> = repository.pinnedModels
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<VesperPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VesperPreferences())

    val messages: StateFlow<List<ChatMessageEntity>> = _activeSessionId
        .flatMapLatest { sid ->
            if (sid == null) flowOf(emptyList()) else repository.observeMessages(sid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeModelLabel: StateFlow<String> = combine(providers, preferences) { provList, prefs ->
        val selectedProvider = provList.firstOrNull { it.id == prefs.activeProviderId }
            ?: provList.firstOrNull { it.isEnabled }
        when {
            provList.isEmpty() -> "No provider • Tap to add"
            selectedProvider == null -> "All providers disabled"
            !prefs.activeModelId.isNullOrBlank() -> prefs.activeModelId
            selectedProvider.activeModelId.isNotBlank() -> selectedProvider.activeModelId
            else -> selectedProvider.name
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "No provider • Tap to add")

    val activeModelIsLive: StateFlow<Boolean> = combine(providers, preferences, activeModelLabel) { _, _, label ->
        val lower = label.lowercase()
        lower.contains("live") || lower.contains("realtime")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val allAvailableModels: StateFlow<List<ModelInfo>> = providers.combine(preferences) { provList, _ ->
        provList.flatMap { repository.modelsForProvider(it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            messages.collect { msgs ->
                SessionBridge.setRecentMessages(msgs)
            }
        }
        viewModelScope.launch {
            _assistantStatus.collect { st ->
                SessionBridge.setStatus(st)
            }
        }
        viewModelScope.launch {
            activeModelLabel.collect { lbl ->
                SessionBridge.setActiveModelLabel(lbl)
            }
        }
        viewModelScope.launch {
            voiceManager.isListening.collect { listening ->
                if (listening) _assistantStatus.value = AssistantStatus.LISTENING
                else if (_assistantStatus.value == AssistantStatus.LISTENING) {
                    _assistantStatus.value = AssistantStatus.READY
                }
            }
        }
        viewModelScope.launch {
            voiceManager.isTranscribing.collect { transcribing ->
                if (transcribing) _assistantStatus.value = AssistantStatus.THINKING
                else if (_assistantStatus.value == AssistantStatus.THINKING && !voiceManager.isSpeaking.value) {
                    _assistantStatus.value = AssistantStatus.READY
                }
            }
        }
        viewModelScope.launch {
            voiceManager.isSpeaking.collect { speaking ->
                if (speaking) _assistantStatus.value = AssistantStatus.SPEAKING
                else if (_assistantStatus.value == AssistantStatus.SPEAKING) {
                    _assistantStatus.value = AssistantStatus.READY
                }
            }
        }
        viewModelScope.launch {
            SessionBridge.activeSessionId.collect { bridgeId ->
                if (bridgeId != null && _activeSessionId.value == null) {
                    _activeSessionId.value = bridgeId
                }
            }
        }
    }

    fun navigateTo(screen: AppScreen) {
        _currentScreen.value = screen
    }

    fun startNewChat() {
        _activeSessionId.value = null
        _attachment.value = null
        SessionBridge.setActiveSessionId(null)
        SessionBridge.setRecentMessages(emptyList())
        _currentScreen.value = AppScreen.CHAT
    }

    fun selectSession(sessionId: String) {
        _activeSessionId.value = sessionId
        SessionBridge.setActiveSessionId(sessionId)
        _currentScreen.value = AppScreen.CHAT
    }

    fun renameSession(sessionId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameSession(sessionId, newTitle)
        }
    }

    fun toggleBookmark(session: ChatSessionEntity) {
        viewModelScope.launch {
            repository.toggleBookmark(session)
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            if (_activeSessionId.value == sessionId) {
                startNewChat()
            }
        }
    }

    fun clearAllSessions() {
        viewModelScope.launch {
            repository.clearAllSessions()
            startNewChat()
            emitToast("All chat history cleared")
        }
    }

    fun openAddProviderSheet(editing: ProviderConfigEntity? = null) {
        _editingProvider.value = editing
        _showAddProviderSheet.value = true
    }

    fun closeAddProviderSheet() {
        _showAddProviderSheet.value = false
        _editingProvider.value = null
    }

    fun openModelSelector() {
        _showModelSelector.value = true
    }

    fun closeModelSelector() {
        _showModelSelector.value = false
    }

    fun setRouterMode(mode: RouterMode) {
        viewModelScope.launch {
            repository.setRouterMode(mode)
            emitToast("Smart Router: ${mode.label}")
        }
    }

    fun setFreeModelsOnly(enabled: Boolean) {
        viewModelScope.launch {
            repository.setFreeModelsOnly(enabled)
        }
    }

    fun setVoiceAutoSpeak(enabled: Boolean) {
        viewModelScope.launch {
            repository.setVoiceAutoSpeak(enabled)
        }
    }

    fun setHandsFreeLoop(enabled: Boolean) {
        viewModelScope.launch {
            repository.setHandsFreeLoop(enabled)
        }
    }

    fun setVoiceEngineMode(mode: VoiceEngineMode) {
        viewModelScope.launch {
            repository.setVoiceEngineMode(mode)
            emitToast("Voice Engine: ${mode.label}")
        }
    }

    fun setVoicePersona(persona: String) {
        viewModelScope.launch {
            repository.setVoicePersona(persona)
            emitToast("Voice persona: $persona")
        }
    }

    fun setProviderEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setProviderEnabled(id, enabled)
        }
    }

    fun deleteProvider(id: String) {
        viewModelScope.launch {
            repository.deleteProvider(id)
            emitToast("Provider removed and key wiped from Keystore")
        }
    }

    fun reorderProviders(ordered: List<ProviderConfigEntity>) {
        viewModelScope.launch {
            repository.reorderProviders(ordered)
        }
    }

    fun togglePinModel(model: ModelInfo) {
        viewModelScope.launch {
            repository.togglePinModel(model)
        }
    }

    fun togglePinForProvider(provider: ProviderConfigEntity) {
        val model = repository.modelsForProvider(provider)
            .firstOrNull { it.id == provider.activeModelId }
            ?: ModelInfo(
                id = provider.activeModelId,
                displayName = provider.activeModelId,
                providerId = provider.id,
                providerName = provider.name,
                protocolLabel = provider.providerType,
            )
        togglePinModel(model)
    }

    fun selectActiveModel(providerId: String, modelId: String) {
        viewModelScope.launch {
            repository.setActiveModel(providerId, modelId)
            _showModelSelector.value = false
            emitToast("Active model: $modelId")
        }
    }

    fun saveProvider(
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
    ) {
        viewModelScope.launch {
            runCatching {
                repository.saveProvider(
                    existingId = existingId,
                    name = name,
                    providerType = providerType,
                    vendorKey = vendorKey,
                    protocol = protocol,
                    baseUrl = baseUrl,
                    activeModelId = activeModelId,
                    apiKey = apiKey,
                    requiresApiKey = requiresApiKey,
                    isHealthy = isHealthy,
                    lastLatencyMs = lastLatencyMs,
                    cachedModels = cachedModels,
                )
            }.onSuccess {
                closeAddProviderSheet()
                emitToast(if (existingId == null) "${it.name} saved (Keystore encrypted)" else "${it.name} updated")
            }.onFailure {
                emitToast(it.message ?: "Failed to save provider")
            }
        }
    }

    fun attachUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val cr = app.contentResolver
            var name = "attachment"
            cr.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    name = cursor.getString(idx) ?: "attachment"
                }
            }
            val mime = cr.getType(uri).orEmpty()
            val snippet = if (mime.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".md") || name.endsWith(".json") || name.endsWith(".kt")) {
                runCatching {
                    cr.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(4000) }
                }.getOrNull()
            } else null

            withContext(Dispatchers.Main) {
                _attachment.value = AttachmentItem(
                    name = name,
                    uriString = uri.toString(),
                    mimeType = mime,
                    textSnippet = snippet,
                )
            }
        }
    }

    fun clearAttachment() {
        _attachment.value = null
    }

    fun sendMessage(text: String, isVoice: Boolean = false) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        if (providers.value.isEmpty()) {
            emitToast("Add a provider first to start chatting")
            openAddProviderSheet()
            return
        }

        val currentAttachment = _attachment.value
        _attachment.value = null

        viewModelScope.launch {
            _assistantStatus.value = AssistantStatus.THINKING
            val sid = _activeSessionId.value ?: repository.createSession().also {
                _activeSessionId.value = it.id
                SessionBridge.setActiveSessionId(it.id)
            }.id

            val result = repository.sendToAssistant(
                sessionId = sid,
                userText = trimmed,
                isVoice = isVoice,
                attachmentName = currentAttachment?.name,
                attachmentSnippet = currentAttachment?.textSnippet,
            )

            if (result.isSuccess) {
                val res = result.getOrThrow()
                if (res.usedFallback && !res.fallbackNote.isNullOrBlank()) {
                    emitToast(res.fallbackNote)
                }
                if (isVoice && preferences.value.voiceAutoSpeak) {
                    val voiceCtx = repository.resolveVoiceContext()
                    _assistantStatus.value = AssistantStatus.SPEAKING
                    voiceManager.speakWithProvider(
                        text = res.reply,
                        voiceContext = voiceCtx,
                        onError = { err -> emitToast(err) },
                        onFinished = {
                            _assistantStatus.value = AssistantStatus.READY
                            if (preferences.value.handsFreeLoop && isInVoiceSession) {
                                startVoiceTurn()
                            }
                        },
                    )
                } else {
                    _assistantStatus.value = AssistantStatus.READY
                }
            } else {
                _assistantStatus.value = AssistantStatus.READY
                emitToast(result.exceptionOrNull()?.message?.lineSequence()?.firstOrNull() ?: "Provider error")
            }
        }
    }

    fun toggleVoiceMode() {
        if (voiceManager.isListening.value) {
            voiceManager.stopListening()
            return
        }
        if (voiceManager.isTranscribing.value) {
            isInVoiceSession = false
            voiceManager.cancelListening()
            _assistantStatus.value = AssistantStatus.READY
            return
        }
        if (voiceManager.isSpeaking.value) {
            isInVoiceSession = false
            voiceManager.stopSpeaking()
            _assistantStatus.value = AssistantStatus.READY
            return
        }
        startVoiceTurn()
    }

    fun startVoiceTurn() {
        if (providers.value.isEmpty()) {
            emitToast("Add a provider in AI Hub for Live Voice")
            openAddProviderSheet()
            return
        }
        isInVoiceSession = true
        viewModelScope.launch {
            val voiceCtx = repository.resolveVoiceContext()
            _assistantStatus.value = AssistantStatus.LISTENING
            voiceManager.startListeningTurn(
                voiceContext = voiceCtx,
                onTranscriptReady = { transcript ->
                    sendMessage(transcript, isVoice = true)
                },
                onLiveTurnComplete = { userText, assistantText, providerName, modelId ->
                    viewModelScope.launch {
                        val sid = _activeSessionId.value ?: repository.createSession().also {
                            _activeSessionId.value = it.id
                            SessionBridge.setActiveSessionId(it.id)
                        }.id
                        if (!userText.isNullOrBlank()) {
                            repository.addMessage(sid, "user", userText, isVoice = true)
                        }
                        if (assistantText.isNotBlank()) {
                            repository.addMessage(
                                sessionId = sid,
                                role = "assistant",
                                content = assistantText,
                                modelUsed = modelId,
                                providerName = providerName,
                                isVoice = true,
                            )
                        }
                        _assistantStatus.value = AssistantStatus.READY
                        if (preferences.value.handsFreeLoop && isInVoiceSession) {
                            startVoiceTurn()
                        }
                    }
                },
                onError = { err ->
                    isInVoiceSession = false
                    _assistantStatus.value = AssistantStatus.READY
                    emitToast(err)
                },
            )
        }
    }

    fun stopAllVoice() {
        isInVoiceSession = false
        voiceManager.cancelListening()
        voiceManager.stopSpeaking()
        _showLiveVoiceOverlay.value = false
        _assistantStatus.value = AssistantStatus.READY
    }

    fun speakMessage(text: String) {
        if (voiceManager.isSpeaking.value) {
            voiceManager.stopSpeaking()
        } else {
            viewModelScope.launch {
                val voiceCtx = repository.resolveVoiceContext()
                _assistantStatus.value = AssistantStatus.SPEAKING
                voiceManager.speakWithProvider(
                    text = text,
                    voiceContext = voiceCtx,
                    onError = { err -> emitToast(err) },
                    onFinished = { _assistantStatus.value = AssistantStatus.READY },
                )
            }
        }
    }

    fun emitToast(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun modelsFor(provider: ProviderConfigEntity): List<ModelInfo> =
        repository.modelsForProvider(provider)

    fun maskedKeyFor(providerId: String): String =
        repository.keyStore.maskedSummary(providerId)

    override fun onCleared() {
        voiceManager.release()
        super.onCleared()
    }
}
