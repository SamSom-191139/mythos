package com.mythos.app.data.api

import com.mythos.app.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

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
    val url: String = "",
    val lang: String = ""
)

/**
 * Fetches Arabic (.srt) subtitles from OpenSubtitles v3 (via TMDB external_ids -> IMDb ID)
 * without requiring any extra API key.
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

    suspend fun fetchArabicSubtitleUrl(
        tmdbId: Int,
        mediaType: MediaType,
        season: Int,
        episode: Int,
        tmdbApiKey: String
    ): String? = withContext(Dispatchers.IO) {
        if (tmdbId <= 0 || tmdbApiKey.isBlank()) return@withContext null

        val typePath = if (mediaType == MediaType.TV) "tv" else "movie"
        val extUrl = "https://api.themoviedb.org/3/$typePath/$tmdbId/external_ids?api_key=${tmdbApiKey.trim()}"
        val extBody = httpGet(extUrl) ?: return@withContext null
        val imdbId = runCatching { json.decodeFromString<TmdbExternalIds>(extBody).imdbId }
            .getOrNull()
            ?.takeIf { it.startsWith("tt") }
            ?: return@withContext null

        val subEndpoint = if (mediaType == MediaType.TV) {
            "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:$season:$episode.json"
        } else {
            "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
        }

        val subBody = httpGet(subEndpoint) ?: return@withContext null
        val subs = runCatching { json.decodeFromString<OpenSubtitlesResponse>(subBody).subtitles }
            .getOrDefault(emptyList())

        subs.firstOrNull {
            it.url.startsWith("http") &&
                (it.lang.equals("ara", ignoreCase = true) || it.lang.equals("ar", ignoreCase = true))
        }?.url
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
