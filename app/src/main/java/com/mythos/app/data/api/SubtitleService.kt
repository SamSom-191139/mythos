package com.mythos.app.data.api

import android.content.Context
import android.net.Uri
import com.mythos.app.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class ArabicSubtitleOption(
    val id: String,
    val url: String,
    val label: String,
    val isWebRelease: Boolean,
    val fps: Float = 0f,
    val isVtt: Boolean = false,
    val isTranslatedFromEn: Boolean = false
)

@Serializable
private data class TmdbExternalIds(
    @SerialName("imdb_id") val imdbId: String? = null
)

@Serializable
private data class OpenSubtitlesResponse(
    val subtitles: List<OpenSubtitleEntry> = emptyList()
)

@Serializable
private data class OpenSubtitleEntry(
    val id: String = "",
    val url: String = "",
    val lang: String = "",
    val movieReleaseName: String = "",
    val subtitleFileName: String = "",
    val fpsMilli: Int = 0
)

@Serializable
private data class WyzieSubtitleEntry(
    val id: String = "",
    val url: String = "",
    val display: String = "",
    val format: String = "srt",
    val release: String = ""
)

/**
 * Fetches Arabic (.srt / .vtt) subtitles from Wyzie (when API key is configured)
 * and OpenSubtitles v3, prioritizes WEB-DL/WEBRip releases, and supports
 * automatic FPS scaling + manual timestamp offset.
 */
