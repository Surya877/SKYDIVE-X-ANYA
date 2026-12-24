package com.example.data_layer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.voice_engine.AnyaLanguage
import com.example.voice_engine.NeuralVoicePersona
import com.example.voice_engine.VoiceEngineMode
import com.example.voice_engine.VoiceProfile
import com.example.voice_engine.VoiceStylePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.voiceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "skydive_anya_voice_prefs"
)

class VoicePreferencesStore(private val context: Context) {

    private object Keys {
        val ENGINE_MODE = stringPreferencesKey("engine_mode")
        val NEURAL_PERSONA = stringPreferencesKey("neural_persona")
        val VOICE_ID = stringPreferencesKey("voice_id")
        val VOICE_DISPLAY_NAME = stringPreferencesKey("voice_display_name")
        val LOCALE_TAG = stringPreferencesKey("locale_tag")
        val PRESET_NAME = stringPreferencesKey("preset_name")
        val PITCH = floatPreferencesKey("pitch")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val VOLUME = floatPreferencesKey("volume")
        val NATURAL_PAUSING = booleanPreferencesKey("natural_pausing")
        val SOFTEN_PUNCTUATION = booleanPreferencesKey("soften_punctuation")
        val PAUSE_SCALE = floatPreferencesKey("pause_scale")
        val PREFER_CACHED_NEURAL_OFFLINE = booleanPreferencesKey("prefer_cached_neural_offline")
        val SHERPA_MODEL_ID = stringPreferencesKey("sherpa_model_id")
        val SHERPA_SPEAKER_ID = androidx.datastore.preferences.core.intPreferencesKey("sherpa_speaker_id")
        val ACTIVE_LANGUAGE = stringPreferencesKey("active_language")
        val SAVED_AT_MILLIS = longPreferencesKey("saved_at_millis")
        val OWNER_NAME = stringPreferencesKey("owner_name")
    }

    val ownerNameFlow: Flow<String> = context.voiceDataStore.data.map { prefs ->
        prefs[Keys.OWNER_NAME].orEmpty().trim()
    }

    val voiceProfileFlow: Flow<VoiceProfile> = context.voiceDataStore.data.map { prefs ->
        val engineMode = VoiceEngineMode.entries.firstOrNull { it.name == prefs[Keys.ENGINE_MODE] }
            ?: VoiceEngineMode.NEURAL_GEMINI
        val neuralPersona = NeuralVoicePersona.entries.firstOrNull { it.name == prefs[Keys.NEURAL_PERSONA] }
            ?: NeuralVoicePersona.LEDA
        val presetName = prefs[Keys.PRESET_NAME]
        val preset = VoiceStylePreset.entries.firstOrNull { it.name == presetName }
            ?: VoiceStylePreset.SWEET_KID
        VoiceProfile(
            engineMode = engineMode,
            neuralPersona = neuralPersona,
            voiceId = prefs[Keys.VOICE_ID].orEmpty(),
            voiceDisplayName = prefs[Keys.VOICE_DISPLAY_NAME] ?: neuralPersona.displayName,
            localeTag = prefs[Keys.LOCALE_TAG] ?: "en-US",
            preset = preset,
            pitch = prefs[Keys.PITCH] ?: preset.pitch,
            speechRate = prefs[Keys.SPEECH_RATE] ?: preset.speechRate,
            volume = prefs[Keys.VOLUME] ?: preset.volume,
            naturalPausingEnabled = prefs[Keys.NATURAL_PAUSING] ?: true,
            softenPunctuationEnabled = prefs[Keys.SOFTEN_PUNCTUATION] ?: true,
            pauseScale = prefs[Keys.PAUSE_SCALE] ?: preset.pauseScale,
            preferCachedNeuralOffline = prefs[Keys.PREFER_CACHED_NEURAL_OFFLINE] ?: true,
            sherpaModelId = prefs[Keys.SHERPA_MODEL_ID] ?: com.example.voice_engine.LocalNeuralModelCatalog.KOKORO_MULTI_LANG_INT8.id,
            sherpaSpeakerId = prefs[Keys.SHERPA_SPEAKER_ID] ?: 3,
            activeLanguage = AnyaLanguage.fromTagOrDefault(prefs[Keys.ACTIVE_LANGUAGE]),
            savedAtMillis = prefs[Keys.SAVED_AT_MILLIS] ?: 0L,
        )
    }

    suspend fun saveProfile(profile: VoiceProfile) {
        context.voiceDataStore.edit { prefs ->
            prefs[Keys.ENGINE_MODE] = profile.engineMode.name
            prefs[Keys.NEURAL_PERSONA] = profile.neuralPersona.name
            prefs[Keys.VOICE_ID] = profile.voiceId
            prefs[Keys.VOICE_DISPLAY_NAME] = profile.voiceDisplayName
            prefs[Keys.LOCALE_TAG] = profile.localeTag
            prefs[Keys.PRESET_NAME] = profile.preset.name
            prefs[Keys.PITCH] = profile.pitch
            prefs[Keys.SPEECH_RATE] = profile.speechRate
            prefs[Keys.VOLUME] = profile.volume
            prefs[Keys.NATURAL_PAUSING] = profile.naturalPausingEnabled
            prefs[Keys.SOFTEN_PUNCTUATION] = profile.softenPunctuationEnabled
            prefs[Keys.PAUSE_SCALE] = profile.pauseScale
            prefs[Keys.PREFER_CACHED_NEURAL_OFFLINE] = profile.preferCachedNeuralOffline
            prefs[Keys.SHERPA_MODEL_ID] = profile.sherpaModelId
            prefs[Keys.SHERPA_SPEAKER_ID] = profile.sherpaSpeakerId
            prefs[Keys.ACTIVE_LANGUAGE] = profile.activeLanguage.bcp47Tag
            prefs[Keys.SAVED_AT_MILLIS] = System.currentTimeMillis()
        }
    }

    suspend fun saveOwnerName(name: String) {
        val cleaned = name.trim().take(32)
        context.voiceDataStore.edit { prefs ->
            prefs[Keys.OWNER_NAME] = cleaned
        }
    }
}
