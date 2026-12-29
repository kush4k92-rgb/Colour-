package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.RouterMode
import com.example.data.model.VoiceEngineMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vesperDataStore: DataStore<Preferences> by preferencesDataStore(name = "vesper_prefs")

data class VesperPreferences(
    val routerMode: RouterMode = RouterMode.FAST,
    val freeModelsOnly: Boolean = false,
    val activeProviderId: String? = null,
    val activeModelId: String? = null,
    val voiceAutoSpeak: Boolean = true,
    val handsFreeLoop: Boolean = false,
    val hinglishHintEnabled: Boolean = true,
    val voiceEngineMode: VoiceEngineMode = VoiceEngineMode.AUTO,
    val voicePersona: String = "Aoede",
)

class PreferencesRepository(context: Context) {

    private val dataStore = context.applicationContext.vesperDataStore

    val preferences: Flow<VesperPreferences> = dataStore.data.map { prefs ->
        val modeName = prefs[KEY_ROUTER_MODE] ?: RouterMode.FAST.name
        val mode = runCatching { RouterMode.valueOf(modeName) }.getOrDefault(RouterMode.FAST)
        val voiceModeName = prefs[KEY_VOICE_ENGINE_MODE] ?: VoiceEngineMode.AUTO.name
        val voiceMode = runCatching { VoiceEngineMode.valueOf(voiceModeName) }.getOrDefault(VoiceEngineMode.AUTO)
        VesperPreferences(
            routerMode = mode,
            freeModelsOnly = prefs[KEY_FREE_ONLY] ?: false,
            activeProviderId = prefs[KEY_ACTIVE_PROVIDER_ID],
            activeModelId = prefs[KEY_ACTIVE_MODEL_ID],
            voiceAutoSpeak = prefs[KEY_VOICE_AUTO_SPEAK] ?: true,
            handsFreeLoop = prefs[KEY_HANDS_FREE_LOOP] ?: false,
            hinglishHintEnabled = prefs[KEY_HINGLISH_HINT] ?: true,
            voiceEngineMode = voiceMode,
            voicePersona = prefs[KEY_VOICE_PERSONA] ?: "Aoede",
        )
    }

    suspend fun setRouterMode(mode: RouterMode) {
        dataStore.edit { it[KEY_ROUTER_MODE] = mode.name }
    }

    suspend fun setFreeModelsOnly(enabled: Boolean) {
        dataStore.edit { it[KEY_FREE_ONLY] = enabled }
    }

    suspend fun setActiveSelection(providerId: String?, modelId: String?) {
        dataStore.edit {
            if (providerId != null) it[KEY_ACTIVE_PROVIDER_ID] = providerId
            else it.remove(KEY_ACTIVE_PROVIDER_ID)

            if (modelId != null) it[KEY_ACTIVE_MODEL_ID] = modelId
            else it.remove(KEY_ACTIVE_MODEL_ID)
        }
    }

    suspend fun setVoiceAutoSpeak(enabled: Boolean) {
        dataStore.edit { it[KEY_VOICE_AUTO_SPEAK] = enabled }
    }

    suspend fun setHandsFreeLoop(enabled: Boolean) {
        dataStore.edit { it[KEY_HANDS_FREE_LOOP] = enabled }
    }

    suspend fun setVoiceEngineMode(mode: VoiceEngineMode) {
        dataStore.edit { it[KEY_VOICE_ENGINE_MODE] = mode.name }
    }

    suspend fun setVoicePersona(persona: String) {
        dataStore.edit { it[KEY_VOICE_PERSONA] = persona }
    }

    companion object {
        private val KEY_ROUTER_MODE = stringPreferencesKey("router_mode")
        private val KEY_FREE_ONLY = booleanPreferencesKey("free_models_only")
        private val KEY_ACTIVE_PROVIDER_ID = stringPreferencesKey("active_provider_id")
        private val KEY_ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
        private val KEY_VOICE_AUTO_SPEAK = booleanPreferencesKey("voice_auto_speak")
        private val KEY_HANDS_FREE_LOOP = booleanPreferencesKey("hands_free_loop")
        private val KEY_HINGLISH_HINT = booleanPreferencesKey("hinglish_hint")
        private val KEY_VOICE_ENGINE_MODE = stringPreferencesKey("voice_engine_mode")
        private val KEY_VOICE_PERSONA = stringPreferencesKey("voice_persona")
    }
}
