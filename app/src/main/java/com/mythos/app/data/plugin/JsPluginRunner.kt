package com.mythos.app.data.plugin

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.ProviderCategory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
private data class JsStreamItem(
    val url: String = "",
    val label: String = "",
    val name: String = "",
    val title: String = "",
    val quality: String = "",
    val provider: String = "",
    val type: String = "",
    val referer: String = "",
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<JsSubtitleItem> = emptyList(),
    val isDirectStream: Boolean = false
)

@Serializable
private data class JsSubtitleItem(
    val url: String = "",
    val lang: String = "",
    val label: String = ""
)

@Serializable
private data class NuvioManifest(
    val name: String = "",
    val scrapers: List<NuvioScraperEntry> = emptyList()
)

@Serializable
private data class NuvioScraperEntry(
    val id: String = "",
    val name: String = "",
    val version: String = "1.0.0",
    val filename: String = "",
    val enabled: Boolean = true
)

@Serializable
private data class BridgeHttpResponse(
    val ok: Boolean,
    val status: Int,
    val statusText: String,
    val url: String,
    val headers: Map<String, String>,
    val body: String
)

/**
 * Executes both Mythos-native JS plugins and Nuvio-compatible JS scrapers
 * (including manifest.json repositories such as SafaaSalam/Arabic-Nuvio)
 * inside an isolated headless WebView with a CORS-free OkHttp fetch() bridge.
 */
