package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VesperDao {

    // --- Chat Sessions ---
    @Query("SELECT * FROM chat_sessions ORDER BY isBookmarked DESC, updatedAt DESC")
    fun observeSessions(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ChatSessionEntity)

    @Update
    suspend fun updateSession(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET title = :title WHERE id = :sessionId")
    suspend fun renameSession(sessionId: String, title: String)

    @Query("UPDATE chat_sessions SET isBookmarked = :bookmarked WHERE id = :sessionId")
    suspend fun setSessionBookmarked(sessionId: String, bookmarked: Boolean)

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun touchSession(sessionId: String, updatedAt: Long)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM chat_sessions")
    suspend fun deleteAllSessions()

    // --- Messages ---
    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getMessages(sessionId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: String)

    // --- Providers ---
    @Query("SELECT * FROM provider_configs ORDER BY priority ASC, createdAt ASC")
    fun observeProviders(): Flow<List<ProviderConfigEntity>>

    @Query("SELECT * FROM provider_configs ORDER BY priority ASC, createdAt ASC")
    suspend fun getProviders(): List<ProviderConfigEntity>

    @Query("SELECT * FROM provider_configs WHERE id = :id LIMIT 1")
    suspend fun getProviderById(id: String): ProviderConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProvider(provider: ProviderConfigEntity)

    @Update
    suspend fun updateProvider(provider: ProviderConfigEntity)

    @Update
    suspend fun updateProviders(providers: List<ProviderConfigEntity>)

    @Query("DELETE FROM provider_configs WHERE id = :id")
    suspend fun deleteProvider(id: String)

    @Query("UPDATE provider_configs SET isEnabled = :enabled WHERE id = :id")
    suspend fun setProviderEnabled(id: String, enabled: Boolean)

    @Query("UPDATE provider_configs SET isHealthy = :healthy, lastLatencyMs = :latencyMs, lastTestedAt = :testedAt WHERE id = :id")
    suspend fun updateProviderHealth(id: String, healthy: Boolean, latencyMs: Long?, testedAt: Long)

    @Query("UPDATE provider_configs SET activeModelId = :modelId WHERE id = :id")
    suspend fun updateProviderActiveModel(id: String, modelId: String)

    @Query("UPDATE provider_configs SET cachedModelsJson = :json WHERE id = :id")
    suspend fun updateProviderCachedModels(id: String, json: String)

    // --- Pinned Models ---
    @Query("SELECT * FROM pinned_models ORDER BY pinnedAt DESC")
    fun observePinnedModels(): Flow<List<PinnedModelEntity>>

    @Query("SELECT * FROM pinned_models WHERE providerId = :providerId AND modelId = :modelId LIMIT 1")
    suspend fun findPinnedModel(providerId: String, modelId: String): PinnedModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPinnedModel(pinnedModel: PinnedModelEntity)

    @Query("DELETE FROM pinned_models WHERE providerId = :providerId AND modelId = :modelId")
    suspend fun deletePinnedModel(providerId: String, modelId: String)

    @Query("DELETE FROM pinned_models WHERE providerId = :providerId")
    suspend fun deletePinnedModelsForProvider(providerId: String)

    @Transaction
    suspend fun deleteProviderAndPins(providerId: String) {
        deletePinnedModelsForProvider(providerId)
        deleteProvider(providerId)
    }
}
