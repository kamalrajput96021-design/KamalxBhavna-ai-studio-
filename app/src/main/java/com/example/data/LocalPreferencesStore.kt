package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.BhavnaLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.bhavnaPrefs by preferencesDataStore(name = "bhavna_device_prefs")

class LocalPreferencesStore(private val context: Context) {

    private object Keys {
        val OPTIONAL_API_KEY = stringPreferencesKey("optional_user_api_key")
        val TTS_MUTED = booleanPreferencesKey("tts_muted")
        val LANGUAGE_ID = stringPreferencesKey("language_id")
        val CONTINUOUS_LISTENING = booleanPreferencesKey("continuous_listening_enabled")
        val FLOATING_PANEL = booleanPreferencesKey("floating_panel_enabled")
        val FLOATING_X = intPreferencesKey("floating_panel_x")
        val FLOATING_Y = intPreferencesKey("floating_panel_y")
        val ACTIVE_CHAT_ID = stringPreferencesKey("active_chat_id")
    }

    val optionalApiKey: Flow<String> = context.bhavnaPrefs.data.map { prefs ->
        prefs[Keys.OPTIONAL_API_KEY].orEmpty()
    }

    val ttsMuted: Flow<Boolean> = context.bhavnaPrefs.data.map { prefs ->
        prefs[Keys.TTS_MUTED] ?: false
    }

    val selectedLanguage: Flow<BhavnaLanguage> = context.bhavnaPrefs.data.map { prefs ->
        BhavnaLanguage.fromId(prefs[Keys.LANGUAGE_ID])
    }

    val continuousListeningEnabled: Flow<Boolean> = context.bhavnaPrefs.data.map { prefs ->
        prefs[Keys.CONTINUOUS_LISTENING] ?: false
    }

    val floatingPanelEnabled: Flow<Boolean> = context.bhavnaPrefs.data.map { prefs ->
        prefs[Keys.FLOATING_PANEL] ?: false
    }

    val activeChatId: Flow<String> = context.bhavnaPrefs.data.map { prefs ->
        prefs[Keys.ACTIVE_CHAT_ID].orEmpty()
    }

    suspend fun getTtsMutedNow(): Boolean = ttsMuted.first()

    suspend fun getSelectedLanguageNow(): BhavnaLanguage = selectedLanguage.first()

    suspend fun getContinuousListeningNow(): Boolean = continuousListeningEnabled.first()

    suspend fun getFloatingPanelNow(): Boolean = floatingPanelEnabled.first()

    suspend fun getFloatingPanelPositionNow(): Pair<Int, Int>? {
        val prefs = context.bhavnaPrefs.data.first()
        val x = prefs[Keys.FLOATING_X]
        val y = prefs[Keys.FLOATING_Y]
        return if (x != null && y != null) x to y else null
    }

    suspend fun getActiveChatIdNow(): String = activeChatId.first()

    suspend fun setOptionalApiKey(key: String) {
        context.bhavnaPrefs.edit { prefs ->
            val trimmed = key.trim()
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.OPTIONAL_API_KEY)
            } else {
                prefs[Keys.OPTIONAL_API_KEY] = trimmed
            }
        }
    }

    suspend fun setTtsMuted(muted: Boolean) {
        context.bhavnaPrefs.edit { prefs ->
            prefs[Keys.TTS_MUTED] = muted
        }
    }

    suspend fun setSelectedLanguage(language: BhavnaLanguage) {
        context.bhavnaPrefs.edit { prefs ->
            prefs[Keys.LANGUAGE_ID] = language.id
        }
    }

    suspend fun setContinuousListeningEnabled(enabled: Boolean) {
        context.bhavnaPrefs.edit { prefs ->
            prefs[Keys.CONTINUOUS_LISTENING] = enabled
        }
    }

    suspend fun setFloatingPanelEnabled(enabled: Boolean) {
        context.bhavnaPrefs.edit { prefs ->
            prefs[Keys.FLOATING_PANEL] = enabled
        }
    }

    suspend fun setFloatingPanelPosition(x: Int, y: Int) {
        context.bhavnaPrefs.edit { prefs ->
            prefs[Keys.FLOATING_X] = x
            prefs[Keys.FLOATING_Y] = y
        }
    }

    suspend fun setActiveChatId(chatId: String) {
        context.bhavnaPrefs.edit { prefs ->
            if (chatId.isBlank()) {
                prefs.remove(Keys.ACTIVE_CHAT_ID)
            } else {
                prefs[Keys.ACTIVE_CHAT_ID] = chatId
            }
        }
    }
}
