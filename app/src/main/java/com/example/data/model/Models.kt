package com.example.data.model

enum class RouterMode(val label: String, val badge: String, val description: String) {
    FAST("Fast", "FAST", "Lowest latency models first"),
    BALANCED("Balanced", "BALANCED", "Optimal speed & reasoning mix"),
    QUALITY("Quality", "QUALITY", "Top frontier reasoning models first"),
}

enum class AssistantStatus(val label: String) {
    READY("READY"),
    LISTENING("LISTENING"),
    THINKING("THINKING"),
    SPEAKING("SPEAKING"),
}

enum class ProviderType(val label: String) {
    DIRECT("DIRECT"),
    CUSTOM("CUSTOM"),
}

enum class ApiProtocol(val id: String, val displayName: String, val shortLabel: String) {
    OPENAI_COMPATIBLE("openai_compatible", "OpenAI Compatible", "OPENAI COMPAT"),
    GEMINI_NATIVE("gemini_native", "Google Gemini Native", "DIRECT"),
    ANTHROPIC_NATIVE("anthropic_native", "Anthropic Messages", "DIRECT"),
    ;

    companion object {
        fun fromId(id: String): ApiProtocol =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: OPENAI_COMPATIBLE
    }
}

data class ModelInfo(
    val id: String,
    val displayName: String,
    val providerId: String,
    val providerName: String,
    val protocolLabel: String,
    val contextWindow: String = "128K",
    val isFree: Boolean = false,
    val isLive: Boolean = false,
    val isFast: Boolean = false,
    val isQuality: Boolean = false,
)

data class AttachmentItem(
    val name: String,
    val uriString: String,
    val mimeType: String,
    val textSnippet: String? = null,
)

data class RouterResult(
    val reply: String,
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val latencyMs: Long,
    val usedFallback: Boolean,
    val fallbackNote: String? = null,
)

enum class AppScreen {
    CHAT,
    AI_HUB,
}

enum class VoiceEngineMode(val label: String, val shortLabel: String, val description: String) {
    AUTO("Provider API (Auto)", "API AUTO", "Prefer live WebSocket & provider STT/TTS; fallback to device"),
    PROVIDER_API("Provider API Only", "API ONLY", "Strictly use Gemini/OpenAI/Groq audio APIs"),
    DEVICE_NATIVE("Device Native", "DEVICE", "Offline Android SpeechRecognizer & TTS"),
}

data class VoiceAudioResult(
    val bytes: ByteArray,
    val format: AudioFormat,
)

enum class AudioFormat(val extension: String, val sampleRate: Int = 24_000) {
    MP3("mp3"),
    PCM_24K("pcm", 24_000),
    WAV("wav"),
}

object VoicePersonas {
    val options: List<String> = listOf("Aoede", "Puck", "Charon", "Kore", "Fenrir")

    fun openAiVoiceFor(persona: String): String = when (persona.lowercase()) {
        "aoede" -> "nova"
        "puck" -> "echo"
        "charon" -> "onyx"
        "kore" -> "shimmer"
        "fenrir" -> "fable"
        else -> "alloy"
    }
}
