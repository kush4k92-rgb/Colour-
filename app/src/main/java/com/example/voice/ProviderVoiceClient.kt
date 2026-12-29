package com.example.voice

import android.util.Base64
import com.example.data.ai.OpenAICompatibleAdapter
import com.example.data.ai.VesperPrompts
import com.example.data.ai.friendlyNetworkError
import com.example.data.ai.parseHttpError
import com.example.data.local.ProviderConfigEntity
import com.example.data.model.ApiProtocol
import com.example.data.model.AudioFormat
import com.example.data.model.VoiceAudioResult
import com.example.data.model.VoicePersonas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

/**
 * Provider-API Voice Client:
 * - Realtime bi-directional voice WebSockets for LIVE models:
 *   • Gemini Live API (`BidiGenerateContent` WSS)
 *   • OpenAI Realtime API (`/v1/realtime` WSS)
 * - Turn-based provider STT & TTS REST endpoints:
 *   • OpenAI / Groq / OpenAI-compatible Whisper STT (`/audio/transcriptions`)
 *   • Gemini native audio transcription (`generateContent` inline WAV)
 *   • OpenAI TTS (`/audio/speech` MP3)
 *   • Gemini native TTS (`gemini-2.5-flash-preview-tts` PCM 24kHz)
 */
class ProviderVoiceClient(
    private val httpClient: OkHttpClient = OpenAICompatibleAdapter.defaultHttpClient(),
) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val wavMediaType = "audio/wav".toMediaType()

    suspend fun transcribeAudio(
        provider: ProviderConfigEntity,
        apiKey: String?,
        wavBytes: ByteArray,
    ): Result<String> = withContext(Dispatchers.IO) {
        when {
            ApiProtocol.fromId(provider.protocol) == ApiProtocol.GEMINI_NATIVE ||
                provider.vendorKey.equals("gemini", ignoreCase = true) -> {
                transcribeWithGemini(provider, apiKey, wavBytes)
            }
            else -> transcribeWithWhisper(provider, apiKey, wavBytes)
        }
    }

    suspend fun synthesizeSpeech(
        provider: ProviderConfigEntity,
        apiKey: String?,
        text: String,
        persona: String,
    ): Result<VoiceAudioResult> = withContext(Dispatchers.IO) {
        when {
            ApiProtocol.fromId(provider.protocol) == ApiProtocol.GEMINI_NATIVE ||
                provider.vendorKey.equals("gemini", ignoreCase = true) -> {
                synthesizeWithGeminiTts(provider, apiKey, text, persona)
            }
            else -> synthesizeWithOpenAiTts(provider, apiKey, text, persona)
        }
    }

    private fun transcribeWithWhisper(
        provider: ProviderConfigEntity,
        apiKey: String?,
        wavBytes: ByteArray,
    ): Result<String> = runCatching {
        val base = provider.baseUrl.trim().trimEnd('/')
        val url = "$base/audio/transcriptions"
        val whisperModel = when {
            provider.vendorKey.equals("groq", ignoreCase = true) ||
                base.contains("groq.com", ignoreCase = true) -> "whisper-large-v3-turbo"
            else -> "whisper-1"
        }

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "vesper_voice.wav",
                wavBytes.toRequestBody(wavMediaType),
            )
            .addFormDataPart("model", whisperModel)
            .addFormDataPart(
                "prompt",
                "The speaker may talk in English or Hinglish (romanized Hindi mixed with English). Transcribe clearly in Roman script.",
            )
            .build()

        val reqBuilder = Request.Builder()
            .url(url)
            .post(body)

        if (!apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseHttpError(resp.code, raw, "${provider.name} STT"))
            }
            val text = JSONObject(raw).optString("text").trim()
            if (text.isEmpty()) throw IllegalStateException("No speech recognized in audio.")
            text
        }
    }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, "${provider.name} STT"), it) }

    private fun transcribeWithGemini(
        provider: ProviderConfigEntity,
        apiKey: String?,
        wavBytes: ByteArray,
    ): Result<String> = runCatching {
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) throw IllegalStateException("${provider.name} requires an API key for voice STT.")
        val base = provider.baseUrl.trim().trimEnd('/')
            .ifEmpty { "https://generativelanguage.googleapis.com/v1beta" }
        val url = "$base/models/gemini-2.5-flash:generateContent?key=$key"
        val base64Audio = Base64.encodeToString(wavBytes, Base64.NO_WRAP)

        val parts = JSONArray()
            .put(
                JSONObject().put(
                    "text",
                    "Transcribe this speech verbatim. If the speaker uses Hindi or Hinglish, write it naturally in Roman script (Hinglish). Output ONLY the transcription, no quotes or commentary."
                )
            )
            .put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "audio/wav")
                        .put("data", base64Audio)
                )
            )

        val payload = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", 0.0))

        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseHttpError(resp.code, raw, "${provider.name} STT"))
            }
            val text = JSONObject(raw)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                ?.trim()
                .orEmpty()
            if (text.isEmpty()) throw IllegalStateException("No speech detected.")
            text
        }
    }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, "${provider.name} STT"), it) }

    private fun synthesizeWithOpenAiTts(
        provider: ProviderConfigEntity,
        apiKey: String?,
        text: String,
        persona: String,
    ): Result<VoiceAudioResult> = runCatching {
        val base = provider.baseUrl.trim().trimEnd('/')
        val url = "$base/audio/speech"
        val voice = VoicePersonas.openAiVoiceFor(persona)

        val payload = JSONObject()
            .put("model", "tts-1")
            .put("input", text.take(1600))
            .put("voice", voice)
            .put("response_format", "mp3")

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))

        if (!apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw IllegalStateException(parseHttpError(resp.code, errBody, "${provider.name} TTS"))
            }
            val bytes = resp.body?.bytes() ?: throw IllegalStateException("Empty TTS audio response.")
            if (bytes.isEmpty()) throw IllegalStateException("Empty TTS audio response.")
            VoiceAudioResult(bytes, AudioFormat.MP3)
        }
    }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, "${provider.name} TTS"), it) }

    private fun synthesizeWithGeminiTts(
        provider: ProviderConfigEntity,
        apiKey: String?,
        text: String,
        persona: String,
    ): Result<VoiceAudioResult> = runCatching {
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) throw IllegalStateException("${provider.name} requires an API key for TTS.")
        val base = provider.baseUrl.trim().trimEnd('/')
            .ifEmpty { "https://generativelanguage.googleapis.com/v1beta" }
        val url = "$base/models/gemini-2.5-flash-preview-tts:generateContent?key=$key"

        val payload = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", text.take(1600)))
                    )
                )
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put(
                                "prebuiltVoiceConfig",
                                JSONObject().put("voiceName", persona)
                            )
                        )
                    )
            )

        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseHttpError(resp.code, raw, "${provider.name} TTS"))
            }
            val dataB64 = JSONObject(raw)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optJSONObject("inlineData")
                ?.optString("data")
                .orEmpty()
            if (dataB64.isEmpty()) throw IllegalStateException("${provider.name} TTS returned no audio data.")
            val pcmBytes = Base64.decode(dataB64, Base64.DEFAULT)
            VoiceAudioResult(pcmBytes, AudioFormat.PCM_24K)
        }
    }.recoverCatching { throw IllegalStateException(friendlyNetworkError(it, "${provider.name} TTS"), it) }

    // --- Live Realtime WebSocket Connections ---

    interface LiveSessionCallbacks {
        fun onConnected()
        fun onUserTranscript(text: String)
        fun onAssistantTextDelta(delta: String)
        fun onAssistantAudioPcm24k(pcm: ByteArray)
        fun onTurnComplete(fullAssistantText: String)
        fun onError(message: String)
        fun onClosed()
    }

    fun openGeminiLiveWebSocket(
        apiKey: String,
        modelId: String,
        persona: String,
        callbacks: LiveSessionCallbacks,
    ): LiveVoiceHandle {
        val cleanModel = modelId.removePrefix("models/").ifBlank { "gemini-2.0-flash-live-001" }
        val wsUrl = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1alpha.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"
        val assistantBuffer = StringBuilder()

        val ws = httpClient.newWebSocket(
            Request.Builder().url(wsUrl).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val setup = JSONObject().put(
                        "setup",
                        JSONObject()
                            .put("model", "models/$cleanModel")
                            .put(
                                "generationConfig",
                                JSONObject()
                                    .put("responseModalities", JSONArray().put("AUDIO"))
                                    .put(
                                        "speechConfig",
                                        JSONObject().put(
                                            "voiceConfig",
                                            JSONObject().put(
                                                "prebuiltVoiceConfig",
                                                JSONObject().put("voiceName", persona)
                                            )
                                        )
                                    )
                            )
                            .put(
                                "systemInstruction",
                                JSONObject().put(
                                    "parts",
                                    JSONArray().put(
                                        JSONObject().put(
                                            "text",
                                            VesperPrompts.DEFAULT_SYSTEM_PROMPT + "\n" + VesperPrompts.VOICE_MODE_ADDON
                                        )
                                    )
                                )
                            )
                    )
                    webSocket.send(setup.toString())
                    callbacks.onConnected()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val json = JSONObject(text)
                        val serverContent = json.optJSONObject("serverContent") ?: return
                        serverContent.optJSONObject("inputTranscription")?.optString("text")
                            ?.takeIf { it.isNotBlank() }
                            ?.let { callbacks.onUserTranscript(it) }

                        serverContent.optJSONObject("outputTranscription")?.optString("text")
                            ?.takeIf { it.isNotBlank() }
                            ?.let {
                                assistantBuffer.append(it)
                                callbacks.onAssistantTextDelta(it)
                            }

                        val parts = serverContent.optJSONObject("modelTurn")?.optJSONArray("parts")
                        if (parts != null) {
                            for (i in 0 until parts.length()) {
                                val p = parts.optJSONObject(i) ?: continue
                                p.optString("text").takeIf { it.isNotBlank() }?.let {
                                    assistantBuffer.append(it)
                                    callbacks.onAssistantTextDelta(it)
                                }
                                p.optJSONObject("inlineData")?.let { inline ->
                                    val mime = inline.optString("mimeType")
                                    val data = inline.optString("data")
                                    if (mime.startsWith("audio/pcm") && data.isNotEmpty()) {
                                        callbacks.onAssistantAudioPcm24k(Base64.decode(data, Base64.DEFAULT))
                                    }
                                }
                            }
                        }

                        if (serverContent.optBoolean("turnComplete", false)) {
                            val reply = assistantBuffer.toString().trim()
                            assistantBuffer.clear()
                            callbacks.onTurnComplete(reply)
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    callbacks.onError(friendlyNetworkError(t, "Gemini Live"))
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    callbacks.onClosed()
                }
            },
        )

        return object : LiveVoiceHandle {
            override fun sendPcm16Chunk(pcm: ByteArray) {
                val b64 = Base64.encodeToString(pcm, Base64.NO_WRAP)
                val msg = JSONObject().put(
                    "realtimeInput",
                    JSONObject().put(
                        "mediaChunks",
                        JSONArray().put(
                            JSONObject()
                                .put("mimeType", "audio/pcm;rate=16000")
                                .put("data", b64)
                        )
                    )
                )
                ws.send(msg.toString())
            }

            override fun finishUserTurn() {
                val endMsg = JSONObject().put(
                    "clientContent",
                    JSONObject().put("turnComplete", true)
                )
                ws.send(endMsg.toString())
            }

            override fun close() {
                runCatching { ws.close(1000, "User closed voice session") }
            }
        }
    }

    fun openOpenAiRealtimeWebSocket(
        apiKey: String,
        modelId: String,
        persona: String,
        callbacks: LiveSessionCallbacks,
    ): LiveVoiceHandle {
        val cleanModel = modelId.ifBlank { "gpt-4o-realtime-preview" }
        val wsUrl = "wss://api.openai.com/v1/realtime?model=$cleanModel"
        val request = Request.Builder()
            .url(wsUrl)
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("OpenAI-Beta", "realtime=v1")
            .build()
        val assistantBuffer = StringBuilder()

        val ws = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val voice = VoicePersonas.openAiVoiceFor(persona)
                    val sessionUpdate = JSONObject()
                        .put("type", "session.update")
                        .put(
                            "session",
                            JSONObject()
                                .put("voice", voice)
                                .put(
                                    "instructions",
                                    VesperPrompts.DEFAULT_SYSTEM_PROMPT + "\n" + VesperPrompts.VOICE_MODE_ADDON
                                )
                                .put("input_audio_format", "pcm16")
                                .put("output_audio_format", "pcm16")
                                .put("modalities", JSONArray().put("text").put("audio"))
                                .put("turn_detection", JSONObject().put("type", "server_vad"))
                        )
                    webSocket.send(sessionUpdate.toString())
                    callbacks.onConnected()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val json = JSONObject(text)
                        when (json.optString("type")) {
                            "response.audio.delta" -> {
                                val b64 = json.optString("delta")
                                if (b64.isNotEmpty()) {
                                    callbacks.onAssistantAudioPcm24k(Base64.decode(b64, Base64.DEFAULT))
                                }
                            }
                            "response.audio_transcript.delta" -> {
                                val delta = json.optString("delta")
                                if (delta.isNotEmpty()) {
                                    assistantBuffer.append(delta)
                                    callbacks.onAssistantTextDelta(delta)
                                }
                            }
                            "conversation.item.input_audio_transcription.completed" -> {
                                val transcript = json.optString("transcript")
                                if (transcript.isNotBlank()) callbacks.onUserTranscript(transcript)
                            }
                            "response.done" -> {
                                val reply = assistantBuffer.toString().trim()
                                assistantBuffer.clear()
                                callbacks.onTurnComplete(reply)
                            }
                            "error" -> {
                                val errMsg = json.optJSONObject("error")?.optString("message")
                                    ?: "OpenAI Realtime error"
                                callbacks.onError(errMsg)
                            }
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    callbacks.onError(friendlyNetworkError(t, "OpenAI Realtime"))
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    callbacks.onClosed()
                }
            },
        )

        return object : LiveVoiceHandle {
            override fun sendPcm16Chunk(pcm: ByteArray) {
                val b64 = Base64.encodeToString(pcm, Base64.NO_WRAP)
                val msg = JSONObject()
                    .put("type", "input_audio_buffer.append")
                    .put("audio", b64)
                ws.send(msg.toString())
            }

            override fun finishUserTurn() {
                ws.send(JSONObject().put("type", "input_audio_buffer.commit").toString())
                ws.send(JSONObject().put("type", "response.create").toString())
            }

            override fun close() {
                runCatching { ws.close(1000, "User closed voice session") }
            }
        }
    }

    interface LiveVoiceHandle {
        fun sendPcm16Chunk(pcm: ByteArray)
        fun finishUserTurn()
        fun close()
    }
}
