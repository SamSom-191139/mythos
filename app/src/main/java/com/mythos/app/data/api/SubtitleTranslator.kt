package com.mythos.app.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private data class RawSrtCue(
    val startEndLine: String,
    val text: String
)

/**
 * Translates English (.srt / .vtt) subtitle cues into Arabic while preserving
 * exact cue timestamps. Uses Gemini API when configured, or falls back to
 * Google Translate's zero-key endpoint.
 */
class SubtitleTranslator {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun translateToArabicSrt(
        rawSubtitleText: String,
        geminiApiKey: String = ""
    ): String? = withContext(Dispatchers.IO) {
        val cues = parseCues(rawSubtitleText)
        if (cues.isEmpty()) return@withContext null

        val out = StringBuilder()
        var idx = 1
        val batchSize = 40

        for (start in cues.indices step batchSize) {
            val batch = cues.subList(start, minOf(start + batchSize, cues.size))
            val inputs = batch.map { it.text }
            val translated = if (geminiApiKey.isNotBlank()) {
                translateBatchGemini(inputs, geminiApiKey.trim())
                    ?: translateBatchGoogleFree(inputs)
            } else {
                translateBatchGoogleFree(inputs)
            } ?: inputs

            for (i in batch.indices) {
                val arText = translated.getOrElse(i) { batch[i].text }.ifBlank { batch[i].text }
                out.append(idx++).append('\n')
                out.append(batch[i].startEndLine).append('\n')
                out.append(arText).append("\n\n")
            }
        }
        out.toString().takeIf { it.isNotBlank() }
    }

    private fun normalizeTimestampPart(raw: String): String {
        val parts = raw.trim().replace('.', ',').split(':')
        return when (parts.size) {
            2 -> "00:${parts[0].padStart(2, '0')}:${parts[1]}"
            3 -> "${parts[0].padStart(2, '0')}:${parts[1].padStart(2, '0')}:${parts[2]}"
            else -> raw.replace('.', ',')
        }
    }

    private fun parseCues(raw: String): List<RawSrtCue> {
        val tsRegex = Regex("""((?:\d{1,2}:)?\d{2}:\d{2}[,.]\d{3})\s*-->\s*((?:\d{1,2}:)?\d{2}:\d{2}[,.]\d{3})""")
        val lines = raw.replace("\r\n", "\n").replace("\r", "\n").lines()
        val cues = mutableListOf<RawSrtCue>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            val match = tsRegex.find(line)
            if (match != null) {
                val tsNorm = "${normalizeTimestampPart(match.groupValues[1])} --> ${normalizeTimestampPart(match.groupValues[2])}"
                val textBuf = mutableListOf<String>()
                i++
                while (i < lines.size && lines[i].isNotBlank()) {
                    val cleaned = lines[i].replace(Regex("<[^>]+>"), "").trim()
                    if (cleaned.isNotEmpty()) textBuf.add(cleaned)
                    i++
                }
                if (textBuf.isNotEmpty()) {
                    cues.add(RawSrtCue(tsNorm, textBuf.joinToString("\n")))
                }
            } else {
                i++
            }
        }
        return cues
    }

    private fun translateBatchGemini(lines: List<String>, apiKey: String): List<String>? {
        return runCatching {
            val inputJson = JSONArray(lines).toString()
            val prompt =
                "Translate each English subtitle line in this JSON array into natural, accurate Arabic dialogue. " +
                    "Return ONLY a JSON array of strings with the exact same length (${lines.size}):\n$inputJson"

            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().put("responseMimeType", "application/json")
                )
            }.toString()

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val text = JSONObject(body)
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.trim()
                    ?: return@use null
                val arr = JSONArray(text)
                if (arr.length() != lines.size) return@use null
                List(arr.length()) { idx -> arr.optString(idx) }
            }
        }.getOrNull()
    }

    private fun translateBatchGoogleFree(lines: List<String>): List<String>? {
        return runCatching {
            val delimiter = "\n###\n"
            val joined = lines.joinToString(delimiter)
            val enc = URLEncoder.encode(joined, "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=ar&dt=t&q=$enc"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JSONArray(resp.body?.string().orEmpty()).optJSONArray(0) ?: return@use null
                val sb = StringBuilder()
                for (i in 0 until arr.length()) {
                    sb.append(arr.optJSONArray(i)?.optString(0).orEmpty())
                }
                val parts = sb.toString().split(Regex("\\s*###\\s*"))
                if (parts.size == lines.size) {
                    parts.map { it.trim() }
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}
