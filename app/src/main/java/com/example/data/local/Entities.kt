package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String = "New Chat",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isBookmarked: Boolean = false,
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("sessionId")],
)
data class ChatMessageEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val role: String, // "user", "assistant", "system"
    val content: String,
    val modelUsed: String? = null,
    val providerName: String? = null,
    val latencyMs: Long? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isVoice: Boolean = false,
    val attachmentName: String? = null,
    val isError: Boolean = false,
)

@Entity(tableName = "provider_configs")
data class ProviderConfigEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val providerType: String, // "DIRECT" or "CUSTOM"
    val vendorKey: String, // "gemini", "openai", "anthropic", "groq", "mistral", "openrouter", "custom"
    val protocol: String, // "gemini_native", "anthropic_native", "openai_compatible"
    val baseUrl: String,
    val activeModelId: String,
    val priority: Int,
    val isEnabled: Boolean = true,
    val isHealthy: Boolean? = null, // null = untested, true = reachable, false = error
    val lastLatencyMs: Long? = null,
    val lastTestedAt: Long? = null,
    val requiresApiKey: Boolean = true,
    val cachedModelsJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "pinned_models",
    indices = [Index(value = ["providerId", "modelId"], unique = true)],
)
data class PinnedModelEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val providerId: String,
    val modelId: String,
    val displayName: String,
    val providerName: String,
    val protocolLabel: String,
    val contextWindow: String = "128K",
    val isFree: Boolean = false,
    val isLive: Boolean = false,
    val pinnedAt: Long = System.currentTimeMillis(),
)
