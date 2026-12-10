package com.mythos.app.data.api

import android.content.Context
import android.net.Uri
import com.mythos.app.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ArabicSubtitleOption(
    val id: String,
    val url: String,
    val label: String,
    val isWebRelease: Boolean,
    val fps: Float = 0f,
    val isVtt: Boolean = false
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

    suspend fun fetchArabicSubtitles(
        tmdbId: Int,
        mediaType: MediaType,
        season: Int,
        episode: Int,
        tmdbApiKey: String,
        wyzieApiKey: String = ""
    ): List<ArabicSubtitleOption> = coroutineScope {
        if (tmdbId <= 0) return@coroutineScope emptyList()

        val wyzieDeferred = async(Dispatchers.IO) {
            if (wyzieApiKey.isBlank()) return@async emptyList()
            val url = if (mediaType == MediaType.TV) {
                "https://sub.wyzie.ru/search?id=$tmdbId&season=$season&episode=$episode&language=ar&key=${wyzieApiKey.trim()}"
            } else {
                "https://sub.wyzie.ru/search?id=$tmdbId&language=ar&key=${wyzieApiKey.trim()}"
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

        val combined = wyzieDeferred.await() + openSubsDeferred.await()
        combined.distinctBy { it.url }.sortedByDescending { it.isWebRelease }
    }

    suspend fun downloadAndSyncSrt(
        context: Context,
        subtitleUrl: String,
        subtitleFps: Float,
        videoFps: Float,
        offsetMs: Long,
        isVtt: Boolean = false
    ): Uri? = withContext(Dispatchers.IO) {
        val rawText = httpGet(subtitleUrl)?.removePrefix("\uFEFF") ?: return@withContext null
        val scale = if (subtitleFps > 1f && videoFps > 1f && kotlin.math.abs(subtitleFps - videoFps) > 0.2f) {
            (subtitleFps / videoFps).toDouble()
        } else {
            1.0
        }
        val synced = if (offsetMs == 0L && scale == 1.0) {
            rawText
        } else {
            transformTimestamps(rawText, scale, offsetMs, isVtt)
        }
        val ext = if (isVtt) "vtt" else "srt"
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

    private fun httpGet(url: String): String? {
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }
}
