package com.example.data.ai

import com.example.data.local.ChatMessageEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.model.ModelInfo
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

interface ChatProvider {
    suspend fun sendMessage(
        config: ProviderConfigEntity,
        apiKey: String?,
        modelId: String,
        messages: List<ChatMessageEntity>,
        systemPrompt: String,
    ): Result<String>

    suspend fun listModels(
        config: ProviderConfigEntity,
        apiKey: String?,
    ): Result<List<ModelInfo>>

    suspend fun testConnection(
        config: ProviderConfigEntity,
        apiKey: String?,
        modelId: String,
    ): Result<Long>
}

object VesperPrompts {
    const val DEFAULT_SYSTEM_PROMPT = """
You are Vesper, a crisp, JARVIS-inspired personal AI assistant.
Language & style rules:
- Detect whether the user speaks/writes in English, Hindi, or Hinglish (romanized Hindi mixed with English).
- If the user uses Hinglish (e.g. "Aaj ka weather kaisa hai?", "yaar yeh code fix kar do"), respond naturally in friendly, smart Hinglish using Roman script.
- If the user uses English, respond in crisp, natural English.
- Keep answers clear, structured, helpful, and direct — avoid unnecessary fluff.
"""

    const val VOICE_MODE_ADDON = """
The user is talking to you via real-time voice. Keep your answer concise (1-3 natural spoken sentences unless asked for detail), avoid markdown asterisks, code fences, or bullet symbols so it sounds great read aloud.
"""
}

internal fun friendlyNetworkError(t: Throwable, providerName: String): String {
    return when (t) {
        is UnknownHostException -> "Cannot reach $providerName. Check internet or Base URL."
        is SocketTimeoutException -> "$providerName timed out. Please try again."
        is IOException -> t.message ?: "Network error contacting $providerName."
        else -> t.message ?: "Unexpected error from $providerName."
    }
}

internal fun parseHttpError(code: Int, body: String, providerName: String): String {
    val detail = runCatching {
        val json = org.json.JSONObject(body)
        when {
            json.has("error") -> {
                val err = json.opt("error")
                if (err is org.json.JSONObject) err.optString("message", body.take(180))
                else err?.toString() ?: body.take(180)
            }
            json.has("message") -> json.optString("message")
            else -> body.take(180)
        }
    }.getOrDefault(body.take(180))

    return when (code) {
        401, 403 -> "$providerName auth failed ($code): invalid or unauthorized API key."
        404 -> "$providerName model/endpoint not found (404). Check model ID or Base URL."
        429 -> "$providerName rate limited (429). Try again or let Smart Router fall back."
        in 500..599 -> "$providerName server error ($code). Falling back if available."
        else -> "$providerName error ($code): $detail"
    }
}
