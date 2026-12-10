package com.mythos.app.data.extractor

import android.content.Context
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class StreamCandidate(
    val url: String,
    val label: String,
    val referer: String = "",
    val isDirectStream: Boolean = false,
    val subtitleUrl: String = ""
)

/**
 * Fetches stream sources directly from the user's device (residential/mobile IP)
 * using fast native Kotlin extractors (Akwam, VixSrc, Anime4Up, WitAnime) plus
 * any enabled custom JS plugins.
 */
class OnDeviceStreamFetcher(context: Context) {

    private val jsRunner = JsPluginRunner(context.applicationContext)

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val ua =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    suspend fun fetchCandidates(
        item: MediaItem,
        season: Int,
        episode: Int,
        plugins: List<MythosPlugin>
    ): List<StreamCandidate> = coroutineScope {
        val enabledIds = plugins.filter { it.enabled }.map { it.id.lowercase() }.toSet()

        val titleVariants = if (item.isAnime) {
            withContext(Dispatchers.IO) { fetchAnimeTitleVariants(item.title) }
        } else {
            listOf(item.title)
        }

        val nativeTasks = buildList {
            if ("akwam" in enabledIds || enabledIds.isEmpty()) {
                add(async(Dispatchers.IO) { fetchFromAkwamNative(item, titleVariants, season, episode) })
            }
            if ("vixsrc" in enabledIds || "cineby" in enabledIds || enabledIds.isEmpty()) {
                add(async(Dispatchers.IO) { fetchFromVixSrcNative(item, season, episode) })
                add(async(Dispatchers.IO) { buildEmbedFallbackCandidates(item, season, episode) })
            }
            if (item.isAnime && ("anime4up" in enabledIds || enabledIds.isEmpty())) {
                add(async(Dispatchers.IO) {
                    fetchFromWordPressAnimeNative(titleVariants, episode, "https://animee4up.com", "animee4up\\.com", "Anime4Up")
                })
            }
            if (item.isAnime && ("witanime" in enabledIds || enabledIds.isEmpty())) {
                add(async(Dispatchers.IO) {
                    fetchFromWordPressAnimeNative(titleVariants, episode, "https://witanime.site", "witanime\\.site", "WitAnime")
                })
            }
        }

        // Also run any user-installed custom JS plugins (not already handled natively above)
        val nativeHandledIds = setOf("akwam", "vixsrc", "cineby", "anime4up", "witanime")
        val targetCat = if (item.isAnime) ProviderCategory.ANIME else ProviderCategory.MOVIES_TV
        val customPlugins = plugins.filter {
            it.enabled &&
                it.id.lowercase() !in nativeHandledIds &&
                (it.category == targetCat || it.category == ProviderCategory.ALL)
        }
        val pluginTasks = customPlugins.map { plugin ->
            async { jsRunner.runPlugin(plugin, item, season, episode) }
        }

        val allResults = (nativeTasks.awaitAll() + pluginTasks.awaitAll())
            .flatten()
            .distinctBy { it.url }

        // Put direct streams first
        withContext(Dispatchers.Default) {
            allResults.sortedByDescending { it.isDirectStream }
        }
    }