class SubtitleService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val subtitleCache = ConcurrentHashMap<String, String>()
    private val translator = SubtitleTranslator()

    /**
     * Fetches English subtitles when no Arabic subtitles exist, so they can be
     * translated to Arabic on the fly while preserving exact timestamps.
     */
    suspend fun fetchEnglishSubtitleFallback(
        tmdbId: Int,
        mediaType: MediaType,
        season: Int,
        episode: Int,
        tmdbApiKey: String,
        subdlApiKey: String = "",
        title: String = ""
    ): List<ArabicSubtitleOption> = coroutineScope {
        if (tmdbId <= 0) return@coroutineScope emptyList()

        val osV3En = async(Dispatchers.IO) {
            if (tmdbApiKey.isBlank()) return@async emptyList()
            val typePath = if (mediaType == MediaType.TV) "tv" else "movie"
            val extUrl = "https://api.themoviedb.org/3/$typePath/$tmdbId/external_ids?api_key=${tmdbApiKey.trim()}"
            val extBody = httpGet(extUrl) ?: return@async emptyList()
            val imdbId = runCatching { json.decodeFromString<TmdbExternalIds>(extBody).imdbId }
                .getOrNull()?.takeIf { it.startsWith("tt") } ?: return@async emptyList()
            val subEndpoint = if (mediaType == MediaType.TV) {
                "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:$season:$episode.json"
            } else {
                "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
            }
            val subBody = httpGet(subEndpoint) ?: return@async emptyList()
            val subs = runCatching { json.decodeFromString<OpenSubtitlesResponse>(subBody).subtitles }
                .getOrDefault(emptyList())
            subs.filter {
                it.url.startsWith("http") &&
                    (it.lang.equals("eng", ignoreCase = true) || it.lang.equals("en", ignoreCase = true))
            }.take(3).map { entry ->
                val rawName = entry.movieReleaseName.ifBlank { entry.subtitleFileName }.ifBlank { "English" }
                val lower = rawName.lowercase()
                val isWeb = lower.contains("web") || lower.contains("nf") ||
                    lower.contains("amzn") || lower.contains("dsnp")
                ArabicSubtitleOption(
                    id = "en_${entry.id.ifBlank { entry.url }}",
                    url = entry.url,
                    label = "AR (AI) • ${rawName.take(28)}",
                    isWebRelease = isWeb,
                    fps = if (entry.fpsMilli > 0) entry.fpsMilli / 1000f else 0f,
                    isTranslatedFromEn = true
                )
            }
        }

        val subdlEn = async(Dispatchers.IO) {
            if (subdlApiKey.isBlank()) return@async emptyList()
            val typeStr = if (mediaType == MediaType.TV) "tv" else "movie"
            val base = "https://api.subdl.com/api/v1/subtitles?api_key=${subdlApiKey.trim()}&type=$typeStr&languages=EN"
            val queryUrl = if (mediaType == MediaType.TV) {
                "$base&tmdb_id=$tmdbId&season_number=$season&episode_number=$episode"
            } else {
                "$base&tmdb_id=$tmdbId"
            }
            val body = httpGet(queryUrl) ?: return@async emptyList()
            val out = mutableListOf<ArabicSubtitleOption>()
            runCatching {
                val arr = JSONObject(body).optJSONArray("subtitles") ?: return@runCatching
                for (i in 0 until minOf(2, arr.length())) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawPath = obj.optString("url").trim()
                    if (rawPath.isBlank()) continue
                    val fullUrl = if (rawPath.startsWith("http")) rawPath else "https://dl.subdl.com$rawPath"
                    val rel = obj.optString("release_name").ifBlank { obj.optString("name") }.ifBlank { "SubDL EN" }
                    val low = rel.lowercase()
                    val isWeb = low.contains("web") || low.contains("nf") || low.contains("amzn")
                    out.add(
                        ArabicSubtitleOption(
                            id = "en_subdl_${fullUrl.hashCode()}",
                            url = fullUrl,
                            label = "AR (AI) • ${rel.take(28)}",
                            isWebRelease = isWeb,
                            isTranslatedFromEn = true
                        )
                    )
                }
            }
            out
        }

        (osV3En.await() + subdlEn.await())
            .distinctBy { it.url }
            .sortedByDescending { it.isWebRelease }
            .take(3)
    }

    suspend fun fetchArabicSubtitles(
        tmdbId: Int,
        mediaType: MediaType,
        season: Int,
        episode: Int,
        tmdbApiKey: String,
        wyzieApiKey: String = "",
        subdlApiKey: String = "",
        openSubtitlesApiKey: String = "",
        title: String = ""
    ): List<ArabicSubtitleOption> = coroutineScope {
        if (tmdbId <= 0) return@coroutineScope emptyList()

        val wyzieDeferred = async(Dispatchers.IO) {
            if (wyzieApiKey.isBlank()) return@async emptyList()
            val url = if (mediaType == MediaType.TV) {
                "https://sub.wyzie.io/search?id=$tmdbId&season=$season&episode=$episode&language=ar&key=${wyzieApiKey.trim()}"
            } else {
                "https://sub.wyzie.io/search?id=$tmdbId&language=ar&key=${wyzieApiKey.trim()}"
            }
            val body = httpGet(url) ?: return@async emptyList()
            val entries = runCatching { json.decodeFromString<List<WyzieSubtitleEntry>>(body) }
                .getOrDefault(emptyList())
            entries.filter { it.url.startsWith("http") }.map { entry ->
                val rawName = entry.release.ifBlank { entry.display }.ifBlank { "Wyzie Arabic" }
                val lower = rawName.lowercase()
                val isWeb = lower.contains("web") || lower.contains("nf") ||
                    lower.contains("amzn") || lower.contains("dsnp")
                ArabicSubtitleOption(
                    id = "wyzie_${entry.id.ifBlank { entry.url }}",
                    url = entry.url,
                    label = "Wyzie • ${rawName.take(32)}",
                    isWebRelease = isWeb,
                    isVtt = entry.format.equals("vtt", ignoreCase = true) ||
                        entry.url.lowercase().contains(".vtt")
                )
            }
        }

        val openSubsDeferred = async(Dispatchers.IO) {
            if (tmdbApiKey.isBlank()) return@async emptyList()
            val typePath = if (mediaType == MediaType.TV) "tv" else "movie"
            val extUrl = "https://api.themoviedb.org/3/$typePath/$tmdbId/external_ids?api_key=${tmdbApiKey.trim()}"
            val extBody = httpGet(extUrl) ?: return@async emptyList()
            val imdbId = runCatching { json.decodeFromString<TmdbExternalIds>(extBody).imdbId }
                .getOrNull()
                ?.takeIf { it.startsWith("tt") }
                ?: return@async emptyList()

            val subEndpoint = if (mediaType == MediaType.TV) {
                "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:$season:$episode.json"
            } else {
                "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
            }

            val subBody = httpGet(subEndpoint) ?: return@async emptyList()
            val subs = runCatching { json.decodeFromString<OpenSubtitlesResponse>(subBody).subtitles }
                .getOrDefault(emptyList())

            subs.filter {
                it.url.startsWith("http") &&
                    (it.lang.equals("ara", ignoreCase = true) || it.lang.equals("ar", ignoreCase = true))
            }.map { entry ->
                val rawName = entry.movieReleaseName.ifBlank { entry.subtitleFileName }.ifBlank { "Arabic" }
                val lower = rawName.lowercase()
                val isWeb = lower.contains("web") || lower.contains("nf") ||
                    lower.contains("amzn") || lower.contains("dsnp") || lower.contains("hmax")
                ArabicSubtitleOption(
                    id = entry.id.ifBlank { entry.url },
                    url = entry.url,
                    label = rawName.take(40),
                    isWebRelease = isWeb,
                    fps = if (entry.fpsMilli > 0) entry.fpsMilli / 1000f else 0f
                )
            }
        }

        val subdlDeferred = async(Dispatchers.IO) {
            if (subdlApiKey.isBlank()) return@async emptyList()
            val typeStr = if (mediaType == MediaType.TV) "tv" else "movie"
            fun querySubdl(queryUrl: String): List<ArabicSubtitleOption> {
                val body = httpGet(queryUrl) ?: return emptyList()
                val out = mutableListOf<ArabicSubtitleOption>()
                runCatching {
                    val arr = JSONObject(body).optJSONArray("subtitles") ?: return@runCatching
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rawPath = obj.optString("url").trim()
                        if (rawPath.isBlank()) continue
                        val fullUrl = if (rawPath.startsWith("http")) rawPath else "https://dl.subdl.com$rawPath"
                        val rel = obj.optString("release_name").ifBlank { obj.optString("name") }.ifBlank { "SubDL Arabic" }
                        val low = rel.lowercase()
                        val isWeb = low.contains("web") || low.contains("nf") || low.contains("amzn") || low.contains("dsnp")
                        out.add(
                            ArabicSubtitleOption(
                                id = "subdl_${fullUrl.hashCode()}",
                                url = fullUrl,
                                label = "SubDL • ${rel.take(32)}",
                                isWebRelease = isWeb
                            )
                        )
                    }
                }
                return out
            }

            val base = "https://api.subdl.com/api/v1/subtitles?api_key=${subdlApiKey.trim()}&type=$typeStr&languages=AR"
            val exactUrl = if (mediaType == MediaType.TV) {
                "$base&tmdb_id=$tmdbId&season_number=$season&episode_number=$episode"
            } else {
                "$base&tmdb_id=$tmdbId"
            }
            val exact = querySubdl(exactUrl)
            if (exact.isNotEmpty()) return@async exact

            if (mediaType == MediaType.TV) {
                val seasonPack = querySubdl("$base&tmdb_id=$tmdbId&season_number=$season")
                if (seasonPack.isNotEmpty()) return@async seasonPack
            }

            val cleanName = title.replace(Regex("\\s+(?:S\\d+E\\d+.*|•.*)$"), "").trim()
            if (cleanName.isNotBlank()) {
                val enc = java.net.URLEncoder.encode(cleanName, "UTF-8")
                return@async querySubdl("$base&film_name=$enc")
            }
            emptyList()
        }

        val osComDeferred = async(Dispatchers.IO) {
            if (openSubtitlesApiKey.isBlank()) return@async emptyList()
            val headers = mapOf(
                "Api-Key" to openSubtitlesApiKey.trim(),
                "User-Agent" to "Mythos v1.0",
                "Accept" to "application/json"
            )
            val type = if (mediaType == MediaType.TV) "episode" else "movie"
            val baseUrl = "https://api.opensubtitles.com/api/v1/subtitles".toHttpUrl()
            suspend fun search(queryByTitle: Boolean): List<ArabicSubtitleOption> {
                val url = baseUrl.newBuilder()
                    .addQueryParameter("languages", "ar")
                    .addQueryParameter("type", type)
                    .apply {
                        val cleanTitle = title.replace(Regex("\\s+(?:S\\d+E\\d+.*|•.*)$"), "").trim()
                        if (queryByTitle) addQueryParameter("query", cleanTitle)
                        else addQueryParameter("tmdb_id", tmdbId.toString())
                        if (mediaType == MediaType.TV) {
                            addQueryParameter("season_number", season.toString())
                            addQueryParameter("episode_number", episode.toString())
                        }
                    }
                    .build()
                val body = httpGetWithHeaders(url.toString(), headers) ?: return emptyList()
                val out = mutableListOf<ArabicSubtitleOption>()
                runCatching {
                    val arr = JSONObject(body).optJSONArray("data") ?: return@runCatching
                    for (i in 0 until arr.length()) {
                        val attr = arr.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                        val language = attr.optString("language")
                        if (language.isNotBlank() && !language.equals("ar", true) && !language.equals("ara", true)) continue
                        val files = attr.optJSONArray("files") ?: continue
                        val file = files.optJSONObject(0) ?: continue
                        val fileId = file.optLong("file_id", 0L)
                        if (fileId <= 0L) continue
                        val rel = attr.optString("release").ifBlank {
                            file.optString("file_name")
                        }.ifBlank { "Arabic subtitle" }
                        val lower = rel.lowercase()
                        val webRelease = lower.contains("web") || lower.contains("nf") ||
                            lower.contains("amzn") || lower.contains("dsnp")
                        out += ArabicSubtitleOption(
                            id = "oscom_$fileId",
                            url = "oscom:$fileId",
                            label = "OpenSubtitles • ${rel.take(32)}",
                            isWebRelease = webRelease,
                            fps = attr.optDouble("fps", 0.0).toFloat()
                        )
                    }
                }
                return out
            }
            val byTmdb = search(queryByTitle = false)
            if (byTmdb.isNotEmpty() || title.isBlank()) byTmdb else search(queryByTitle = true)
        }

        val wyzieTop = wyzieDeferred.await().sortedByDescending { subtitleQualityScore(it) }.take(6)
        val subdlTop = subdlDeferred.await().sortedByDescending { subtitleQualityScore(it) }.take(6)
        val osComTop = osComDeferred.await().sortedByDescending { subtitleQualityScore(it) }.take(6)
        val openSubsTop = openSubsDeferred.await().sortedByDescending { subtitleQualityScore(it) }.take(6)
        val combined = subdlTop + osComTop + wyzieTop + openSubsTop
        combined.distinctBy { it.url }.sortedByDescending { subtitleQualityScore(it) }
    }

    private fun subtitleQualityScore(opt: ArabicSubtitleOption): Int {
        val low = opt.label.lowercase()
        var score = 0
        if (opt.isWebRelease || low.contains("web-dl") || low.contains("webdl") ||
            low.contains("webrip") || low.contains("crunchyroll") || low.contains("netflix") ||
            low.contains("nf") || low.contains("amzn") || low.contains("dsnp")
        ) score += 50
        if (low.contains("bluray") || low.contains("bdrip") || low.contains("1080p") || low.contains("720p")) score += 25
        when {
            opt.id.startsWith("oscom_") -> score += 15
            opt.id.startsWith("subdl_") -> score += 12
            opt.id.startsWith("wyzie_") -> score += 10
            else -> score += 8
        }
        if (low.contains("cam") || low.contains("telesync") || low.contains("hdts") ||
            low.contains("hdcam") || low.contains("screener") || Regex("\\bts\\b").containsMatchIn(low)
        ) score -= 40
        if (low.contains("machine") || low.contains("auto-trans")) score -= 20
        return score
    }

    /**
     * Pre-validates direct subtitle URLs in parallel, caching extracted text and
     * filtering out empty/corrupted archives before displaying them in the picker.
     */
    suspend fun filterValidSubtitles(
        options: List<ArabicSubtitleOption>,
        episode: Int = 0,
        openSubtitlesApiKey: String = ""
    ): List<ArabicSubtitleOption> = coroutineScope {
        options.take(24).map { opt ->
            async(Dispatchers.IO) {
                val cacheKey = "${opt.url}|$episode"
                val cached = subtitleCache[cacheKey]
                if (cached != null) return@async opt
                val text = withTimeoutOrNull(8_000L) {
                    val resolvedUrl = if (opt.url.startsWith("oscom:")) {
                        val fileId = opt.url.removePrefix("oscom:").toLongOrNull() ?: return@withTimeoutOrNull null
                        resolveOpenSubtitlesComLink(fileId, openSubtitlesApiKey) ?: return@withTimeoutOrNull null
                    } else {
                        opt.url
                    }
                    val bytes = httpGetBytes(resolvedUrl) ?: return@withTimeoutOrNull null
                    extractSubtitleText(bytes, episode)?.removePrefix("\uFEFF")?.trim()
                }
                if (!text.isNullOrBlank() && Regex("-->").findAll(text).count() >= 2) {
                    subtitleCache[cacheKey] = text
                    opt
                } else {
                    null
                }
            }
        }.awaitAll().filterNotNull()
    }

    suspend fun translateTextDirect(
        englishSubtitleText: String,
        geminiApiKey: String = ""
    ): String? = translator.translateToArabicSrt(englishSubtitleText, geminiApiKey)

    fun cachePreExtracted(key: String, text: String) {
        subtitleCache[key] = text
    }

    suspend fun downloadAndSyncSrt(
        context: Context,
        subtitleUrl: String,
        subtitleFps: Float,
        videoFps: Float,
        offsetMs: Long,
        isVtt: Boolean = false,
        openSubtitlesApiKey: String = "",
        episode: Int = 0,
        geminiApiKey: String = "",
        translateFromEn: Boolean = false
    ): Uri? = withContext(Dispatchers.IO) {
        val cacheKey = if (translateFromEn) {
            "$subtitleUrl|$episode|ar_trans|${geminiApiKey.hashCode()}"
        } else {
            "$subtitleUrl|$episode"
        }
        val rawText = subtitleCache[cacheKey] ?: run {
            val baseKey = "$subtitleUrl|$episode"
            val baseExtracted = subtitleCache[baseKey] ?: run {
                if (subtitleUrl.startsWith("hls_en:")) return@withContext null
                val resolvedUrl = if (subtitleUrl.startsWith("oscom:")) {
                    val fileId = subtitleUrl.removePrefix("oscom:").toLongOrNull() ?: return@withContext null
                    resolveOpenSubtitlesComLink(fileId, openSubtitlesApiKey) ?: return@withContext null
                } else {
                    subtitleUrl
                }
                val rawBytes = httpGetBytes(resolvedUrl) ?: return@withContext null
                val extracted = extractSubtitleText(rawBytes, episode)?.removePrefix("\uFEFF")?.trim()
                    ?.takeIf { it.contains("-->") } ?: return@withContext null
                subtitleCache[baseKey] = extracted
                extracted
            }
            if (translateFromEn) {
                val translated = translator.translateToArabicSrt(baseExtracted, geminiApiKey)
                    ?: return@withContext null
                subtitleCache[cacheKey] = translated
                translated
            } else {
                baseExtracted
            }
        }
        val effectiveVtt = isVtt && !translateFromEn
        val scale = if (subtitleFps > 1f && videoFps > 1f && kotlin.math.abs(subtitleFps - videoFps) > 0.2f) {
            (subtitleFps / videoFps).toDouble()
        } else {
            1.0
        }
        val synced = if (offsetMs == 0L && scale == 1.0) {
            rawText
        } else {
            transformTimestamps(rawText, scale, offsetMs, effectiveVtt)
        }
        val ext = if (effectiveVtt) "vtt" else "srt"
        val outFile = File(context.cacheDir, "mythos_ar_${subtitleUrl.hashCode()}_${offsetMs}_${(scale * 1000).toInt()}.$ext")
        outFile.writeText(synced, Charsets.UTF_8)
        Uri.fromFile(outFile)
    }

    private fun transformTimestamps(text: String, scale: Double, offsetMs: Long, isVtt: Boolean): String {
        val tsRegex = Regex("""(\d{2}):(\d{2}):(\d{2})[,.](\d{3})""")
        val sep = if (isVtt) '.' else ','
        return tsRegex.replace(text) { match ->
            val h = match.groupValues[1].toLong()
            val m = match.groupValues[2].toLong()
            val s = match.groupValues[3].toLong()
            val ms = match.groupValues[4].toLong()
            val rawMs = ((h * 3600L) + (m * 60L) + s) * 1000L + ms
            val totalMs = ((rawMs * scale).toLong() + offsetMs).coerceAtLeast(0L)
            val nh = totalMs / 3_600_000L
            val nm = (totalMs % 3_600_000L) / 60_000L
            val ns = (totalMs % 60_000L) / 1000L
            val nms = totalMs % 1000L
            String.format(Locale.US, "%02d:%02d:%02d%c%03d", nh, nm, ns, sep, nms)
        }
    }

    private fun resolveOpenSubtitlesComLink(fileId: Long, apiKey: String): String? {
        if (apiKey.isBlank()) return null
        return runCatching {
            val body = JSONObject().put("file_id", fileId).toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("https://api.opensubtitles.com/api/v1/download")
                .header("Api-Key", apiKey.trim())
                .header("User-Agent", "Mythos v1.0")
                .header("Accept", "application/json")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val jsonStr = resp.body?.string().orEmpty()
                JSONObject(jsonStr).optString("link").takeIf { it.startsWith("http") }
            }
        }.getOrNull()
    }

    private fun extractSubtitleText(bytes: ByteArray, episode: Int = 0): String? {
        val raw = if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            runCatching {
                ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                    var bestScore = -1
                    var bestText: String? = null
                    val epPadded = episode.toString().padStart(2, '0')
                    val epMatchRegex = if (episode > 0) {
                        Regex("""(?:e|ep|episode|s\d+e|[-_\s.])0*$episode(?:\D|$)""", RegexOption.IGNORE_CASE)
                    } else null

                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (entry.isDirectory) continue
                        val name = entry.name.lowercase()
                        val extScore = when {
                            name.endsWith(".srt") -> 100
                            name.endsWith(".vtt") -> 90
                            name.endsWith(".ass") || name.endsWith(".ssa") -> 60
                            name.endsWith(".sub") || name.endsWith(".txt") -> 20
                            else -> -1
                        }
                        if (extScore < 0) continue
                        val text = decodeSubtitleBytes(zis.readBytes()).trim()
                        if (text.isBlank()) continue
                        var score = extScore
                        if (epMatchRegex != null && (epMatchRegex.containsMatchIn(name) || name.contains("e$epPadded"))) {
                            score += 50
                        }
                        if (score > bestScore) {
                            bestScore = score
                            bestText = text
                        }
                    }
                    bestText
                }
            }.getOrNull()
        } else {
            decodeSubtitleBytes(bytes)
        } ?: return null

        return if (raw.contains("[Script Info]", ignoreCase = true) || raw.contains("Dialogue:", ignoreCase = true)) {
            convertAssToSrt(raw)
        } else {
            raw
        }
    }

    private fun decodeSubtitleBytes(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16BE)
            }
        }
        val cleanBytes = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            bytes.copyOfRange(3, bytes.size)
        } else {
            bytes
        }
        val strictUtf8 = runCatching {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(cleanBytes)).toString()
        }.getOrNull()
        if (strictUtf8 != null) return strictUtf8

        return runCatching {
            cleanBytes.toString(Charset.forName("windows-1256"))
        }.getOrElse {
            cleanBytes.toString(Charsets.UTF_8)
        }
    }

    private fun convertAssToSrt(assText: String): String {
        val out = StringBuilder()
        var idx = 1
        val assTs = Regex("""(\d+):(\d{2}):(\d{2})\.(\d{2})""")
        fun toSrtTime(raw: String): String {
            val m = assTs.find(raw.trim()) ?: return "00:00:00,000"
            val h = m.groupValues[1].padStart(2, '0')
            val min = m.groupValues[2]
            val sec = m.groupValues[3]
            val ms = (m.groupValues[4].toIntOrNull()?.times(10) ?: 0).toString().padStart(3, '0')
            return "$h:$min:$sec,$ms"
        }

        for (line in assText.lineSequence()) {
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val parts = line.substringAfter(":").split(",", limit = 10)
            if (parts.size < 10) continue
            val start = toSrtTime(parts[1])
            val end = toSrtTime(parts[2])
            val text = parts[9]
                .replace(Regex("""\{[^}]*\}"""), "")
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .trim()
            if (text.isBlank()) continue
            out.append(idx++).append('\n')
            out.append(start).append(" --> ").append(end).append('\n')
            out.append(text).append("\n\n")
        }
        return out.toString()
    }

    private fun httpGetBytes(url: String): ByteArray? {
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.bytes() else null
            }
        }.getOrNull()
    }

    private fun httpGetWithHeaders(url: String, headers: Map<String, String>): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private fun httpGet(url: String): String? {
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }
}
