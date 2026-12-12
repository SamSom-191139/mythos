package com.mythos.app.data.extractor

import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.MediaType
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Ported extractors from Abodabodd/re-3arabi for reachable Arabic/Anime providers
 * that do not require a Cloudflare WebView bypass (Shahid4u and Animerco).
 */
object Re3arabiExtractors {

    private fun newSessionClient(): OkHttpClient {
        val jar = object : CookieJar {
            private val store = ConcurrentHashMap<String, List<Cookie>>()
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val existing = store[url.host].orEmpty().associateBy { it.name }.toMutableMap()
                cookies.forEach { existing[it.name] = it }
                store[url.host] = existing.values.toList()
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> = store[url.host].orEmpty()
        }
        return OkHttpClient.Builder()
            .cookieJar(jar)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private fun getWithFinalUrl(
        client: OkHttpClient,
        url: String,
        ua: String,
        referer: String = ""
    ): Pair<String, String>? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .apply { if (referer.isNotBlank()) header("Referer", referer) }
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                resp.request.url.toString() to body
            }
        }.getOrNull()
    }

    private fun matchesWords(hay: String, cleanTitle: String): Boolean {
        val words = cleanTitle.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
        if (words.isEmpty()) return false
        val low = hay.lowercase().replace(Regex("[:\\-–—/_]"), " ")
        return words.all { w ->
            if (w.length <= 3) Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(low)
            else low.contains(w)
        }
    }

    fun fetchFromAnimerco(
        ua: String,
        item: MediaItem,
        titleVariants: List<String>,
        season: Int,
        episode: Int
    ): List<StreamCandidate> {
        val client = newSessionClient()
        val base = "https://gat.animerco.org"

        var animeUrl: String? = null
        var animeFinalBase = base
        for (variant in titleVariants.take(3)) {
            val clean = variant.replace(Regex("[:\\-–—]"), " ").replace(Regex("\\s+"), " ").trim()
            if (clean.isBlank()) continue
            val enc = URLEncoder.encode(clean, StandardCharsets.UTF_8.toString())
            val (finalSearchUrl, html) = getWithFinalUrl(client, "$base/?s=$enc", ua, "$base/") ?: continue
            finalSearchUrl.toHttpUrlOrNull()?.let { animeFinalBase = "${it.scheme}://${it.host}" }

            val cardRegex = Regex(
                """<a[^>]*href=["'](https?://[^"']*/(?:animes|movies)/[^"']+)["'][^>]*>([\s\S]*?)</a>""",
                RegexOption.IGNORE_CASE
            )
            val candidates = cardRegex.findAll(html).map { m ->
                val href = m.groupValues[1]
                val inner = m.groupValues[2].replace(Regex("<[^>]+>"), " ")
                href to "$inner $href"
            }.distinctBy { it.first }.toList()

            animeUrl = candidates.firstOrNull { (href, hay) ->
                val isMovieHref = href.contains("/movies/")
                val typeOk = if (item.mediaType == MediaType.MOVIE) isMovieHref else !isMovieHref
                typeOk && matchesWords(hay, clean)
            }?.first ?: candidates.firstOrNull { (_, hay) -> matchesWords(hay, clean) }?.first

            if (animeUrl != null) break
        }

        val targetPageUrl = animeUrl ?: return emptyList()
        val (_, animeHtml) = getWithFinalUrl(client, targetPageUrl, ua, animeFinalBase) ?: return emptyList()

        val episodePageUrl: String = if (item.mediaType == MediaType.MOVIE) {
            targetPageUrl
        } else {
            // Check season links first if present
            val seasonLinks = Regex("""href=["'](https?://[^"']*/seasons/[^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(animeHtml)
                .map { it.groupValues[1] }
                .filter { !it.endsWith("/seasons/") }
                .distinct()
                .toList()

            var epContainerHtml = animeHtml
            var epContainerUrl = targetPageUrl
            if (seasonLinks.isNotEmpty()) {
                val chosenSeason = seasonLinks.firstOrNull {
                    it.contains("season-$season", ignoreCase = true) || it.endsWith("-$season/")
                } ?: seasonLinks.getOrNull(season - 1) ?: seasonLinks.first()
                getWithFinalUrl(client, chosenSeason, ua, targetPageUrl)?.let { (u, h) ->
                    epContainerUrl = u
                    epContainerHtml = h
                }
            }

            val epLinks = Regex("""href=["'](https?://[^"']*/episodes/[^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(epContainerHtml)
                .map { it.groupValues[1] }
                .filter { !it.endsWith("/episodes/") }
                .distinct()
                .toList()

            epLinks.firstOrNull { url ->
                val num = Regex("""-(\d+)/?$""").find(url)?.groupValues?.getOrNull(1)?.toIntOrNull()
                num == episode
            } ?: epLinks.getOrNull(episode - 1) ?: return emptyList()
        }

        val (finalEpUrl, epHtml) = getWithFinalUrl(client, episodePageUrl, ua, targetPageUrl) ?: return emptyList()
        val epUri = finalEpUrl.toHttpUrlOrNull()
        val ajaxUrl = if (epUri != null) "${epUri.scheme}://${epUri.host}/wp-admin/admin-ajax.php" else "$animeFinalBase/wp-admin/admin-ajax.php"
        val globalNonce = Regex(""""nonce"\s*:\s*"([a-f0-9]+)"""", RegexOption.IGNORE_CASE)
            .find(epHtml)?.groupValues?.getOrNull(1).orEmpty()

        val btnRegex = Regex("""<a[^>]*class=["'][^"']*\boption\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE)
        val out = mutableListOf<StreamCandidate>()

        for (bm in btnRegex.findAll(epHtml).take(6)) {
            val tag = bm.value
            val directEmbed = Regex("""data-embed-url=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(tag)?.groupValues?.getOrNull(1)?.replace("&amp;", "&")

            var playerWrapperUrl = directEmbed
            if (playerWrapperUrl.isNullOrBlank()) {
                val postId = Regex("""data-post=["']([^"']+)["']""").find(tag)?.groupValues?.getOrNull(1) ?: continue
                val nume = Regex("""data-nume=["']([^"']+)["']""").find(tag)?.groupValues?.getOrNull(1) ?: continue
                val dtype = Regex("""data-type=["']([^"']+)["']""").find(tag)?.groupValues?.getOrNull(1) ?: "tv"
                val sec = Regex("""data-nonce=["']([^"']+)["']""").find(tag)?.groupValues?.getOrNull(1) ?: globalNonce

                val form = FormBody.Builder()
                    .add("action", "player_ajax")
                    .add("post", postId)
                    .add("nume", nume)
                    .add("type", dtype)
                    .apply {
                        if (sec.isNotBlank()) add("security", sec)
                        if (globalNonce.isNotBlank()) add("nonce", globalNonce)
                    }
                    .build()
                val req = Request.Builder()
                    .url(ajaxUrl)
                    .header("User-Agent", ua)
                    .header("Referer", finalEpUrl)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(form)
                    .build()
                val ajaxJson = runCatching {
                    client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
                }.getOrNull() ?: continue
                playerWrapperUrl = runCatching { JSONObject(ajaxJson).optString("embed_url") }.getOrNull()
            }

            val wrapperUrl = playerWrapperUrl?.takeIf { it.startsWith("http") } ?: continue
            val (_, playerHtml) = getWithFinalUrl(client, wrapperUrl, ua, finalEpUrl) ?: continue

            val directMedia = Regex("""https?://[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
                .find(playerHtml)?.value
            if (!directMedia.isNullOrBlank()) {
                out.add(StreamCandidate(url = directMedia, label = "Animerco", referer = wrapperUrl, isDirectStream = true))
            } else {
                val iframeSrc = Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(playerHtml)?.groupValues?.getOrNull(1)
                if (!iframeSrc.isNullOrBlank() && iframeSrc.startsWith("http")) {
                    out.add(StreamCandidate(url = iframeSrc, label = "Animerco", referer = wrapperUrl, isDirectStream = false))
                }
            }
        }
        return out.distinctBy { it.url }
    }

    fun fetchFromShahid4u(
        ua: String,
        item: MediaItem,
        titleVariants: List<String>,
        season: Int,
        episode: Int
    ): List<StreamCandidate> {
        val client = newSessionClient()
        val base = "https://shahheed4u.co"

        var watchPageUrl: String? = null
        for (variant in titleVariants.take(2)) {
            val clean = variant.replace(Regex("[:\\-–—]"), " ").replace(Regex("\\s+"), " ").trim()
            if (clean.isBlank()) continue
            val enc = URLEncoder.encode(clean, StandardCharsets.UTF_8.toString())
            val (_, searchHtml) = getWithFinalUrl(client, "$base/search?s=$enc", ua, "$base/") ?: continue

            val linkRegex = Regex("""href=["'](https?://[^"']*/(?:film|series|episode|watch)/[^"']+)["']""", RegexOption.IGNORE_CASE)
            val links = linkRegex.findAll(searchHtml).map { it.groupValues[1] }.distinct().toList()

            val matched = if (item.mediaType == MediaType.MOVIE) {
                links.firstOrNull { href ->
                    (href.contains("/film/") || href.contains("/watch/")) &&
                        matchesWords(java.net.URLDecoder.decode(href, "UTF-8"), clean)
                }
            } else {
                val epMatched = links.firstOrNull { href ->
                    val decoded = java.net.URLDecoder.decode(href, "UTF-8")
                    (href.contains("/episode/") || href.contains("/watch/")) &&
                        matchesWords(decoded, clean) &&
                        Regex("""(?:الحلقة|episode|ep)[-\s]*$episode(?:\D|$)""", RegexOption.IGNORE_CASE).containsMatchIn(decoded)
                }
                epMatched ?: links.firstOrNull { href ->
                    href.contains("/series/") && matchesWords(java.net.URLDecoder.decode(href, "UTF-8"), clean)
                }
            }

            if (matched != null) {
                watchPageUrl = if (matched.contains("/series/")) {
                    val (_, seriesHtml) = getWithFinalUrl(client, matched, ua, "$base/") ?: continue
                    val epLinks = Regex("""href=["'](https?://[^"']*/(?:episode|watch)/[^"']+)["']""", RegexOption.IGNORE_CASE)
                        .findAll(seriesHtml).map { it.groupValues[1] }.distinct().toList()
                    epLinks.firstOrNull { href ->
                        val decoded = java.net.URLDecoder.decode(href, "UTF-8")
                        Regex("""(?:الحلقة|episode|ep)[-\s]*$episode(?:\D|$)""", RegexOption.IGNORE_CASE).containsMatchIn(decoded)
                    } ?: epLinks.firstOrNull()
                } else {
                    matched
                }
            }
            if (watchPageUrl != null) break
        }

        val targetWatch = watchPageUrl
            ?.replace("/film/", "/watch/")
            ?.replace("/episode/", "/watch/")
            ?.replace("/download/", "/watch/")
            ?: return emptyList()

        val (finalWatchUrl, watchHtml) = getWithFinalUrl(client, targetWatch, ua, "$base/") ?: return emptyList()
        val uri = finalWatchUrl.toHttpUrlOrNull() ?: return emptyList()
        val origin = "${uri.scheme}://${uri.host}"

        val csrf = Regex("""csrfToken\s*=\s*["']([^"']+)["']""").find(watchHtml)?.groupValues?.getOrNull(1) ?: return emptyList()
        val watchKey = Regex("""watchResolveKey\s*=\s*["']([^"']+)["']""").find(watchHtml)?.groupValues?.getOrNull(1) ?: return emptyList()

        val trapTokens = Regex("""data-honeytoken[^>]*data-token=["']([^"']+)["']""")
            .findAll(watchHtml).map { it.groupValues[1] }.toSet()

        val tokens = Regex("""<button[^>]*btn-server[^>]*data-token=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(watchHtml)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() && it !in trapTokens }
            .distinct()
            .take(5)
            .toList()

        val out = mutableListOf<StreamCandidate>()
        tokens.forEachIndexed { idx, tok ->
            val elapsed = 2200 + idx * 500
            val payload = JSONObject().apply {
                put("key", watchKey)
                put("token", tok)
                put("human_signal", JSONObject().apply {
                    put("version", 1)
                    put("elapsed_ms", elapsed)
                    put("visible_ms", elapsed)
                    put("pointer", 3 + idx)
                    put("click", 1 + idx)
                    put("touch", 0)
                    put("scroll", 1)
                    put("key", 0)
                })
            }.toString()

            val postReq = Request.Builder()
                .url("$origin/watch/resolve")
                .header("User-Agent", ua)
                .header("Accept", "application/json")
                .header("X-CSRF-TOKEN", csrf)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Origin", origin)
                .header("Referer", finalWatchUrl)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val resolveBody = runCatching {
                client.newCall(postReq).execute().use { if (it.isSuccessful) it.body?.string() else null }
            }.getOrNull() ?: return@forEachIndexed

            val mPath = runCatching {
                val obj = JSONObject(resolveBody)
                if (obj.optBoolean("ok", false)) obj.optString("url") else null
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: return@forEachIndexed

            val mUrl = if (mPath.startsWith("http")) mPath else "$origin$mPath"
            val (_, mHtml) = getWithFinalUrl(client, mUrl, ua, finalWatchUrl) ?: return@forEachIndexed

            val directMedia = Regex("""https?://[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
                .find(mHtml)?.value
            if (!directMedia.isNullOrBlank()) {
                out.add(StreamCandidate(url = directMedia, label = "Shahid4u", referer = mUrl, isDirectStream = true))
            } else {
                val iframeSrc = Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(mHtml)?.groupValues?.getOrNull(1)
                if (!iframeSrc.isNullOrBlank() && iframeSrc.startsWith("http")) {
                    out.add(StreamCandidate(url = iframeSrc, label = "Shahid4u", referer = mUrl, isDirectStream = false))
                }
            }
        }
        return out.distinctBy { it.url }
    }

    fun fetchFromAnime4Up(
        ua: String,
        item: MediaItem,
        titleVariants: List<String>,
        season: Int,
        episode: Int
    ): List<StreamCandidate> {
        val client = newSessionClient()
        val base = "https://w1.anime4up.rest"

        var targetAnimeUrl: String? = null
        var animeFinalBase = base
        for (variant in titleVariants.take(3)) {
            val clean = variant.replace(Regex("[:\\-–—]"), " ").replace(Regex("\\s+"), " ").trim()
            if (clean.isBlank()) continue
            val enc = URLEncoder.encode(clean, StandardCharsets.UTF_8.toString())
            val (finalSearchUrl, html) = getWithFinalUrl(client, "$base/?s=$enc", ua, "$base/") ?: continue
            finalSearchUrl.toHttpUrlOrNull()?.let { animeFinalBase = "${it.scheme}://${it.host}" }

            val links = Regex("""href=["'](https?://[^"']*/anime/[^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(html)
                .map { it.groupValues[1] }
                .distinct()
                .toList()

            targetAnimeUrl = links.firstOrNull { href ->
                val decoded = java.net.URLDecoder.decode(href, "UTF-8")
                matchesWords(decoded, clean) && (season <= 1 || decoded.contains("$season") || decoded.contains("2nd"))
            } ?: links.firstOrNull { href ->
                matchesWords(java.net.URLDecoder.decode(href, "UTF-8"), clean)
            }
            if (targetAnimeUrl != null) break
        }

        val animeUrl = targetAnimeUrl ?: return emptyList()
        val (_, animeHtml) = getWithFinalUrl(client, animeUrl, ua, animeFinalBase) ?: return emptyList()

        val epPageUrl = if (item.mediaType == MediaType.MOVIE) {
            animeUrl
        } else {
            val epLinks = Regex("""href=["'](https?://[^"']*/episode/[^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(animeHtml)
                .map { it.groupValues[1] }
                .distinct()
                .toList()
            epLinks.firstOrNull { href ->
                val decoded = java.net.URLDecoder.decode(href, "UTF-8")
                Regex("""-(\d+)(?:-|\b|/|$)""").findAll(decoded).lastOrNull()?.groupValues?.getOrNull(1)?.toIntOrNull() == episode
            } ?: epLinks.getOrNull(episode - 1) ?: return emptyList()
        }

        val (finalEpUrl, epHtml) = getWithFinalUrl(client, epPageUrl, ua, animeUrl) ?: return emptyList()
        val epUri = finalEpUrl.toHttpUrlOrNull() ?: return emptyList()
        val origin = "${epUri.scheme}://${epUri.host}"
        val endpoint = "${finalEpUrl.substringBefore("?").trimEnd('/')}/?a4sl_media=1"

        val epId = Regex("""data-ep=["'](\d+)["']""").find(epHtml)?.groupValues?.getOrNull(1)
            ?: Regex("""episodeId\s*=\s*(\d+)""").find(epHtml)?.groupValues?.getOrNull(1)

        val watches = Regex("""data-watch=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(epHtml)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)
            .toList()

        val out = mutableListOf<StreamCandidate>()
        for (rawWatch in watches) {
            val playUrl = if (rawWatch.startsWith("http")) {
                rawWatch
            } else if (!epId.isNullOrBlank()) {
                val form = FormBody.Builder()
                    .add("ep", epId)
                    .add("kind", "watch")
                    .add("id", rawWatch)
                    .build()
                val req = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", ua)
                    .header("Origin", origin)
                    .header("Referer", finalEpUrl)
                    .header("Accept", "application/json")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(form)
                    .build()
                val body = runCatching {
                    client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
                }.getOrNull() ?: continue
                runCatching { JSONObject(body).optString("play") }.getOrNull()?.takeIf { it.startsWith("http") }
            } else null

            if (!playUrl.isNullOrBlank()) {
                out.add(StreamCandidate(url = playUrl, label = "Anime4Up", referer = finalEpUrl, isDirectStream = false))
            }
        }
        return out.distinctBy { it.url }
    }

    fun fetchFromWitAnime(
        ua: String,
        item: MediaItem,
        titleVariants: List<String>,
        season: Int,
        episode: Int
    ): List<StreamCandidate> {
        val client = newSessionClient()
        val noRedirectClient = client.newBuilder().followRedirects(false).build()
        val base = "https://witanime.site"

        var targetUrl: String? = null
        var finalBase = base
        for (variant in titleVariants.take(3)) {
            val clean = variant.replace(Regex("[:\\-–—]"), " ").replace(Regex("\\s+"), " ").trim()
            if (clean.isBlank()) continue
            val enc = URLEncoder.encode(clean, StandardCharsets.UTF_8.toString())
            val (finalSearchUrl, html) = getWithFinalUrl(client, "$base/search?q=$enc", ua, "$base/") ?: continue
            finalSearchUrl.toHttpUrlOrNull()?.let { finalBase = "${it.scheme}://${it.host}" }

            val links = Regex("""href=["']([^"']*(?:/anime/|/movie/)[^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(html)
                .map { m ->
                    val raw = m.groupValues[1]
                    if (raw.startsWith("http")) raw else "$finalBase/${raw.trimStart('/')}"
                }
                .distinct()
                .toList()

            targetUrl = links.firstOrNull { href ->
                val decoded = java.net.URLDecoder.decode(href, "UTF-8")
                matchesWords(decoded, clean) && (season <= 1 || decoded.contains("$season") || decoded.contains("2nd"))
            } ?: links.firstOrNull { href ->
                matchesWords(java.net.URLDecoder.decode(href, "UTF-8"), clean)
            }
            if (targetUrl != null) break
        }

        val animeUrl = targetUrl ?: return emptyList()
        val (_, animeHtml) = getWithFinalUrl(client, animeUrl, ua, "$finalBase/") ?: return emptyList()

        val epUrl = if (item.mediaType == MediaType.MOVIE || animeUrl.contains("/movie/")) {
            animeUrl
        } else {
            val epLinks = Regex("""href=["']([^"']*/episode/[^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(animeHtml)
                .map { m ->
                    val raw = m.groupValues[1]
                    if (raw.startsWith("http")) raw else "$finalBase/${raw.trimStart('/')}"
                }
                .distinct()
                .toList()
            epLinks.firstOrNull { href ->
                Regex("""-(\d+)/?$""").find(href)?.groupValues?.getOrNull(1)?.toIntOrNull() == episode
            } ?: epLinks.getOrNull(episode - 1) ?: return emptyList()
        }

        val (finalWatchUrl, watchHtml) = getWithFinalUrl(client, epUrl, ua, animeUrl) ?: return emptyList()
        val csrf = Regex("""name=['"]csrf-token['"]\s+content=['"]([^'"]+)['"]""").find(watchHtml)?.groupValues?.get(1)
            ?: Regex("""data-csrf=['"]([^'"]+)['"]""").find(watchHtml)?.groupValues?.get(1)
            ?: return emptyList()

        val sourcesUrlRaw = Regex("""sourcesUrl\s*:\s*['"]([^'"]+)['"]""")
            .find(watchHtml)?.groupValues?.get(1)?.replace("\\/", "/")?.trim()
            ?: "${finalWatchUrl.substringBefore('?').trimEnd('/')}/sources"
        val sourcesUrl = if (sourcesUrlRaw.startsWith("http")) sourcesUrlRaw else "$finalBase/${sourcesUrlRaw.trimStart('/')}"

        val emptyBody = ByteArray(0).toRequestBody(null)
        val sourcesReq = Request.Builder()
            .url(sourcesUrl)
            .post(emptyBody)
            .header("User-Agent", ua)
            .header("Accept", "application/json")
            .header("X-CSRF-TOKEN", csrf)
            .header("Origin", finalBase)
            .header("Referer", finalWatchUrl)
            .build()

        val sourcesStr = runCatching {
            client.newCall(sourcesReq).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull() ?: return emptyList()

        val tokens = mutableListOf<String>()
        runCatching {
            val root = JSONObject(sourcesStr)
            fun collect(obj: JSONObject?) {
                obj?.keys()?.forEach { q ->
                    val arr = obj.optJSONArray(q) ?: return@forEach
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.optString("token")?.takeIf { it.isNotBlank() }?.let { tokens.add(it) }
                    }
                }
            }
            collect(root.optJSONObject("players"))
            root.optJSONObject("versions")?.let { v ->
                v.keys().forEach { k -> collect(v.optJSONObject(k)?.optJSONObject("players")) }
            }
        }

        val out = mutableListOf<StreamCandidate>()
        for (tok in tokens.take(4)) {
            val encTok = URLEncoder.encode(tok, StandardCharsets.UTF_8.toString())
            val sReq = Request.Builder()
                .url("$finalBase/watch/stream-source/$encTok")
                .post(emptyBody)
                .header("User-Agent", ua)
                .header("Accept", "application/json")
                .header("X-CSRF-TOKEN", csrf)
                .header("Origin", finalBase)
                .header("Referer", finalWatchUrl)
                .build()
            var gatePath = "/watch/stream-gate/$encTok"
            val sBody = runCatching {
                client.newCall(sReq).execute().use { if (it.isSuccessful) it.body?.string() else null }
            }.getOrNull() ?: continue
            runCatching { JSONObject(sBody).optString("gateUrl") }.getOrNull()?.takeIf { it.isNotBlank() }?.let { gatePath = it }

            val gateUrl = if (gatePath.startsWith("http")) gatePath else "$finalBase/${gatePath.trimStart('/')}"
            val gReq = Request.Builder()
                .url(gateUrl)
                .get()
                .header("User-Agent", ua)
                .header("Referer", "$finalBase/")
                .build()
            val embedUrl = runCatching {
                noRedirectClient.newCall(gReq).execute().use { resp ->
                    resp.header("Location") ?: resp.header("location") ?: run {
                        val gb = resp.body?.string().orEmpty()
                        Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(gb)?.groupValues?.get(1)
                    }
                }
            }.getOrNull()
            if (!embedUrl.isNullOrBlank() && embedUrl.startsWith("http")) {
                out.add(StreamCandidate(url = embedUrl, label = "WitAnime", referer = finalWatchUrl, isDirectStream = false))
            }
        }
        return out.distinctBy { it.url }
    }
}
