package com.mythos.app.data.extractor

import android.content.Context
import com.mythos.app.data.model.MediaItem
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
    val isDirectStream: Boolean = false,
    val subtitleUrl: String = ""
)

/**
 * Fetches stream sources directly from the user's device (residential/mobile IP)
 * by running enabled [MythosPlugin] JS plugins in parallel.
 */
class OnDeviceStreamFetcher(context: Context) {

    private val jsRunner = JsPluginRunner(context.applicationContext)

    suspend fun fetchCandidates(
        item: MediaItem,
        season: Int,
        episode: Int,
        plugins: List<MythosPlugin>
    ): List<StreamCandidate> = coroutineScope {
        val targetCat = if (item.isAnime) ProviderCategory.ANIME else ProviderCategory.MOVIES_TV
        val matchingPlugins = plugins
            .filter { it.enabled && (it.category == targetCat || it.category == ProviderCategory.ALL) }
            .sortedBy { it.category != targetCat }

        val results = matchingPlugins.map { plugin ->
            async {
                jsRunner.runPlugin(plugin, item, season, episode)
            }
        }.awaitAll()

        withContext(Dispatchers.Default) {
            results.flatten().distinctBy { it.url }
        }
    }
}
