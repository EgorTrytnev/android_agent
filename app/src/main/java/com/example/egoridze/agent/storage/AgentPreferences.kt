package com.example.egoridze.agent.storage

import android.content.Context
import com.example.egoridze.agent.model.AgentSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.Locale

class AgentPreferences(context: Context) {
    private val sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(readSettings())
    val settingsFlow: StateFlow<AgentSettings> = _settings.asStateFlow()

    fun currentSettings(): AgentSettings = _settings.value

    fun setPreferredMusicPackage(packageName: String?) {
        updateSettings { it.copy(preferredMusicPackage = packageName) }
    }

    fun upsertAppAlias(alias: String, packageName: String) {
        val normalizedAlias = normalizeAlias(alias)
        if (normalizedAlias.isBlank()) return
        updateSettings { settings ->
            settings.copy(appAliases = settings.appAliases + (normalizedAlias to packageName))
        }
    }

    fun removeAlias(alias: String) {
        val normalizedAlias = normalizeAlias(alias)
        updateSettings { settings ->
            settings.copy(appAliases = settings.appAliases - normalizedAlias)
        }
    }

    fun setWhisperModelFileName(fileName: String?) {
        updateSettings { it.copy(whisperModelFileName = fileName) }
    }

    fun setWakeWordModelFileName(fileName: String?) {
        updateSettings { it.copy(wakeWordModelFileName = fileName) }
    }

    fun setLlmFallbackEnabled(enabled: Boolean) {
        updateSettings { it.copy(llmFallbackEnabled = enabled) }
    }

    private fun updateSettings(transform: (AgentSettings) -> AgentSettings) {
        val updated = transform(_settings.value)
        persist(updated)
        _settings.value = updated
    }

    private fun readSettings(): AgentSettings {
        val aliasesJson = sharedPreferences.getString(KEY_APP_ALIASES, "{}").orEmpty()
        val aliases = buildMap {
            val jsonObject = JSONObject(aliasesJson)
            for (key in jsonObject.keys()) {
                put(key, jsonObject.optString(key))
            }
        }
        return AgentSettings(
            preferredMusicPackage = sharedPreferences.getString(KEY_PREFERRED_MUSIC_PACKAGE, null),
            appAliases = aliases,
            wakeWordModelFileName = sharedPreferences.getString(KEY_WAKE_WORD_MODEL_FILE_NAME, null),
            whisperModelFileName = sharedPreferences.getString(KEY_WHISPER_MODEL_FILE_NAME, null),
            llmFallbackEnabled = sharedPreferences.getBoolean(KEY_LLM_FALLBACK_ENABLED, false),
        )
    }

    private fun persist(settings: AgentSettings) {
        val aliasesJson = JSONObject(settings.appAliases).toString()
        sharedPreferences.edit()
            .putString(KEY_PREFERRED_MUSIC_PACKAGE, settings.preferredMusicPackage)
            .putString(KEY_APP_ALIASES, aliasesJson)
            .putString(KEY_WAKE_WORD_MODEL_FILE_NAME, settings.wakeWordModelFileName)
            .putString(KEY_WHISPER_MODEL_FILE_NAME, settings.whisperModelFileName)
            .putBoolean(KEY_LLM_FALLBACK_ENABLED, settings.llmFallbackEnabled)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "voice_agent_preferences"
        private const val KEY_PREFERRED_MUSIC_PACKAGE = "preferred_music_package"
        private const val KEY_APP_ALIASES = "app_aliases"
        private const val KEY_WAKE_WORD_MODEL_FILE_NAME = "wake_word_model_file_name"
        private const val KEY_WHISPER_MODEL_FILE_NAME = "whisper_model_file_name"
        private const val KEY_LLM_FALLBACK_ENABLED = "llm_fallback_enabled"

        fun normalizeAlias(value: String): String {
            return value.trim().lowercase(Locale.getDefault())
        }
    }
}
