package com.mythos.app.ui.player

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/**
 * Resolves embed/iframe URLs into direct .m3u8/.mp4 streams invisibly in the
 * background using an offscreen 1dp WebView, auto-clicking splash/play overlays
 * and following dynamically injected player iframes.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HiddenStreamResolver(
    title: String,
    candidates: List<StreamCandidate>,
    onResolved: (streamUrl: String, referer: String, label: String, subtitleUrl: String) -> Unit,
    onFailed: () -> Unit,
    onCancel: () -> Unit
) {
    var candidateIndex by remember(candidates) { mutableIntStateOf(0) }
    var resolved by remember(candidates) { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var followedIframeUrl by remember { mutableStateOf<String?>(null) }
    val capturedSubtitles = remember(candidates) { java.util.Collections.synchronizedList(mutableListOf<String>()) }

    var hasFailed by remember(candidates) { mutableStateOf(false) }

    val currentCandidate = candidates.getOrNull(candidateIndex)

    LaunchedEffect(candidateIndex, candidates, resolved, webViewRef) {
        if (resolved) return@LaunchedEffect
        if (currentCandidate == null) {
            hasFailed = true
            return@LaunchedEffect
        }
        if (currentCandidate.isDirectStream) {
            resolved = true
            onResolved(currentCandidate.url, currentCandidate.referer, currentCandidate.label, currentCandidate.subtitleUrl)
            return@LaunchedEffect
        }
        val wv = webViewRef ?: return@LaunchedEffect
        followedIframeUrl = null
        val headers = if (currentCandidate.referer.isNotBlank()) {
            mapOf("Referer" to currentCandidate.referer)
        } else {
            emptyMap()
        }
        wv.loadUrl(currentCandidate.url, headers)
        delay(18_000)
        if (!resolved) {
            if (candidateIndex + 1 < candidates.size) {
                candidateIndex++
            } else {
                hasFailed = true
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepObsidian),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        setSupportMultipleWindows(false)
                        javaScriptCanOpenWindowsAutomatically = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"
                    }

                    val jsBridge = object {
                        @JavascriptInterface
                        fun onSubtitleFound(subUrl: String) {
                            if (subUrl.startsWith("http") && isSubtitleUrl(subUrl) && subUrl !in capturedSubtitles) {
                                capturedSubtitles.add(subUrl)
                            }
                        }

                        @JavascriptInterface
                        fun onStreamFound(streamUrl: String) {
                            if (!resolved && streamUrl.startsWith("http") && !streamUrl.startsWith("blob:") && isPlayableStreamUrl(streamUrl)) {
                                val cand = candidates.getOrNull(candidateIndex)
                                val ref = cand?.url?.takeIf { it.startsWith("http") } ?: cand?.referer ?: ""
                                post {
                                    if (!resolved) {
                                        resolved = true
                                        onResolved(
                                            streamUrl,
                                            ref,
                                            cand?.label ?: "Stream",
                                            cand?.subtitleUrl?.ifBlank { bestCapturedSubtitle(capturedSubtitles) }
                                                ?: bestCapturedSubtitle(capturedSubtitles)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    addJavascriptInterface(jsBridge, "MythosResolver")

                    webViewClient = object : WebViewClient() {
                        override fun onReceivedHttpError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: WebResourceResponse?
                        ) {
                            super.onReceivedHttpError(view, request, errorResponse)
                            if (errorResponse?.statusCode == 429 && request?.isForMainFrame == true) {
                                view?.post {
                                    if (resolved) return@post
                                    if (candidateIndex + 1 < candidates.size) {
                                        candidateIndex++
                                    } else {
                                        hasFailed = true
                                    }
                                }
                            }
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString()
                                ?: return super.shouldInterceptRequest(view, request)
                            if (isSubtitleUrl(reqUrl) && reqUrl !in capturedSubtitles) {
                                capturedSubtitles.add(reqUrl)
                            }
                            if (!resolved && isPlayableStreamUrl(reqUrl)) {
                                val cand = candidates.getOrNull(candidateIndex)
                                val ref = request.requestHeaders?.get("Referer")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: cand?.url?.takeIf { it.startsWith("http") }
                                    ?: cand?.referer
                                    ?: ""
                                view?.post {
                                    if (!resolved) {
                                        resolved = true
                                        onResolved(
                                            reqUrl,
                                            ref,
                                            cand?.label ?: "Stream",
                                            cand?.subtitleUrl?.ifBlank { bestCapturedSubtitle(capturedSubtitles) }
                                                ?: bestCapturedSubtitle(capturedSubtitles)
                                        )
                                    }
                                }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(
                                """
                                (function() {
                                  if (!window.__mythosHooked) {
                                    window.__mythosHooked = true;
                                    var origFetch = window.fetch;
                                    if (origFetch) {
                                      window.fetch = function(input, init) {
                                        try {
                                          var u = typeof input === 'string' ? input : (input && input.url);
                                          if (u && (u.indexOf('.m3u8') !== -1 || u.indexOf('.mp4') !== -1)) {
                                            MythosResolver.onStreamFound(u);
                                          }
                                        } catch (e) {}
                                        return origFetch.apply(this, arguments);
                                      };
                                    }
                                    var origOpen = XMLHttpRequest.prototype.open;
                                    XMLHttpRequest.prototype.open = function(method, url) {
                                      try {
                                        if (url && (url.indexOf('.m3u8') !== -1 || url.indexOf('.mp4') !== -1)) {
                                          MythosResolver.onStreamFound(url);
                                        }
                                      } catch (e) {}
                                      return origOpen.apply(this, arguments);
                                    };
                                  }
                                  if (window.__mythosLoop) clearInterval(window.__mythosLoop);
                                  var tries = 0;
                                  window.__mythosLoop = setInterval(function() {
                                    tries++;
                                    if (tries > 16) { clearInterval(window.__mythosLoop); return; }
                                    var selectors = [
                                      '#watch-splash',
                                      '#watch-splash button',
                                      '#episode-servers li a',
                                      '.vjs-big-play-button',
                                      '.plyr__control--overlaid',
                                      '.jw-icon-display',
                                      '[class*="play"]',
                                      '[aria-label*="Play"]',
                                      'video'
                                    ];
                                    for (var i = 0; i < selectors.length; i++) {
                                      var el = document.querySelector(selectors[i]);
                                      if (el && el.click) { try { el.click(); } catch (e) {} }
                                    }
                                    var tracks = document.querySelectorAll('track[src]');
                                    for (var t = 0; t < tracks.length; t++) {
                                      if (tracks[t].src) MythosResolver.onSubtitleFound(tracks[t].src);
                                    }
                                    var videos = document.querySelectorAll('video, video source');
                                    for (var v = 0; v < videos.length; v++) {
                                      var vsrc = videos[v].currentSrc || videos[v].src || '';
                                      if (vsrc && vsrc.indexOf('http') === 0 && vsrc.indexOf('blob:') !== 0) {
                                        MythosResolver.onStreamFound(vsrc);
                                        return;
                                      }
                                    }
                                  }, 900);
                                })();
                                """.trimIndent(),
                                null
                            )
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val scheme = request?.url?.scheme?.lowercase() ?: return true
                            return scheme != "http" && scheme != "https"
                        }
                    }
                    webViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .alpha(0f)
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp)
        ) {
            if (hasFailed) {
                Text(
                    text = "No playable stream extracted for $title",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "These embed hosts blocked automated extraction or had no direct .m3u8/.mp4 stream. Try another provider in Sources or a Movie/Series.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(20.dp))
                OutlinedButton(onClick = onFailed) {
                    Text("Go Back")
                }
            } else {
                CircularProgressIndicator(color = ElectricViolet)
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "Fetching stream for $title",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Trying ${currentCandidate?.label ?: "source"} (${candidateIndex + 1}/${candidates.size.coerceAtLeast(1)})...",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(20.dp))
                OutlinedButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
        }
    }
}

private fun isSubtitleUrl(rawUrl: String): Boolean {
    val cleanPath = rawUrl.lowercase().substringBefore("?").substringBefore("#")
    return cleanPath.endsWith(".vtt") || cleanPath.endsWith(".srt")
}

private fun bestCapturedSubtitle(urls: List<String>): String {
    if (urls.isEmpty()) return ""
    val snapshot = synchronized(urls) { urls.toList() }
    return snapshot.firstOrNull { u ->
        val low = u.lowercase()
        low.contains("/ar") || low.contains("lang=ar") || low.contains("arabic") || low.contains("_ar.") || low.contains("-ar.")
    } ?: snapshot.firstOrNull { u ->
        val low = u.lowercase()
        low.contains("/en") || low.contains("lang=en") || low.contains("english") || low.contains("_en.") || low.contains("-en.")
    } ?: snapshot.first()
}

private fun isPlayableStreamUrl(rawUrl: String): Boolean {
    val lower = rawUrl.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
    val decoded = runCatching { java.net.URLDecoder.decode(lower, "UTF-8") }.getOrDefault(lower)
    val cleanPath = lower.substringBefore("?").substringBefore("#")
    if (cleanPath.endsWith(".ts") || cleanPath.endsWith(".vtt") ||
        cleanPath.endsWith(".srt") || cleanPath.endsWith(".js") ||
        cleanPath.endsWith(".css") || cleanPath.endsWith(".png") ||
        cleanPath.endsWith(".jpg") || cleanPath.endsWith(".svg") ||
        cleanPath.endsWith(".woff2") || lower.contains("doubleclick") ||
        lower.contains("googlesyndication") || lower.contains("ad_beacon") ||
        decoded.contains(".ts?") || decoded.endsWith(".ts") ||
        decoded.contains(".vtt") || decoded.contains(".srt")
    ) {
        return false
    }
    return cleanPath.endsWith(".m3u8") ||
        lower.contains(".m3u8") ||
        decoded.contains(".m3u8") ||
        Regex("""/playlist/\d+""").containsMatchIn(cleanPath) ||
        cleanPath.endsWith(".mp4") ||
        decoded.contains(".mp4") ||
        cleanPath.endsWith(".mkv")
}
