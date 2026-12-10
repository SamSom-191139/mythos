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
import com.mythos.app.data.model.WebProvider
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
        val CINEPRO_SERVER_URL = stringPreferencesKey("cinepro_server_url")
        val DEFAULT_LANGUAGE = stringPreferencesKey("default_language")
        val RESTRICT_TO_PROVIDER_DOMAIN = booleanPreferencesKey("restrict_to_provider_domain")
        val PROVIDERS_JSON = stringPreferencesKey("providers_json")
        val PLUGINS_JSON = stringPreferencesKey("plugins_v2_json")
        val WATCHLIST_JSON = stringPreferencesKey("watchlist_json")
    }

    val tmdbApiKeyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.TMDB_API_KEY]?.takeIf { it.isNotBlank() } ?: BuildConfig.TMDB_API_KEY
    }

    val cineProServerUrlFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.CINEPRO_SERVER_URL].orEmpty()
    }

    val defaultLanguageFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.DEFAULT_LANGUAGE] ?: "en"
    }

    val restrictToProviderDomainFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.RESTRICT_TO_PROVIDER_DOMAIN] ?: false
    }

    val providersFlow: Flow<List<WebProvider>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.PROVIDERS_JSON]
        if (raw.isNullOrBlank()) {
            ProviderConfig.DEFAULT_PROVIDERS
        } else {
            runCatching { json.decodeFromString<List<WebProvider>>(raw) }
                .getOrElse { ProviderConfig.DEFAULT_PROVIDERS }
        }
    }

    val pluginsFlow: Flow<List<MythosPlugin>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.PLUGINS_JSON]
        if (raw.isNullOrBlank()) {
            DefaultPlugins.ALL_DEFAULT_PLUGINS
        } else {
            runCatching { json.decodeFromString<List<MythosPlugin>>(raw) }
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
        if (prefs[Keys.PROVIDERS_JSON] == null) {
            saveProviders(ProviderConfig.DEFAULT_PROVIDERS)
        }
    }

    suspend fun setTmdbApiKey(apiKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TMDB_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setCineProServerUrl(url: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CINEPRO_SERVER_URL] = url.trim().trimEnd('/')
        }
    }

    suspend fun setDefaultLanguage(languageCode: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_LANGUAGE] = languageCode
        }
    }

    suspend fun setRestrictToProviderDomain(restrict: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.RESTRICT_TO_PROVIDER_DOMAIN] = restrict
        }
    }

    suspend fun saveProviders(providers: List<WebProvider>) {
        val normalized = providers.mapIndexed { index, provider ->
            provider.copy(priority = index + 1)
        }
        context.dataStore.edit { prefs ->
            prefs[Keys.PROVIDERS_JSON] = json.encodeToString(normalized)
        }
    }

    suspend fun upsertProvider(provider: WebProvider) {
        val current = providersFlow.first().toMutableList()
        val idx = current.indexOfFirst { it.id == provider.id }
        if (idx >= 0) {
            current[idx] = provider
        } else {
            current.add(provider.copy(priority = current.size + 1))
        }
        saveProviders(current)
    }

    suspend fun deleteProvider(providerId: String) {
        val current = providersFlow.first().filterNot { it.id == providerId }
        saveProviders(current)
    }

    suspend fun moveProvider(providerId: String, direction: Int) {
        val current = providersFlow.first().toMutableList()
        val idx = current.indexOfFirst { it.id == providerId }
        val target = idx + direction
        if (idx >= 0 && target in current.indices) {
            val item = current.removeAt(idx)
            current.add(target, item)
            saveProviders(current)
        }
    }

    suspend fun resetDefaultProviders() {
        saveProviders(ProviderConfig.DEFAULT_PROVIDERS)
    }

    suspend fun savePlugins(plugins: List<MythosPlugin>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PLUGINS_JSON] = json.encodeToString(plugins)
        }
    }

    suspend fun upsertPlugin(plugin: MythosPlugin) {
        val current = pluginsFlow.first().toMutableList()
        val idx = current.indexOfFirst { it.id == plugin.id }
        if (idx >= 0) {
            current[idx] = plugin
        } else {
            current.add(0, plugin)
        }
        savePlugins(current)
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
}
