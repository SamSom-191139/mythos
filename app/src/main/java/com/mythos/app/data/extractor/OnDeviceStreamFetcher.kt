package com.mythos.app.data.extractor

import android.content.Context
import com.mythos.app.data.api.CineProApiService
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.MediaType
import com.mythos.app.data.model.ProviderCategory
import com.mythos.app.data.plugin.JsPluginRunner
import com.mythos.app.data.plugin.MythosPlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class StreamCandidate(
    val url: String,
    val label: String,
    val referer: String = "",
    val isDirectStream: Boolean = false
)

/**
 * Fetches stream sources directly from the user's device (residential/mobile IP)
 * by running enabled [MythosPlugin] JS plugins (and optional CinePro Core).
 */
class OnDeviceStreamFetcher(
    context: Context,
    private val cineProApi: CineProApiService = CineProApiService()
) {
    private val jsRunner = JsPluginRunner(context.applicationContext)

    suspend fun fetchCandidates(
        item: MediaItem,
        season: Int,
        episode: Int,
        cineProServerUrl: String,
        plugins: List<MythosPlugin>
    ): List<StreamCandidate> = coroutineScope {
        val candidates = mutableListOf<StreamCandidate>()

        // 1. Optional CinePro Core (OMSS)
        val cineProDeferred = async(Dispatchers.IO) {
            if (cineProServerUrl.isBlank()) return@async emptyList()
            val omssResult = if (item.mediaType == MediaType.TV) {
                cineProApi.getTvSources(cineProServerUrl, item.id, season, episode)
            } else {
                cineProApi.getMovieSources(cineProServerUrl, item.id)
            }
            omssResult.getOrNull()?.sources?.map { src ->
                val prov = src.provider?.name?.takeIf { it.isNotBlank() } ?: "CinePro"
                StreamCandidate(
                    url = src.url,
                    label = "$prov • ${src.quality}",
                    isDirectStream = true
                )
            }.orEmpty()
        }

        // 2. Run matching enabled JS plugins on-device in parallel
        val targetCat = if (item.isAnime) ProviderCategory.ANIME else ProviderCategory.MOVIES_TV
        val matchingPlugins = plugins
            .filter { it.enabled && (it.category == targetCat || it.category == ProviderCategory.ALL) }
            .sortedBy { it.category != targetCat }

        val pluginDeferreds = matchingPlugins.map { plugin ->
            async {
                jsRunner.runPlugin(plugin, item, season, episode)
            }
        }

        candidates += cineProDeferred.await()
        pluginDeferreds.awaitAll().forEach { list ->
            candidates += list
        }

        withContext(Dispatchers.Default) {
            candidates.distinctBy { it.url }
        }
    }
}
