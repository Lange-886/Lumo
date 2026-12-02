package io.github.cinevault.player.data.local

import android.content.Context
import io.github.cinevault.player.BuildConfig
import io.github.cinevault.player.data.model.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("cinevault_settings", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _settings = MutableStateFlow(loadInitial())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadInitial(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS_JSON, null)
        val decoded = if (raw != null) {
            runCatching { json.decodeFromString<AppSettings>(raw) }.getOrDefault(AppSettings())
        } else {
            AppSettings()
        }
        // If user injected a personal key in gitignored local.properties and hasn't entered one in UI yet
        return if (decoded.tmdbApiKey.isBlank() && BuildConfig.LOCAL_TMDB_API_KEY.isNotBlank()) {
            decoded.copy(tmdbApiKey = BuildConfig.LOCAL_TMDB_API_KEY)
        } else {
            decoded
        }
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs.edit().putString(KEY_SETTINGS_JSON, json.encodeToString(updated)).apply()
    }

    fun replace(newSettings: AppSettings) {
        _settings.value = newSettings
        prefs.edit().putString(KEY_SETTINGS_JSON, json.encodeToString(newSettings)).apply()
    }

    companion object {
        private const val KEY_SETTINGS_JSON = "app_settings_v1"
    }
}
