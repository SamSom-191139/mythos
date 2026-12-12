package com.mythos.app.data.api

import com.mythos.app.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AudioSubtitleJobState(
    val jobId: String,
    val status: String, // "queued", "running", "completed", "failed"
    val progress: Int = 0,
    val stage: String = "",
    val error: String? = null,
    val arSrtUrl: String? = null,
    val arVttUrl: String? = null,
    val enSrtUrl: String? = null,
    val enVttUrl: String? = null
) {
    val isTerminal: Boolean
        get() = status == "completed" || status == "failed"
}

object AudioSubtitleWorkerClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun normalizeBaseUrl(workerUrl: String): String =
        workerUrl.trim().trimEnd('/')

    private fun resolveUrl(baseUrl: String, maybeRelative: String?): String? {
        if (maybeRelative.isNullOrBlank()) return null
        return if (maybeRelative.startsWith("http://") || maybeRelative.startsWith("https://")) {
            maybeRelative
        } else {
            val path = if (maybeRelative.startsWith("/")) maybeRelative else "/$maybeRelative"
            "$baseUrl$path"
        }
    }

    private fun parseJobState(baseUrl: String, body: String): AudioSubtitleJobState {
        val obj = JSONObject(body)
        return AudioSubtitleJobState(
            jobId = obj.optString("job_id"),
            status = obj.optString("status", "queued"),
            progress = obj.optInt("progress", 0),
            stage = obj.optString("stage", ""),
            error = obj.optString("error").takeIf { it.isNotBlank() && it != "null" },
            arSrtUrl = resolveUrl(baseUrl, obj.optString("ar_srt_url").takeIf { it.isNotBlank() && it != "null" }),
            arVttUrl = resolveUrl(baseUrl, obj.optString("ar_vtt_url").takeIf { it.isNotBlank() && it != "null" }),
            enSrtUrl = resolveUrl(baseUrl, obj.optString("en_srt_url").takeIf { it.isNotBlank() && it != "null" }),
            enVttUrl = resolveUrl(baseUrl, obj.optString("en_vtt_url").takeIf { it.isNotBlank() && it != "null" })
        )
    }

    suspend fun enqueueJob(
        workerUrl: String,
        streamUrl: String,
        referer: String?,
        tmdbId: Int,
        mediaType: MediaType,
        season: Int?,
        episode: Int?,
        geminiApiKey: String
    ): Result<AudioSubtitleJobState> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(workerUrl)
            require(baseUrl.isNotBlank()) { "Audio Subtitle Worker URL is not configured." }

            val payload = JSONObject().apply {
                put("stream_url", streamUrl)
                if (!referer.isNullOrBlank()) put("referer", referer)
                put("tmdb_id", tmdbId)
                put("media_type", if (mediaType == MediaType.TV) "tv" else "movie")
                if (season != null) put("season", season)
                if (episode != null) put("episode", episode)
                if (geminiApiKey.isNotBlank()) put("gemini_api_key", geminiApiKey)
            }

            val request = Request.Builder()
                .url("$baseUrl/api/subtitles/jobs")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Worker error ${resp.code}: ${text.take(200)}")
                }
                parseJobState(baseUrl, text)
            }
        }
    }

    suspend fun getJobStatus(
        workerUrl: String,
        jobId: String
    ): Result<AudioSubtitleJobState> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(workerUrl)
            val request = Request.Builder()
                .url("$baseUrl/api/subtitles/jobs/$jobId")
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Worker status error ${resp.code}: ${text.take(200)}")
                }
                parseJobState(baseUrl, text)
            }
        }
    }

    suspend fun retryJob(
        workerUrl: String,
        jobId: String
    ): Result<AudioSubtitleJobState> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(workerUrl)
            val request = Request.Builder()
                .url("$baseUrl/api/subtitles/jobs/$jobId/retry")
                .post("{}".toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Worker retry error ${resp.code}: ${text.take(200)}")
                }
                parseJobState(baseUrl, text)
            }
        }
    }
}
