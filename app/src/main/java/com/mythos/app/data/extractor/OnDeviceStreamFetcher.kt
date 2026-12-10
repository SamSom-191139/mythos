package com.mythos.app.data.extractor

import com.mythos.app.data.api.CineProApiService
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class StreamCandidate(
    val url: String,
    val label: String,
    val referer: String = "",
    val isDirectStream: Boolean = false
)

/**
 * Fetches stream sources directly from the user's device (residential/mobile IP)
 * without opening a visible browser website.
 */
class OnDeviceStreamFetcher(
    private val cineProApi: CineProApiService = CineProApiService()
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

    private val directStreamRegex = Regex(
        """https?://[^"'\s<>]+\.(?:m3u8|mp4)(?:\?[^"'\s<>]*)?""",
        RegexOption.IGNORE_CASE
    )

    suspend fun fetchCandidates(
        item: MediaItem,
        season: Int,
        episode: Int,
        cineProServerUrl: String
    ): List<StreamCandidate> = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<StreamCandidate>()

        // 1. Try CinePro Core (OMSS) if configured
        if (cineProServerUrl.isNotBlank()) {
            val omssResult = if (item.mediaType == MediaType.TV) {
                cineProApi.getTvSources(cineProServerUrl, item.id, season, episode)
            } else {
                cineProApi.getMovieSources(cineProServerUrl, item.id)
            }
            omssResult.getOrNull()?.sources?.forEach { src ->
                val prov = src.provider?.name?.takeIf { it.isNotBlank() } ?: "CinePro"
                candidates.add(
                    StreamCandidate(
                        url = src.url,
                        label = "$prov • ${src.quality}",
                        isDirectStream = true
                    )
                )
            }
        }

        // 2. On-device scraping from phone's IP
        if (item.isAnime) {
            candidates += fetchFromAnime4Up(item.title, item.mediaType == MediaType.TV, episode)
            candidates += fetchFromWitAnime(item.title, item.mediaType == MediaType.TV, episode)
        } else {
            candidates += fetchFromAkwam(item.title, item.mediaType == MediaType.TV, episode)
        }

        // 3. Universal VidSrc embed fallback (resolved invisibly to .m3u8/.mp4 by HiddenStreamResolver)
        val vidSrcUrl = if (item.mediaType == MediaType.TV) {
            "https://vsembed.ru/embed/tv?tmdb=${item.id}&season=$season&episode=$episode"
        } else {
            "https://vsembed.ru/embed/movie?tmdb=${item.id}"
        }
        candidates.add(
            StreamCandidate(
                url = vidSrcUrl,
                label = "VidSrc Embed",
                referer = "https://vsembed.ru/",
                isDirectStream = false
            )
        )

        candidates.distinctBy { it.url }
    }

    private fun fetchFromAnime4Up(
        title: String,
        isTv: Boolean,
        episode: Int
    ): List<StreamCandidate> {
        val base = "https://animee4up.com"
        val encoded = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.toString())
        val searchHtml = httpGet("$base/?s=$encoded", base) ?: return emptyList()

        val animeUrl = Regex("""href=["'](https?://animee4up\.com/anime/[^"']+)["']""")
            .find(searchHtml)?.groupValues?.getOrNull(1) ?: return emptyList()

        val animeHtml = httpGet(animeUrl, base) ?: return emptyList()
        val targetUrl = if (isTv) {
            Regex("""href=["'](https?://animee4up\.com/episode/[^"']*episode-$episode[^"']*)["']""", RegexOption.IGNORE_CASE)
                .find(animeHtml)?.groupValues?.getOrNull(1)
                ?: Regex("""href=["'](https?://animee4up\.com/episode/[^"']+)["']""")
                    .find(animeHtml)?.groupValues?.getOrNull(1)
                ?: animeUrl
        } else {
            Regex("""href=["'](https?://animee4up\.com/episode/[^"']+)["']""")
                .find(animeHtml)?.groupValues?.getOrNull(1) ?: animeUrl
        }

        val pageHtml = httpGet(targetUrl, animeUrl) ?: return emptyList()
        return extractStreamsAndEmbeds(pageHtml, targetUrl, "Anime4Up")
    }

    private fun fetchFromWitAnime(
        title: String,
        isTv: Boolean,
        episode: Int
    ): List<StreamCandidate> {
        val base = "https://witanime.site"
        val encoded = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.toString())
        val searchHtml = httpGet("$base/?s=$encoded", base) ?: return emptyList()

        val animeUrl = Regex("""href=["'](https?://witanime\.site/anime/[^"']+)["']""")
            .find(searchHtml)?.groupValues?.getOrNull(1) ?: return emptyList()

        val animeHtml = httpGet(animeUrl, base) ?: return emptyList()
        val targetUrl = if (isTv) {
            Regex("""href=["'](https?://witanime\.site/episode/[^"']*episode-$episode[^"']*)["']""", RegexOption.IGNORE_CASE)
                .find(animeHtml)?.groupValues?.getOrNull(1)
                ?: Regex("""href=["'](https?://witanime\.site/episode/[^"']+)["']""")
                    .find(animeHtml)?.groupValues?.getOrNull(1)
                ?: animeUrl
        } else {
            Regex("""href=["'](https?://witanime\.site/episode/[^"']+)["']""")
                .find(animeHtml)?.groupValues?.getOrNull(1) ?: animeUrl
        }

        val pageHtml = httpGet(targetUrl, animeUrl) ?: return emptyList()
        return extractStreamsAndEmbeds(pageHtml, targetUrl, "WitAnime")
    }

    private fun fetchFromAkwam(
        title: String,
        isTv: Boolean,
        episode: Int
    ): List<StreamCandidate> {
        val base = "https://akwam.ss"
        val encoded = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.toString())
        val searchHtml = httpGet("$base/search?q=$encoded", base) ?: return emptyList()

        val pathPattern = if (isTv) """https?://akwam\.ss/series/[^"']+""" else """https?://akwam\.ss/movie/[^"']+"""
        val entryUrl = Regex("""href=["']($pathPattern)["']""")
            .find(searchHtml)?.groupValues?.getOrNull(1) ?: return emptyList()

        val entryHtml = httpGet(entryUrl, base) ?: return emptyList()
        val targetUrl = if (isTv) {
            Regex("""href=["'](https?://akwam\.ss/episode/[^"']*-$episode[^"']*)["']""")
                .find(entryHtml)?.groupValues?.getOrNull(1)
                ?: Regex("""href=["'](https?://akwam\.ss/episode/[^"']+)["']""")
                    .find(entryHtml)?.groupValues?.getOrNull(1)
                ?: entryUrl
        } else {
            entryUrl
        }

        val pageHtml = if (targetUrl == entryUrl) entryHtml else (httpGet(targetUrl, entryUrl) ?: return emptyList())
        return extractStreamsAndEmbeds(pageHtml, targetUrl, "Akwam")
    }

    private fun extractStreamsAndEmbeds(
        html: String,
        pageUrl: String,
        providerName: String
    ): List<StreamCandidate> {
        val out = mutableListOf<StreamCandidate>()

        // Direct .m3u8 / .mp4 URLs found in page HTML
        directStreamRegex.findAll(html).forEach { match ->
            out.add(
                StreamCandidate(
                    url = match.value,
                    label = providerName,
                    referer = pageUrl,
                    isDirectStream = true
                )
            )
        }

        // Embed / server URLs (data-ep-url or iframe src)
        val serverRegex = Regex("""(?:data-ep-url|data-link|src)=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        serverRegex.findAll(html).forEach { match ->
            val url = match.groupValues[1]
            val lower = url.lowercase()
            if (!lower.contains("google") &&
                !lower.contains("facebook") &&
                !lower.contains("twitter") &&
                !lower.contains("cloudflare") &&
                !lower.endsWith(".js") &&
                !lower.endsWith(".css") &&
                !lower.endsWith(".png") &&
                !lower.endsWith(".jpg")
            ) {
                out.add(
                    StreamCandidate(
                        url = url,
                        label = "$providerName Server",
                        referer = pageUrl,
                        isDirectStream = lower.contains(".m3u8") || lower.contains(".mp4")
                    )
                )
            }
        }

        return out.distinctBy { it.url }.take(6)
    }

    private fun httpGet(url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Referer", referer)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }
}
