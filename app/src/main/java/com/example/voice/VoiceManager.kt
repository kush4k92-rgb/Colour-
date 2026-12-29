package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.local.ProviderConfigEntity
import com.example.data.model.ApiProtocol
import com.example.data.model.AudioFormat
import com.example.data.model.VoiceEngineMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/**
 * Unified Voice Orchestrator prioritizing Provider-API Voice:
 * 1. Native Realtime WebSockets (Gemini Live WS / OpenAI Realtime WS) for LIVE models
 * 2. Provider STT/TTS REST APIs (OpenAI/Groq Whisper + OpenAI TTS / Gemini Audio STT + Gemini TTS)
 * 3. Graceful fallback to Android SpeechRecognizer / TextToSpeech only in AUTO or DEVICE_NATIVE modes
 */
class VoiceManager(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val recorder = AudioRecorder()
    private val player = PcmAudioPlayer(context)
    private val apiClient = ProviderVoiceClient()

    private var liveHandle: ProviderVoiceClient.LiveVoiceHandle? = null
    private var deviceRecognizer: SpeechRecognizer? = null
    private var deviceTts: TextToSpeech? = null
    private var deviceTtsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isTranscribing = MutableStateFlow(false)
    val isTranscribing: StateFlow<Boolean> = _isTranscribing.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _activeVoiceBackend = MutableStateFlow("Provider API")
    val activeVoiceBackend: StateFlow<String> = _activeVoiceBackend.asStateFlow()

    private var onDeviceSpeakingDone: (() -> Unit)? = null

    init {
        initDeviceTtsFallback()
    }

    private fun initDeviceTtsFallback() {
        runCatching {
            deviceTts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val indianLocale = Locale("en", "IN")
                    val setRes = deviceTts?.setLanguage(indianLocale)
                    if (setRes == TextToSpeech.LANG_MISSING_DATA || setRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        deviceTts?.setLanguage(Locale.US)
                    }
                    deviceTts?.setSpeechRate(1.03f)
                    deviceTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId?.endsWith("_LAST") == true) {
                                _isSpeaking.value = false
                                _amplitude.value = 0f
                                mainHandler.post { onDeviceSpeakingDone?.invoke() }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            _amplitude.value = 0f
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                            _amplitude.value = 0f
                        }
                    })
                    deviceTtsReady = true
                }
            }
        }
    }

    data class VoiceProviderContext(
        val mode: VoiceEngineMode,
        val persona: String,
        val activeModelId: String?,
        val sttProvider: ProviderConfigEntity?,
        val sttApiKey: String?,
        val ttsProvider: ProviderConfigEntity?,
        val ttsApiKey: String?,
        val liveProvider: ProviderConfigEntity?,
        val liveApiKey: String?,
    )

    fun canUseLiveRealtime(ctx: VoiceProviderContext): Boolean {
        if (ctx.mode == VoiceEngineMode.DEVICE_NATIVE) return false
        val model = ctx.activeModelId?.lowercase().orEmpty()
        val isLiveModel = model.contains("live") || model.contains("realtime")
        val hasLiveProvider = ctx.liveProvider != null && !ctx.liveApiKey.isNullOrBlank()
        return isLiveModel && hasLiveProvider
    }

    /**
     * Starts a voice turn:
     * - If LIVE model + realtime key available -> bi-directional WebSocket streaming voice!
     * - Else if provider STT key available -> AudioRecord WAV -> Provider STT API (Whisper / Gemini Audio)
     * - Else if mode == AUTO / DEVICE_NATIVE -> Android SpeechRecognizer fallback
     */
    fun startListeningTurn(
        voiceContext: VoiceProviderContext,
        onTranscriptReady: (String) -> Unit,
        onLiveTurnComplete: (userText: String?, assistantText: String, providerName: String, modelId: String) -> Unit,
        onError: (String) -> Unit,
    ) {
        stopSpeaking()
        stopLiveSession()

        // 1. Live Realtime WebSocket path (lowest latency)
        if (canUseLiveRealtime(voiceContext)) {
            startRealtimeWebSocketTurn(
                provider = voiceContext.liveProvider!!,
                apiKey = voiceContext.liveApiKey!!,
                modelId = voiceContext.activeModelId.orEmpty(),
                persona = voiceContext.persona,
                fallbackToStt = {
                    if (voiceContext.mode == VoiceEngineMode.PROVIDER_API) {
                        onError("Live WebSocket unavailable for this model.")
                    } else {
                        startSttTurn(voiceContext, onTranscriptReady, onError)
                    }
                },
                onLiveTurnComplete = onLiveTurnComplete,
                onError = onError,
            )
            return
        }

        // 2. Device-native only mode
        if (voiceContext.mode == VoiceEngineMode.DEVICE_NATIVE) {
            _activeVoiceBackend.value = "Device Voice"
            startDeviceListening(onTranscriptReady, onError)
            return
        }

        // 3. Provider-API STT path (Whisper / Gemini Audio)
        startSttTurn(voiceContext, onTranscriptReady, onError)
    }

    private fun startSttTurn(
        voiceContext: VoiceProviderContext,
        onTranscriptReady: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        val sttProvider = voiceContext.sttProvider
        val sttKey = voiceContext.sttApiKey
        if (sttProvider == null) {
            if (voiceContext.mode == VoiceEngineMode.PROVIDER_API) {
                onError("No voice-capable provider (Gemini, OpenAI, or Groq) configured. Add one in AI Hub.")
            } else {
                _activeVoiceBackend.value = "Device Voice (fallback)"
                startDeviceListening(onTranscriptReady, onError)
            }
            return
        }

        val backendLabel = when {
            sttProvider.vendorKey.equals("groq", true) -> "Groq Whisper STT"
            sttProvider.vendorKey.equals("gemini", true) ||
                ApiProtocol.fromId(sttProvider.protocol) == ApiProtocol.GEMINI_NATIVE -> "Gemini Audio STT"
            else -> "${sttProvider.name} Whisper STT"
        }
        _activeVoiceBackend.value = backendLabel
        _isListening.value = true
        _partialTranscript.value = "Listening via $backendLabel…"

        recorder.startRecording(
            enableVadAutoStop = true,
            onPcmChunk = null,
            onAmplitude = { _amplitude.value = it },
            onCompleteWav = { wavBytes ->
                _isListening.value = false
                _isTranscribing.value = true
                _partialTranscript.value = "Transcribing via $backendLabel…"
                scope.launch {
                    val res = apiClient.transcribeAudio(sttProvider, sttKey, wavBytes)
                    _isTranscribing.value = false
                    _partialTranscript.value = ""
                    mainHandler.post {
                        if (res.isSuccess) {
                            onTranscriptReady(res.getOrThrow())
                        } else {
                            val err = res.exceptionOrNull()?.message ?: "Provider STT failed."
                            if (voiceContext.mode == VoiceEngineMode.AUTO) {
                                onError("$err (Switch to Device Native in AI Hub for offline STT.)")
                            } else {
                                onError(err)
                            }
                        }
                    }
                }
            },
            onError = { err ->
                _isListening.value = false
                _amplitude.value = 0f
                _partialTranscript.value = ""
                mainHandler.post { onError(err) }
            },
        )
    }

    private fun startRealtimeWebSocketTurn(
        provider: ProviderConfigEntity,
        apiKey: String,
        modelId: String,
        persona: String,
        fallbackToStt: () -> Unit,
        onLiveTurnComplete: (userText: String?, assistantText: String, providerName: String, modelId: String) -> Unit,
        onError: (String) -> Unit,
    ) {
        val isGemini = provider.vendorKey.equals("gemini", true) ||
            ApiProtocol.fromId(provider.protocol) == ApiProtocol.GEMINI_NATIVE

        _activeVoiceBackend.value = if (isGemini) "Gemini Live WS" else "OpenAI Realtime WS"
        _isListening.value = true
        _partialTranscript.value = "Connecting ${_activeVoiceBackend.value}…"

        val userTranscriptBuf = StringBuilder()
        val assistantTranscriptBuf = StringBuilder()
        var receivedAnyAudio = false

        val callbacks = object : ProviderVoiceClient.LiveSessionCallbacks {
            override fun onConnected() {
                _partialTranscript.value = "Live voice connected — speak now…"
                recorder.startRecording(
                    enableVadAutoStop = true,
                    onPcmChunk = { chunk ->
                        liveHandle?.sendPcm16Chunk(chunk)
                    },
                    onAmplitude = { _amplitude.value = it },
                    onCompleteWav = {
                        _isListening.value = false
                        _partialTranscript.value = "Awaiting live response…"
                        liveHandle?.finishUserTurn()
                    },
                    onError = { err ->
                        stopLiveSession()
                        _isListening.value = false
                        _partialTranscript.value = ""
                        mainHandler.post { onError(err) }
                    },
                )
            }

            override fun onUserTranscript(text: String) {
                userTranscriptBuf.append(text).append(" ")
                _partialTranscript.value = userTranscriptBuf.toString().trim()
            }

            override fun onAssistantTextDelta(delta: String) {
                assistantTranscriptBuf.append(delta)
                _partialTranscript.value = assistantTranscriptBuf.toString().trim()
            }

            override fun onAssistantAudioPcm24k(pcm: ByteArray) {
                receivedAnyAudio = true
                _isListening.value = false
                _isSpeaking.value = true
                player.writePcmChunk(pcm, sampleRate = 24_000) { _amplitude.value = it }
            }

            override fun onTurnComplete(fullAssistantText: String) {
                val finalAssistant = fullAssistantText.ifBlank { assistantTranscriptBuf.toString().trim() }
                    .ifBlank { if (receivedAnyAudio) "[Live audio response played]" else "" }
                val finalUser = userTranscriptBuf.toString().trim().ifBlank { null }
                userTranscriptBuf.clear()
                assistantTranscriptBuf.clear()
                _isSpeaking.value = false
                _isListening.value = false
                _amplitude.value = 0f
                _partialTranscript.value = ""
                stopLiveSession()
                mainHandler.post {
                    onLiveTurnComplete(finalUser, finalAssistant, provider.name, modelId)
                }
            }

            override fun onError(message: String) {
                stopLiveSession()
                _isListening.value = false
                _isSpeaking.value = false
                _amplitude.value = 0f
                _partialTranscript.value = ""
                mainHandler.post {
                    if (!receivedAnyAudio) {
                        fallbackToStt()
                    } else {
                        onError(message)
                    }
                }
            }

            override fun onClosed() {
                _isListening.value = false
                _isSpeaking.value = false
                _amplitude.value = 0f
            }
        }

        liveHandle = if (isGemini) {
            apiClient.openGeminiLiveWebSocket(apiKey, modelId, persona, callbacks)
        } else {
            apiClient.openOpenAiRealtimeWebSocket(apiKey, modelId, persona, callbacks)
        }
    }

    /**
     * Synthesizes and plays speech using Provider TTS API first (OpenAI TTS / Gemini TTS),
     * falling back to Android TextToSpeech only in AUTO or DEVICE_NATIVE modes.
     */
    fun speakWithProvider(
        text: String,
        voiceContext: VoiceProviderContext,
        onError: (String) -> Unit,
        onFinished: (() -> Unit)? = null,
    ) {
        val cleaned = sanitizeForSpeech(text)
        if (cleaned.isBlank()) {
            onFinished?.invoke()
            return
        }

        if (voiceContext.mode == VoiceEngineMode.DEVICE_NATIVE) {
            _activeVoiceBackend.value = "Device TTS"
            speakDeviceFallback(cleaned, onFinished)
            return
        }

        val ttsProvider = voiceContext.ttsProvider
        val ttsKey = voiceContext.ttsApiKey
        if (ttsProvider == null) {
            if (voiceContext.mode == VoiceEngineMode.PROVIDER_API) {
                onError("No TTS-capable provider configured (add OpenAI or Gemini in AI Hub).")
                onFinished?.invoke()
            } else {
                _activeVoiceBackend.value = "Device TTS (fallback)"
                speakDeviceFallback(cleaned, onFinished)
            }
            return
        }

        val label = if (ttsProvider.vendorKey.equals("gemini", true) ||
            ApiProtocol.fromId(ttsProvider.protocol) == ApiProtocol.GEMINI_NATIVE
        ) {
            "Gemini TTS (${voiceContext.persona})"
        } else {
            "${ttsProvider.name} TTS"
        }
        _activeVoiceBackend.value = label
        _isSpeaking.value = true

        scope.launch {
            val res = apiClient.synthesizeSpeech(ttsProvider, ttsKey, cleaned, voiceContext.persona)
            if (res.isSuccess) {
                val audio = res.getOrThrow()
                if (audio.format == AudioFormat.PCM_24K) {
                    player.playPcmBuffer(
                        pcm = audio.bytes,
                        sampleRate = audio.format.sampleRate,
                        onAmplitude = { _amplitude.value = it },
                        onComplete = {
                            _isSpeaking.value = false
                            _amplitude.value = 0f
                            onFinished?.invoke()
                        },
                    )
                } else {
                    player.playEncodedAudio(
                        audioBytes = audio.bytes,
                        extension = audio.format.extension,
                        onAmplitude = { _amplitude.value = it },
                        onComplete = {
                            _isSpeaking.value = false
                            _amplitude.value = 0f
                            onFinished?.invoke()
                        },
                        onError = { playErr ->
                            _isSpeaking.value = false
                            _amplitude.value = 0f
                            onError(playErr)
                            onFinished?.invoke()
                        },
                    )
                }
            } else {
                val err = res.exceptionOrNull()?.message ?: "Provider TTS failed."
                mainHandler.post {
                    if (voiceContext.mode == VoiceEngineMode.AUTO) {
                        _activeVoiceBackend.value = "Device TTS (fallback)"
                        speakDeviceFallback(cleaned, onFinished)
                    } else {
                        _isSpeaking.value = false
                        _amplitude.value = 0f
                        onError(err)
                        onFinished?.invoke()
                    }
                }
            }
        }
    }

    private fun startDeviceListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _isListening.value = false
                onError("Device speech recognition not available.")
                return@post
            }
            try {
                deviceRecognizer?.destroy()
                deviceRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            _isListening.value = true
                            _partialTranscript.value = ""
                        }

                        override fun onBeginningOfSpeech() {
                            _isListening.value = true
                        }

                        override fun onRmsChanged(rmsdB: Float) {
                            _amplitude.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        }

                        override fun onBufferReceived(buffer: ByteArray?) = Unit
                        override fun onEndOfSpeech() { _amplitude.value = 0f }

                        override fun onError(error: Int) {
                            _isListening.value = false
                            _amplitude.value = 0f
                            onError("Device voice error ($error).")
                        }

                        override fun onResults(results: Bundle?) {
                            _isListening.value = false
                            _amplitude.value = 0f
                            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()?.trim().orEmpty()
                            _partialTranscript.value = ""
                            if (text.isNotEmpty()) onResult(text)
                            else onError("Didn't catch that — tap mic to try again.")
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            _partialTranscript.value = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull().orEmpty()
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    })
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                deviceRecognizer?.startListening(intent)
            } catch (e: Exception) {
                _isListening.value = false
                onError(e.message ?: "Unable to start device microphone.")
            }
        }
    }

    private fun speakDeviceFallback(cleaned: String, onFinished: (() -> Unit)?) {
        onDeviceSpeakingDone = onFinished
        if (!deviceTtsReady || deviceTts == null) {
            _isSpeaking.value = false
            onFinished?.invoke()
            return
        }
        val chunks = cleaned
            .split(Regex("(?<=[.!?।\\n])\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(cleaned) }

        _isSpeaking.value = true
        val baseId = UUID.randomUUID().toString()
        chunks.forEachIndexed { idx, chunk ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val suffix = if (idx == chunks.lastIndex) "_LAST" else "_$idx"
            deviceTts?.speak(chunk, mode, null, "$baseId$suffix")
        }
    }

    fun stopListening() {
        recorder.stopAndFinish()
        mainHandler.post {
            runCatching { deviceRecognizer?.stopListening() }
        }
    }

    fun cancelListening() {
        recorder.stop()
        stopLiveSession()
        mainHandler.post {
            runCatching { deviceRecognizer?.cancel() }
        }
        _isListening.value = false
        _isTranscribing.value = false
        _partialTranscript.value = ""
        _amplitude.value = 0f
    }

    fun stopSpeaking() {
        player.stop()
        runCatching { deviceTts?.stop() }
        _isSpeaking.value = false
        _amplitude.value = 0f
    }

    private fun stopLiveSession() {
        liveHandle?.close()
        liveHandle = null
    }

    fun release() {
        cancelListening()
        stopSpeaking()
        player.release()
        scope.cancel()
        mainHandler.post {
            runCatching { deviceRecognizer?.destroy() }
            deviceRecognizer = null
        }
        runCatching {
            deviceTts?.stop()
            deviceTts?.shutdown()
        }
        deviceTts = null
        deviceTtsReady = false
    }

    private fun sanitizeForSpeech(input: String): String {
        return input
            .replace(Regex("```[\\s\\S]*?```"), " code block omitted. ")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace(Regex("\\*\\*([^*]*)\\*\\*"), "$1")
            .replace(Regex("[*_#>]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1500)
    }
}
