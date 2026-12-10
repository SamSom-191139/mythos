package com.mythos.app.data.plugin

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.data.model.MediaItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
private data class JsStreamItem(
    val url: String = "",
    val label: String = "",
    val referer: String = "",
    val isDirectStream: Boolean = false
)

/**
 * Executes Mythos on-device JS plugins inside an isolated headless WebView
 * with a CORS-free OkHttp bridge (`MythosBridge.httpGet`).
 */
class JsPluginRunner(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

    suspend fun fetchPluginFromUrl(url: String): Result<MythosPlugin> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url.trim())
                .header("User-Agent", userAgent)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} fetching plugin")
                val script = resp.body?.string().orEmpty()
                if (script.isBlank()) error("Plugin file is empty")
                MythosPlugin.fromScript(script = script, sourceUrl = url.trim())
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
            fun returnResult(resultJson: String) {
                if (!deferred.isCompleted) {
                    deferred.complete(resultJson)
                }
            }
        }

        val escapedTitle = item.title
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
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
              var srvRe = /(?:data-ep-url|data-link|src)=["'](https?:\/\/[^"']+)["']/gi;
              while ((m = srvRe.exec(html)) !== null) {
                var u = m[1];
                var l = u.toLowerCase();
                if (!seen[u] && l.indexOf("google") === -1 && l.indexOf("facebook") === -1 &&
                    l.indexOf("twitter") === -1 && l.indexOf("cloudflare") === -1 &&
                    !l.endsWith(".js") && !l.endsWith(".css") && !l.endsWith(".png") && !l.endsWith(".jpg")) {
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
                var res = await getStreams($mediaJson);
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

            val rawJson = withTimeoutOrNull(12_000L) { deferred.await() } ?: "[]"
            val parsed = runCatching { json.decodeFromString<List<JsStreamItem>>(rawJson) }
                .getOrDefault(emptyList())
            return parsed.filter { it.url.startsWith("http") }.map {
                StreamCandidate(
                    url = it.url,
                    label = it.label.ifBlank { plugin.name },
                    referer = it.referer,
                    isDirectStream = it.isDirectStream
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
}
