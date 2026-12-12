package com.mythos.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mythos.app.BuildConfig
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.plugin.DefaultPlugins
import com.mythos.app.data.plugin.MythosPlugin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "mythos_settings")

class SettingsRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val WYZIE_API_KEY = stringPreferencesKey("wyzie_api_key")
        val SUBDL_API_KEY = stringPreferencesKey("subdl_api_key")
        val OPENSUBTITLES_API_KEY = stringPreferencesKey("opensubtitles_api_key")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val AUDIO_WORKER_URL = stringPreferencesKey("audio_worker_url")
        val SUBTITLES_ENABLED = booleanPreferencesKey("subtitles_enabled")
        val DEFAULT_LANGUAGE = stringPreferencesKey("default_language")
        val PLUGINS_JSON = stringPreferencesKey("plugins_v6_json")
        val SAFAA_SYNCED = booleanPreferencesKey("safaa_salam_synced_v3")
        val WATCHLIST_JSON = stringPreferencesKey("watchlist_json")
    }

    val tmdbApiKeyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.TMDB_API_KEY]?.takeIf { it.isNotBlank() } ?: BuildConfig.TMDB_API_KEY
    }

    val wyzieApiKeyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.WYZIE_API_KEY].orEmpty()
    }

    val subdlApiKeyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.SUBDL_API_KEY].orEmpty()
    }

    val openSubtitlesApiKeyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.OPENSUBTITLES_API_KEY].orEmpty()
    }

    val geminiApiKeyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.GEMINI_API_KEY].orEmpty()
    }

    val audioWorkerUrlFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUDIO_WORKER_URL] ?: DEFAULT_AUDIO_WORKER_URL
    }

    val subtitlesEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SUBTITLES_ENABLED] ?: true
    }

    val defaultLanguageFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.DEFAULT_LANGUAGE] ?: "en"
    }

    val pluginsFlow: Flow<List<MythosPlugin>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.PLUGINS_JSON]
        if (raw.isNullOrBlank()) {
            DefaultPlugins.ALL_DEFAULT_PLUGINS
        } else {
            runCatching {
                json.decodeFromString<List<MythosPlugin>>(raw)
                    .filter { it.id !in setOf("fmovie", "witanime", "anime4up", "egydead") }
            }
                .getOrElse { DefaultPlugins.ALL_DEFAULT_PLUGINS }
        }
    }

    val watchlistFlow: Flow<List<MediaItem>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.WATCHLIST_JSON]
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<MediaItem>>(raw) }
                .getOrElse { emptyList() }
        }
    }

    suspend fun ensureProvidersSeeded() {
        val prefs = context.dataStore.data.first()
        if (prefs[Keys.PLUGINS_JSON] == null) {
            savePlugins(DefaultPlugins.ALL_DEFAULT_PLUGINS)
        }
    }

    suspend fun setTmdbApiKey(apiKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TMDB_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setWyzieApiKey(apiKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WYZIE_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setSubdlApiKey(apiKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SUBDL_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setOpenSubtitlesApiKey(apiKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OPENSUBTITLES_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setAudioWorkerUrl(url: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUDIO_WORKER_URL] = url.trim().trimEnd('/')
        }
    }

    suspend fun setSubtitlesEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.SUBTITLES_ENABLED] = enabled }
    }

    suspend fun setDefaultLanguage(languageCode: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_LANGUAGE] = languageCode
        }
    }

    suspend fun savePlugins(plugins: List<MythosPlugin>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PLUGINS_JSON] = json.encodeToString(plugins)
        }
    }

    suspend fun upsertPlugin(plugin: MythosPlugin) {
        upsertPlugins(listOf(plugin))
    }

    suspend fun upsertPlugins(newPlugins: List<MythosPlugin>) {
        if (newPlugins.isEmpty()) return
        val current = pluginsFlow.first().toMutableList()
        newPlugins.forEach { plugin ->
            val normalizedId = plugin.id.removePrefix("nuvio_").lowercase()
            val idx = current.indexOfFirst {
                it.id.removePrefix("nuvio_").lowercase() == normalizedId
            }
            if (idx >= 0) {
                current[idx] = plugin.copy(id = normalizedId, enabled = current[idx].enabled)
            } else {
                current.add(plugin.copy(id = normalizedId))
            }
        }
        savePlugins(current.distinctBy { it.id.removePrefix("nuvio_").lowercase() })
    }

    suspend fun isSafaaSynced(): Boolean = context.dataStore.data.first()[Keys.SAFAA_SYNCED] ?: false

    suspend fun markSafaaSynced() {
        context.dataStore.edit { prefs ->
            prefs[Keys.SAFAA_SYNCED] = true
        }
    }

    suspend fun togglePlugin(pluginId: String, enabled: Boolean) {
        val current = pluginsFlow.first().map {
            if (it.id == pluginId) it.copy(enabled = enabled) else it
        }
        savePlugins(current)
    }

    suspend fun deletePlugin(pluginId: String) {
        val current = pluginsFlow.first().filterNot { it.id == pluginId }
        savePlugins(current)
    }

    suspend fun resetDefaultPlugins() {
        savePlugins(DefaultPlugins.ALL_DEFAULT_PLUGINS)
    }

    suspend fun toggleWatchlist(item: MediaItem) {
        val current = watchlistFlow.first().toMutableList()
        val existingIdx = current.indexOfFirst { it.id == item.id && it.mediaType == item.mediaType }
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
        } else {
            current.add(0, item)
        }
        context.dataStore.edit { prefs ->
            prefs[Keys.WATCHLIST_JSON] = json.encodeToString(current)
        }
    }

    companion object {
        const val DEFAULT_AUDIO_WORKER_URL = "https://mythos-subtitle-worker.onrender.com"
    }
}
