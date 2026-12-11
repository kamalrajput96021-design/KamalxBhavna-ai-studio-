package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.bhavnaPrefs by preferencesDataStore(name = "bhavna_device_prefs")

class LocalPreferencesStore(private val context: Context) {

    private object Keys {
        val OPTIONAL_API_KEY = stringPreferencesKey("optional_user_api_key")
        val TTS_MUTED = booleanPreferencesKey("tts_muted")
    }

    val optionalApiKey: Flow<String> = context.bhavnaPrefs.data.map { prefs ->
        prefs[Keys.OPTIONAL_API_KEY].orEmpty()
    }

    val ttsMuted: Flow<Boolean> = context.bhavnaPrefs.data.map { prefs ->
        prefs[Keys.TTS_MUTED] ?: false
    }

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
}
