package com.offlinevoice.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.offlinevoice.core.VoiceSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.voiceSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "borno_voice_settings"
)

class VoiceSettingsRepository(private val context: Context) {

    private object Keys {
        val AUTO_PUNCTUATION = booleanPreferencesKey("auto_punctuation")
        val AUTO_COPY_CLIPBOARD = booleanPreferencesKey("auto_copy_to_clipboard")
    }

    val settingsFlow: Flow<VoiceSettings> = context.voiceSettingsDataStore.data.map { prefs ->
        VoiceSettings(
            autoPunctuation = prefs[Keys.AUTO_PUNCTUATION] ?: true,
            autoCopyToClipboard = prefs[Keys.AUTO_COPY_CLIPBOARD] ?: false
        )
    }

    suspend fun currentSettings(): VoiceSettings = settingsFlow.first()

    suspend fun setAutoPunctuation(enabled: Boolean) {
        context.voiceSettingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_PUNCTUATION] = enabled
        }
    }

    suspend fun setAutoCopyToClipboard(enabled: Boolean) {
        context.voiceSettingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_COPY_CLIPBOARD] = enabled
        }
    }
}