    private fun fetchAnimeTitleVariants(title: String): List<String> {
        val baseList = mutableListOf(title.trim())
        runCatching {
            val payload = JSONObject().apply {
                put("query", "query(\$s:String){Media(search:\$s,type:ANIME){title{romaji english}}}")
                put("variables", JSONObject().put("s", title.trim()))
            }.toString()
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val tObj = JSONObject(body)
                        .optJSONObject("data")
                        ?.optJSONObject("Media")
                        ?.optJSONObject("title")
                    tObj?.optString("romaji")?.takeIf { it.isNotBlank() }?.let { baseList.add(it.trim()) }
                    tObj?.optString("english")?.takeIf { it.isNotBlank() }?.let { baseList.add(it.trim()) }
                }
            }
        }
        return baseList.distinctBy { it.lowercase() }
    }

    private fun fetchFromAkwamNative(
        item: MediaItem,
        titleVariants: List<String>,
        season: Int,
        episode: Int
    ): List<StreamCandidate> {
        for (variant in titleVariants) {
            val res = fetchFromAkwamSingleTitle(item, variant, season, episode)
            if (res.isNotEmpty()) return res
        }
        return emptyList()
    }

    private fun fetchFromAkwamSingleTitle(
        item: MediaItem,
        rawTitle: String,
        season: Int,
        episode: Int
    ): List<StreamCandidate> {
        val base = "https://akwam.ss"
        val cleanTitle = rawTitle.replace(Regex("[:\\-–—]"), " ").replace(Regex("\\s+"), " ").trim()
        val section = if (item.mediaType == MediaType.TV) "series" else "movie"
        val encoded = URLEncoder.encode(cleanTitle, StandardCharsets.UTF_8.toString())
        val searchHtml = httpGet("$base/search?q=$encoded&section=$section", "$base/") ?: return emptyList()

        val seasonHints = when (season) {
            1 -> listOf("الموسم الاول", "الموسم الأول", "الموسم 1", "season 1", "s01")
            2 -> listOf("الموسم الثاني", "الموسم 2", "season 2", "s02")
            3 -> listOf("الموسم الثالث", "الموسم 3", "season 3", "s03")
            4 -> listOf("الموسم الرابع", "الموسم 4", "season 4", "s04")
            5 -> listOf("الموسم الخامس", "الموسم 5", "season 5", "s05")
            6 -> listOf("الموسم السادس", "الموسم 6", "season 6", "s06")
            7 -> listOf("الموسم السابع", "الموسم 7", "season 7", "s07")
            8 -> listOf("الموسم الثامن", "الموسم 8", "season 8", "s08")
            9 -> listOf("الموسم التاسع", "الموسم 9", "season 9", "s09")
            10 -> listOf("الموسم العاشر", "الموسم 10", "season 10", "s10")
            else -> listOf("الموسم $season", "season $season")
        }

        val entryRegex = Regex(
            """<h3[^>]*class=["'][^"']*entry-title[^"']*["'][^>]*>\s*<a[^>]*href=["']([^"']+)["'][^>]*>([\s\S]*?)</a>""",
            RegexOption.IGNORE_CASE
        )
        val qWords = cleanTitle.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }

        fun scoreHtml(html: String): Pair<String, Int>? {
            var bestHref: String? = null
            var bestScore = -1
            entryRegex.findAll(html).forEach { m ->
                val href = m.groupValues[1]
                if (item.mediaType == MediaType.MOVIE && !href.contains("/movie/")) return@forEach
                if (item.mediaType == MediaType.TV && !href.contains("/series/") && !href.contains("/shows/")) return@forEach
                val hay = (m.groupValues[2].replace(Regex("<[^>]+>"), " ") + " " + href).lowercase()
                val exact = hay.contains(cleanTitle.lowercase())
                val allWords = qWords.isNotEmpty() && qWords.all { hay.includesWord(it) }
                if (!exact && !allWords) return@forEach
                var score = if (exact) 100 else 60
                qWords.forEach { w -> if (hay.includesWord(w)) score += 10 }
                if (item.mediaType == MediaType.TV && seasonHints.any { hay.contains(it) }) {
                    score += 25
                }
                if (score > bestScore) {
                    bestScore = score
                    bestHref = href
                }
            }
            return bestHref?.let { it to bestScore }
        }

        var best = scoreHtml(searchHtml)
        if (best == null || best.second < 100) {
            val page2Html = httpGet("$base/search?q=$encoded&section=$section&page=2", "$base/")
            val best2 = page2Html?.let { scoreHtml(it) }
            if (best2 != null && (best == null || best2.second > best.second)) {
                best = best2
            }
        }
        if ((best == null || best.second < 100) && qWords.size >= 2) {
            val rarestWord = qWords.maxByOrNull { it.length }
            if (!rarestWord.isNullOrBlank()) {
                val encWord = URLEncoder.encode(rarestWord, StandardCharsets.UTF_8.toString())
                val rareHtml = httpGet("$base/search?q=$encWord&section=$section", "$base/")
                val bestRare = rareHtml?.let { scoreHtml(it) }
                if (bestRare != null && (best == null || bestRare.second > best.second)) {
                    best = bestRare
                }
            }
        }

        val itemUrl = best?.first ?: return emptyList()
        var pageHtml = httpGet(itemUrl, "$base/") ?: return emptyList()

        if (item.mediaType == MediaType.TV && pageHtml.contains("/episode/")) {
            val epRegex = Regex("""<a[^>]*href=["'](https?://[^"']*\/episode\/[^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
            val epMatches = epRegex.findAll(pageHtml).toList()
            val chosenEp = epMatches.firstOrNull { m ->
                val epTitle = m.groupValues[2].replace(Regex("<[^>]+>"), "").trim()
                val num = Regex("""(?:الحلقة|حلقة|Episode)\s*:?\s*(\d+)""", RegexOption.IGNORE_CASE)
                    .find(epTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: Regex("""-(\d+)$""").find(m.groupValues[1])?.groupValues?.getOrNull(1)?.toIntOrNull()
                num == episode
            } ?: epMatches.firstOrNull()

            if (chosenEp != null) {
                httpGet(chosenEp.groupValues[1], itemUrl)?.let { pageHtml = it }
            }
        }

        val watchUrls = Regex("""href=["'](https?://[^"']*\/watch\/\d+\/[^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(pageHtml)
            .map { it.groupValues[1] }
            .distinct()
            .take(3)
            .toList()

        val out = mutableListOf<StreamCandidate>()
        for (wUrl in watchUrls) {
            val wHtml = httpGet(wUrl, itemUrl) ?: continue
            Regex("""<source[^>]*src=["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
                .findAll(wHtml)
                .forEach { sm ->
                    val tag = sm.value
                    val mediaUrl = sm.groupValues[1].trim()
                    if (mediaUrl.startsWith("http")) {
                        val size = Regex("""size=["']?(\d+)["']?""", RegexOption.IGNORE_CASE)
                            .find(tag)?.groupValues?.getOrNull(1)
                        val q = if (size != null) "${size}p" else "HD"
                        out.add(
                            StreamCandidate(
                                url = mediaUrl,
                                label = "Akwam • $q",
                                referer = wUrl,
                                isDirectStream = true
                            )
                        )
                    }
                }
        }
        return out
    }

    private fun fetchFromVixSrcNative(item: MediaItem, season: Int, episode: Int): List<StreamCandidate> {
        val base = "https://vixsrc.to"
        val apiUrl = if (item.mediaType == MediaType.TV) {
            "$base/api/tv/${item.id}/$season/$episode"
        } else {
            "$base/api/movie/${item.id}"
        }
        val apiRaw = httpGet(apiUrl, "$base/", origin = base) ?: return emptyList()
        val src = runCatching { JSONObject(apiRaw).optString("src") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return emptyList()

        val html = httpGet("$base$src", "$base/", origin = base) ?: return emptyList()
        val token = Regex("""token["']\s*:\s*["']([^"']+)""").find(html)?.groupValues?.getOrNull(1)
        val expires = Regex("""expires["']\s*:\s*["']([^"']+)""").find(html)?.groupValues?.getOrNull(1)
        val playlist = Regex("""url\s*:\s*["']([^"']+)""").find(html)?.groupValues?.getOrNull(1)
        if (token.isNullOrBlank() || expires.isNullOrBlank() || playlist.isNullOrBlank()) return emptyList()

        val sep = if (playlist.contains("?")) "&" else "?"
        val masterUrl = "$playlist${sep}token=$token&expires=$expires&h=1"
        return listOf(
            StreamCandidate(
                url = masterUrl,
                label = "Cineby / VixSrc • HLS",
                referer = "$base/",
                isDirectStream = true
            )
        )
    }

    private fun fetchFromWordPressAnimeNative(
        titleVariants: List<String>,
        episode: Int,
        base: String,
        hostPattern: String,
        label: String
    ): List<StreamCandidate> {
        val animeRegex = Regex("""href=["'](https?://$hostPattern/anime/[^"']+)["']""", RegexOption.IGNORE_CASE)
        val epRegex = Regex(
            """href=["'](https?://$hostPattern/episode/[^"']*(?:episode-|%d8%a7%d9%84%d8%ad%d9%84%d9%82%d8%a9-|\u0627\u0644\u062d\u0644\u0642\u0629-)$episode(?:[^0-9"']|$)[^"']*)["']""",
            RegexOption.IGNORE_CASE
        )
        val anyEpRegex = Regex("""href=["'](https?://$hostPattern/episode/[^"']+)["']""", RegexOption.IGNORE_CASE)

        for (variant in titleVariants) {
            val encoded = URLEncoder.encode(variant.trim(), StandardCharsets.UTF_8.toString())
            val searchHtml = httpGet("$base/?s=$encoded", "$base/") ?: continue
            val qWords = variant.lowercase().split(Regex("\\s+")).filter { it.length >= 3 }
            val animeUrl = animeRegex.findAll(searchHtml)
                .map { it.groupValues[1] }
                .firstOrNull { u ->
                    val low = u.lowercase()
                    qWords.isEmpty() || qWords.all { low.contains(it) } ||
                        (qWords.size >= 2 && qWords.count { low.contains(it) } >= (qWords.size + 1) / 2)
                }
                ?: continue
            val animeHtml = httpGet(animeUrl, "$base/") ?: continue
            val targetUrl = epRegex.find(animeHtml)?.groupValues?.getOrNull(1)
                ?: anyEpRegex.find(animeHtml)?.groupValues?.getOrNull(1)
                ?: animeUrl
            return listOf(
                StreamCandidate(
                    url = targetUrl,
                    label = label,
                    referer = animeUrl,
                    isDirectStream = false
                )
            )
        }
        return emptyList()
    }

    private fun buildEmbedFallbackCandidates(item: MediaItem, season: Int, episode: Int): List<StreamCandidate> {
        val isTv = item.mediaType == MediaType.TV
        val vidNestUrl = if (isTv) "https://vidnest.fun/tv/${item.id}/$season/$episode" else "https://vidnest.fun/movie/${item.id}"
        val vidSrcUrl = if (isTv) "https://vidsrc.sh/embed/tv/${item.id}/$season/$episode" else "https://vidsrc.sh/embed/movie/${item.id}"
        val vidLinkUrl = if (isTv) "https://vidlink.pro/tv/${item.id}/$season/$episode" else "https://vidlink.pro/movie/${item.id}"
        return listOf(
            StreamCandidate(
                url = vidNestUrl,
                label = "Cineby / VidNest",
                referer = "https://cineby.tech/",
                isDirectStream = false
            ),
            StreamCandidate(
                url = vidSrcUrl,
                label = "VidSrc",
                referer = "https://vidsrc.to/",
                isDirectStream = false
            ),
            StreamCandidate(
                url = vidLinkUrl,
                label = "VidLink",
                referer = "https://vidlink.pro/",
                isDirectStream = false
            )
        )
    }

    private fun String.includesWord(word: String): Boolean = contains(word)

    private fun httpGet(url: String, referer: String, origin: String = ""): String? {
        return runCatching {
            val safeUrl = encodeNonAsciiUrl(url)
            val safeReferer = encodeNonAsciiUrl(referer)
            val req = Request.Builder()
                .url(safeUrl)
                .header("User-Agent", ua)
                .header("Accept", "application/json, text/html, */*")
                .apply {
                    if (safeReferer.isNotBlank()) header("Referer", safeReferer)
                    if (origin.isNotBlank()) header("Origin", origin)
                }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private fun encodeNonAsciiUrl(raw: String): String {
        if (raw.all { it.code <= 0x7F }) return raw
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch.code <= 0x7F) {
                sb.append(ch)
            } else {
                sb.append(URLEncoder.encode(ch.toString(), StandardCharsets.UTF_8.toString()))
            }
        }
        return sb.toString()
    }
}