class JsPluginRunner(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

    private val workingSafaaIds = setOf("akwam", "cineby")

    suspend fun fetchPluginsFromUrl(url: String): Result<List<MythosPlugin>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = url.trim()
                val raw = httpGetString(trimmed) ?: error("Failed to download $trimmed")
                if (trimmed.endsWith(".json", ignoreCase = true) || raw.trimStart().startsWith("{")) {
                    val manifest = json.decodeFromString<NuvioManifest>(raw)
                    if (manifest.scrapers.isEmpty()) {
                        error("No scrapers found in manifest.json")
                    }
                    val baseUrl = trimmed.substringBeforeLast("/") + "/"
                    val isSafaaRepo = trimmed.contains("SafaaSalam/Arabic-Nuvio", ignoreCase = true)
                    coroutineScope {
                        manifest.scrapers
                            .filter { it.enabled && it.filename.isNotBlank() }
                            .filter { !isSafaaRepo || it.id.lowercase() in workingSafaaIds }
                            .map { entry ->
                                async(Dispatchers.IO) {
                                    val scriptUrl = if (entry.filename.startsWith("http")) {
                                        entry.filename
                                    } else {
                                        baseUrl + entry.filename.trimStart('/')
                                    }
                                    val script = httpGetString(scriptUrl) ?: return@async null
                                    val idLower = entry.id.lowercase()
                                    val headerCat = Regex("""//\s*@category\s+(\w+)""", RegexOption.IGNORE_CASE)
                                        .find(script)?.groupValues?.getOrNull(1)?.uppercase()
                                    val category = ProviderCategory.entries.firstOrNull { it.name == headerCat }
                                        ?: when {
                                            idLower == "cineby" || idLower == "vixsrc" -> ProviderCategory.ALL
                                            idLower.contains("anime") || idLower.contains("anim3rb") || idLower.contains("toon") ->
                                                ProviderCategory.ANIME
                                            else -> ProviderCategory.MOVIES_TV
                                        }
                                    val isNuvioScript = script.contains("module.exports") &&
                                        !Regex("""function\s+getStreams\s*\(\s*media\s*\)""").containsMatchIn(script)
                                    MythosPlugin(
                                        id = idLower,
                                        name = entry.name.ifBlank { entry.id },
                                        version = entry.version,
                                        category = category,
                                        sourceUrl = scriptUrl,
                                        script = script,
                                        enabled = true,
                                        isNuvio = isNuvioScript
                                    )
                                }
                            }
                            .awaitAll()
                            .filterNotNull()
                    }
                } else {
                    if (raw.isBlank()) error("Plugin file is empty")
                    val looksNuvio = raw.contains("module.exports") && raw.contains("getStreams")
                    listOf(MythosPlugin.fromScript(script = raw, sourceUrl = trimmed, isNuvio = looksNuvio))
                }
            }
        }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun runPlugin(
        plugin: MythosPlugin,
        item: MediaItem,
        season: Int,
        episode: Int
    ): List<StreamCandidate> {
        val deferred = CompletableDeferred<String>()
        var webView: WebView? = null

        val bridge = object {
            @JavascriptInterface
            fun httpGet(url: String, referer: String = ""): String {
                return runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", userAgent)
                        .apply { if (referer.isNotBlank()) header("Referer", referer) }
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                    }
                }.getOrDefault("")
            }

            @JavascriptInterface
            fun httpRequest(
                url: String,
                method: String,
                headersJson: String,
                body: String?
            ): String {
                val responseObj = runCatching {
                    val builder = Request.Builder().url(url)
                    var hasUa = false
                    if (headersJson.isNotBlank()) {
                        val parsedHeaders = runCatching {
                            json.decodeFromString<JsonObject>(headersJson)
                        }.getOrNull()
                        parsedHeaders?.forEach { (k, v) ->
                            val value = runCatching { v.jsonPrimitive.content }.getOrNull()
                            if (value != null) {
                                if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                                builder.header(k, value)
                            }
                        }
                    }
                    if (!hasUa) builder.header("User-Agent", userAgent)

                    val upperMethod = method.uppercase().ifBlank { "GET" }
                    if (upperMethod == "POST" || upperMethod == "PUT" || upperMethod == "PATCH") {
                        val reqBody = (body ?: "").toRequestBody("application/x-www-form-urlencoded".toMediaTypeOrNull())
                        builder.method(upperMethod, reqBody)
                    } else {
                        builder.method(upperMethod, null)
                    }

                    client.newCall(builder.build()).execute().use { resp ->
                        val respHeaders = resp.headers.toMultimap()
                            .mapValues { it.value.joinToString(", ") }
                        BridgeHttpResponse(
                            ok = resp.isSuccessful,
                            status = resp.code,
                            statusText = resp.message,
                            url = resp.request.url.toString(),
                            headers = respHeaders,
                            body = resp.body?.string().orEmpty()
                        )
                    }
                }.getOrElse {
                    BridgeHttpResponse(
                        ok = false,
                        status = 0,
                        statusText = it.message ?: "Network error",
                        url = url,
                        headers = emptyMap(),
                        body = ""
                    )
                }
                return json.encodeToString(responseObj)
            }

            @JavascriptInterface
            fun returnResult(resultJson: String) {
                if (!deferred.isCompleted) {
                    deferred.complete(resultJson)
                }
            }
        }

        val escapedTitle = item.title
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        val mediaTypeNuvio = if (item.mediaType.name == "TV") "tv" else "movie"
        val mediaJson = """
            {
              "tmdbId": ${item.id},
              "title": "$escapedTitle",
              "year": "${item.releaseYear}",
              "type": "${item.mediaType.name}",
              "season": $season,
              "episode": $episode,
              "isAnime": ${item.isAnime}
            }
        """.trimIndent()

        val runnerHtml = """
            <!DOCTYPE html>
            <html><body><script>
            var module = { exports: {} };
            var exports = module.exports;
            if (typeof globalThis === "undefined") { window.globalThis = window; }
            globalThis.SCRAPER_SETTINGS = {};

            window.fetch = async function(url, options) {
              var opts = options || {};
              var method = opts.method || "GET";
              var headersJson = JSON.stringify(opts.headers || {});
              var body = opts.body !== undefined && opts.body !== null ? String(opts.body) : null;
              var raw = MythosBridge.httpRequest(String(url), String(method), headersJson, body);
              var res = JSON.parse(raw);
              var lowerHeaders = {};
              if (res.headers) {
                for (var k in res.headers) {
                  lowerHeaders[k.toLowerCase()] = res.headers[k];
                }
              }
              return {
                ok: res.ok,
                status: res.status,
                statusText: res.statusText,
                url: res.url,
                headers: {
                  get: function(name) {
                    return lowerHeaders[String(name || "").toLowerCase()] || null;
                  }
                },
                text: async function() { return res.body || ""; },
                json: async function() { return JSON.parse(res.body || "{}"); }
              };
            };

            function extractFromHtml(html, pageUrl, providerName) {
              var out = [];
              var seen = {};
              var directRe = /https?:\/\/[^"'\s<>]+\.(?:m3u8|mp4)(?:\?[^"'\s<>]*)?/gi;
              var m;
              while ((m = directRe.exec(html)) !== null) {
                if (!seen[m[0]]) {
                  seen[m[0]] = true;
                  out.push({ url: m[0], label: providerName, referer: pageUrl, isDirectStream: true });
                }
              }
              var srvRe = /(?:data-ep-url|data-link)=["'](https?:\/\/[^"']+)["']|<iframe[^>]+src=["'](https?:\/\/[^"']+)["']/gi;
              while ((m = srvRe.exec(html)) !== null) {
                var u = m[1] || m[2];
                if (!u) continue;
                var l = u.toLowerCase();
                if (!seen[u] && l.indexOf("google") === -1 && l.indexOf("facebook") === -1 &&
                    l.indexOf("twitter") === -1 && l.indexOf("cloudflare") === -1 &&
                    l.indexOf("youtube") === -1 && l.indexOf("wp-content") === -1 &&
                    !l.endsWith(".js") && !l.endsWith(".css") && !l.endsWith(".png") &&
                    !l.endsWith(".jpg") && !l.endsWith(".jpeg") && !l.endsWith(".svg")) {
                  seen[u] = true;
                  out.push({
                    url: u,
                    label: providerName + " Server",
                    referer: pageUrl,
                    isDirectStream: l.indexOf(".m3u8") !== -1 || l.indexOf(".mp4") !== -1
                  });
                }
              }
              return out.slice(0, 6);
            }

            ${plugin.script}

            (async function() {
              try {
                var fn = (module.exports && typeof module.exports.getStreams === "function")
                  ? module.exports.getStreams
                  : (typeof getStreams === "function" ? getStreams : null);
                if (!fn) {
                  MythosBridge.returnResult("[]");
                  return;
                }
                var res;
                if (fn.length >= 2) {
                  res = await fn(${item.id}, "$mediaTypeNuvio", $season, $episode);
                } else {
                  res = await fn($mediaJson);
                }
                MythosBridge.returnResult(JSON.stringify(res || []));
              } catch (e) {
                MythosBridge.returnResult("[]");
              }
            })();
            </script></body></html>
        """.trimIndent()

        try {
            withContext(Dispatchers.Main) {
                webView = WebView(context).apply {
                    settings.javaScriptEnabled = true
                    addJavascriptInterface(bridge, "MythosBridge")
                    loadDataWithBaseURL("https://localhost/", runnerHtml, "text/html", "UTF-8", null)
                }
            }

            val rawJson = withTimeoutOrNull(25_000L) { deferred.await() } ?: "[]"
            val parsed = runCatching { json.decodeFromString<List<JsStreamItem>>(rawJson) }
                .getOrDefault(emptyList())
            return parsed.filter { it.url.startsWith("http") }.map { entry ->
                val ref = entry.referer.ifBlank {
                    entry.headers["Referer"] ?: entry.headers["referer"] ?: ""
                }
                val lowerUrl = entry.url.lowercase()
                val lowerType = entry.type.lowercase()
                val direct = entry.isDirectStream ||
                    lowerType == "mp4" ||
                    lowerType == "hls" ||
                    lowerType == "m3u8" ||
                    lowerUrl.contains(".m3u8") ||
                    lowerUrl.contains(".mp4")
                val labelParts = listOfNotNull(
                    entry.label.takeIf { it.isNotBlank() }
                        ?: entry.provider.takeIf { it.isNotBlank() }
                        ?: plugin.name,
                    entry.quality.takeIf { it.isNotBlank() }
                )
                val subUrl = entry.subtitles.firstOrNull {
                    it.url.startsWith("http") &&
                        (it.lang.contains("ar", ignoreCase = true) || it.label.contains("arab", ignoreCase = true))
                }?.url ?: entry.subtitles.firstOrNull { it.url.startsWith("http") }?.url.orEmpty()

                StreamCandidate(
                    url = entry.url,
                    label = labelParts.joinToString(" • "),
                    referer = ref,
                    isDirectStream = direct,
                    subtitleUrl = subUrl
                )
            }
        } finally {
            withContext(Dispatchers.Main) {
                webView?.apply {
                    stopLoading()
                    destroy()
                }
            }
        }
    }

    private fun httpGetString(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }
}
