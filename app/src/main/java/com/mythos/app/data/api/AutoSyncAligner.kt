package com.mythos.app.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToLong

data class CueInterval(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

sealed interface AutoSyncResult {
    data class Aligned(val offsetMs: Long, val matchedCues: Int) : AutoSyncResult
    data object NoReferenceTrack : AutoSyncResult
    data object LowConfidence : AutoSyncResult
}

data class BestSubtitleMatch(
    val index: Int,
    val offsetMs: Long,
    val matchedCues: Int
)

/**
 * Aligns an external Arabic subtitle track against an embedded reference subtitle track
 * (such as HLS `#EXT-X-MEDIA:TYPE=SUBTITLES` WebVTT tracks) using cue duration and
 * cadence matching with zero audio decoding.
 */
class AutoSyncAligner {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun findBestMatchingSubtitle(
        streamUrl: String,
        referer: String,
        options: List<ArabicSubtitleOption>,
        downloadText: suspend (ArabicSubtitleOption) -> String?
    ): BestSubtitleMatch? = withContext(Dispatchers.IO) {
        if (options.isEmpty()) return@withContext null
        val refCues = fetchHlsReferenceCues(streamUrl, referer)
        if (refCues.isEmpty()) return@withContext null

        var best: BestSubtitleMatch? = null
        for ((idx, opt) in options.take(4).withIndex()) {
            val txt = downloadText(opt) ?: continue
            val cues = parseCueIntervals(txt)
            val res = computeOptimalOffset(refCues, cues)
            if (res is AutoSyncResult.Aligned) {
                val candidate = BestSubtitleMatch(idx, res.offsetMs, res.matchedCues)
                if (best == null ||
                    candidate.matchedCues > best.matchedCues ||
                    (candidate.matchedCues == best.matchedCues && abs(candidate.offsetMs) < abs(best.offsetMs))
                ) {
                    best = candidate
                }
            }
        }
        best
    }

    suspend fun alignWithStreamReference(
        streamUrl: String,
        referer: String,
        targetSubtitleText: String
    ): AutoSyncResult = withContext(Dispatchers.IO) {
        val targetCues = parseCueIntervals(targetSubtitleText)
        if (targetCues.size < 5) return@withContext AutoSyncResult.LowConfidence

        val refCues = fetchHlsReferenceCues(streamUrl, referer)
        if (refCues.isEmpty()) return@withContext AutoSyncResult.NoReferenceTrack

        computeOptimalOffset(refCues, targetCues)
    }

    suspend fun fetchFullHlsEnglishSubtitleText(
        streamUrl: String,
        referer: String
    ): String? = withContext(Dispatchers.IO) {
        val lower = streamUrl.lowercase()
        if (!lower.contains(".m3u8") && !lower.contains("/playlist/")) return@withContext null

        val masterText = httpGet(streamUrl, referer) ?: return@withContext null
        val subPlaylistUrl = extractHlsSubtitleUri(masterText, streamUrl, preferEnglishOnly = true)
            ?: return@withContext null
        val subPlaylistText = httpGet(subPlaylistUrl, referer) ?: return@withContext null
        if (subPlaylistText.trimStart().startsWith("WEBVTT")) {
            return@withContext subPlaylistText
        }

        val segUrls = subPlaylistText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { resolveUrl(subPlaylistUrl, it) }
            .toList()
        if (segUrls.isEmpty()) return@withContext null

        val sb = StringBuilder()
        for (segUrl in segUrls) {
            val segText = httpGet(segUrl, referer) ?: continue
            sb.append(segText).append('\n')
        }
        sb.toString().takeIf { it.contains("-->") }
    }

    private fun fetchHlsReferenceCues(streamUrl: String, referer: String): List<CueInterval> {
        val lower = streamUrl.lowercase()
        if (!lower.contains(".m3u8") && !lower.contains("/playlist/")) return emptyList()

        val masterText = httpGet(streamUrl, referer) ?: return emptyList()
        val subPlaylistUrl = extractHlsSubtitleUri(masterText, streamUrl) ?: return emptyList()
        val subPlaylistText = httpGet(subPlaylistUrl, referer) ?: return emptyList()

        // If the subtitle playlist is a WebVTT directly
        if (subPlaylistText.trimStart().startsWith("WEBVTT")) {
            return parseCueIntervals(subPlaylistText).take(100)
        }

        // Otherwise it's a media playlist of .vtt segments; fetch the first few non-empty segments
        val segUrls = subPlaylistText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { resolveUrl(subPlaylistUrl, it) }
            .take(15)
            .toList()

        val collected = mutableListOf<CueInterval>()
        for (segUrl in segUrls) {
            val segText = httpGet(segUrl, referer) ?: continue
            collected += parseCueIntervals(segText)
            if (collected.size >= 100) break
        }
        return collected.take(120)
    }

    private fun extractHlsSubtitleUri(
        masterM3u8: String,
        baseUrl: String,
        preferEnglishOnly: Boolean = false
    ): String? {
        val candidates = mutableListOf<Pair<Int, String>>()
        val uriRegex = Regex("""URI=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val langRegex = Regex("""LANGUAGE=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        for (line in masterM3u8.lineSequence()) {
            if (!line.startsWith("#EXT-X-MEDIA:", ignoreCase = true)) continue
            if (!line.contains("TYPE=SUBTITLES", ignoreCase = true)) continue
            val uri = uriRegex.find(line)?.groupValues?.getOrNull(1) ?: continue
            val lang = langRegex.find(line)?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
            val isEn = lang == "en" || lang == "eng" || lang.startsWith("en-")
            if (preferEnglishOnly && lang.isNotBlank() && !isEn) continue
            val priority = when {
                isEn -> 100
                lang == "ar" || lang == "ara" -> 80
                else -> 10
            }
            candidates.add(priority to resolveUrl(baseUrl, uri))
        }
        return candidates.maxByOrNull { it.first }?.second
    }

    fun parseCueIntervals(text: String): List<CueInterval> {
        val tsLineRegex = Regex(
            """(?:(\d{1,2}):)?(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})[,.](\d{3})"""
        )
        val out = mutableListOf<CueInterval>()
        for (line in text.lineSequence()) {
            val m = tsLineRegex.find(line) ?: continue
            val startMs = toMillis(
                h = m.groupValues[1].toLongOrNull() ?: 0L,
                min = m.groupValues[2].toLong(),
                sec = m.groupValues[3].toLong(),
                ms = m.groupValues[4].toLong()
            )
            val endMs = toMillis(
                h = m.groupValues[5].toLongOrNull() ?: 0L,
                min = m.groupValues[6].toLong(),
                sec = m.groupValues[7].toLong(),
                ms = m.groupValues[8].toLong()
            )
            if (endMs > startMs) {
                out.add(CueInterval(startMs, endMs))
            }
        }
        return out
    }

    fun computeOptimalOffset(
        refCues: List<CueInterval>,
        targetCues: List<CueInterval>
    ): AutoSyncResult {
        if (refCues.size < 5 || targetCues.size < 5) return AutoSyncResult.LowConfidence

        val votes = HashMap<Long, Int>()
        val maxShiftMs = 60_000L
        val refSample = refCues.take(100)
        val targetSample = targetCues.take(200)

        for (ref in refSample) {
            for (tgt in targetSample) {
                val shift = ref.startMs - tgt.startMs
                if (abs(shift) > maxShiftMs) continue
                val durDiff = abs(ref.durationMs - tgt.durationMs)
                val maxDur = maxOf(ref.durationMs, tgt.durationMs, 1L)
                val weight = when {
                    durDiff <= 150L -> 3
                    durDiff <= 300L -> 2
                    durDiff <= 450L || durDiff.toDouble() / maxDur <= 0.25 -> 1
                    else -> 0
                }
                if (weight > 0) {
                    val bucket = (shift / 100.0).roundToLong() * 100L
                    votes[bucket] = (votes[bucket] ?: 0) + weight
                }
            }
        }

        val bestBucket = votes.maxByOrNull { it.value }?.key ?: return AutoSyncResult.LowConfidence
        // Collect residuals near bestBucket and take median for 0.1s precision
        val residuals = mutableListOf<Long>()
        for (ref in refSample) {
            val closest = targetSample.minByOrNull { abs((it.startMs + bestBucket) - ref.startMs) } ?: continue
            val residual = ref.startMs - closest.startMs
            if (abs(residual - bestBucket) <= 450L) {
                residuals.add(residual)
            }
        }

        if (residuals.size < 5) return AutoSyncResult.LowConfidence
        residuals.sort()
        val medianMs = residuals[residuals.size / 2]
        val finalOffset = (medianMs / 100.0).roundToLong() * 100L
        return AutoSyncResult.Aligned(offsetMs = finalOffset, matchedCues = residuals.size)
    }

    private fun toMillis(h: Long, min: Long, sec: Long, ms: Long): Long =
        ((h * 3600L) + (min * 60L) + sec) * 1000L + ms

    private fun resolveUrl(baseUrl: String, relative: String): String {
        return runCatching { URI(baseUrl).resolve(relative).toString() }.getOrDefault(relative)
    }

    private fun httpGet(url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                )
                .apply { if (referer.isNotBlank()) header("Referer", referer) }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }
}
