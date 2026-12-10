package com.mythos.app.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Client for CinePro Core (OMSS-compliant streaming backend: https://github.com/cinepro-org/core).
 *
 * Standard OMSS v1 endpoints:
 * - GET /v1/movies/{tmdbId}?platform=web
 * - GET /v1/tv/{tmdbId}/seasons/{season}/episodes/{episode}?platform=web
 */
class CineProApiService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    suspend fun checkHealth(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = normalizeBaseUrl(baseUrl)
            val request = Request.Builder()
                .url("$normalized/v1")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    "Connected (HTTP ${response.code})"
                } else {
                    // Fallback to root health check
                    val rootReq = Request.Builder().url("$normalized/").get().build()
                    client.newCall(rootReq).execute().use { rootResp ->
                        if (rootResp.isSuccessful) {
                            "Connected (HTTP ${rootResp.code})"
                        } else {
                            error("Server returned HTTP ${rootResp.code}")
                        }
                    }
                }
            }
        }
    }

    suspend fun getMovieSources(
        baseUrl: String,
        tmdbId: Int
    ): Result<OmssSourceResponse> = withContext(Dispatchers.IO) {
        val normalized = normalizeBaseUrl(baseUrl)
        fetchSources("$normalized/v1/movies/$tmdbId?platform=web")
    }

    suspend fun getTvSources(
        baseUrl: String,
        tmdbId: Int,
        season: Int,
        episode: Int
    ): Result<OmssSourceResponse> = withContext(Dispatchers.IO) {
        val normalized = normalizeBaseUrl(baseUrl)
        fetchSources("$normalized/v1/tv/$tmdbId/seasons/$season/episodes/$episode?platform=web")
    }

    private fun fetchSources(url: String): Result<OmssSourceResponse> = runCatching {
        val request = Request.Builder()
            .url(url)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("CinePro Core error HTTP ${response.code}: ${body.take(120)}")
            }
            json.decodeFromString<OmssSourceResponse>(body)
        }
    }

    private fun normalizeBaseUrl(raw: String): String {
        return raw.trim().trimEnd('/')
    }
}
