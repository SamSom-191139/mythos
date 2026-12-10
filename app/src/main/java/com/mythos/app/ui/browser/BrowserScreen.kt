package com.mythos.app.ui.browser

import android.annotation.SuppressLint
import android.net.Uri
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mythos.app.data.ProviderRouter
import com.mythos.app.data.model.WebProvider
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary

private data class CapturedStream(
    val url: String,
    val type: String,
    val host: String
)

private fun detectStreamUrl(rawUrl: String): CapturedStream? {
    val lower = rawUrl.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null

    // Ignore segments, subtitles, images, and ad/analytics trackers
    val cleanPath = lower.substringBefore("?").substringBefore("#")
    if (cleanPath.endsWith(".ts") || cleanPath.endsWith(".vtt") ||
        cleanPath.endsWith(".srt") || cleanPath.endsWith(".js") ||
        cleanPath.endsWith(".css") || cleanPath.endsWith(".png") ||
        cleanPath.endsWith(".jpg") || cleanPath.endsWith(".webp") ||
        lower.contains("doubleclick") || lower.contains("googlesyndication")
    ) {
        return null
    }

    val type = when {
        cleanPath.endsWith(".m3u8") || lower.contains(".m3u8") -> "HLS"
        cleanPath.endsWith(".mp4") -> "MP4"
        cleanPath.endsWith(".mkv") -> "MKV"
        else -> return null
    }

    val host = runCatching { Uri.parse(rawUrl).host.orEmpty() }.getOrDefault("")
    return CapturedStream(url = rawUrl, type = type, host = host)
}

private fun buildDirectPlayerHtml(streamUrl: String): String {
    val escapedUrl = streamUrl.replace("'", "\\'")
    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
          <style>
            html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; display: flex; align-items: center; justify-content: center; }
            video { width: 100%; height: 100%; max-height: 100vh; background: #000; }
          </style>
          <script src="https://cdn.jsdelivr.net/npm/hls.js@latest"></script>
        </head>
        <body>
          <video id="video" controls autoplay playsinline></video>
          <script>
            var video = document.getElementById('video');
            var src = '$escapedUrl';
            if (window.Hls && Hls.isSupported() && src.toLowerCase().indexOf('.m3u8') !== -1) {
              var hls = new Hls();
              hls.loadSource(src);
              hls.attachMedia(video);
            } else {
              video.src = src;
            }
          </script>
        </body>
        </html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    initialUrl: String,
    mediaTitle: String,
    isAnime: Boolean,
    selectedLanguage: String,
    initialProviderId: String,
    isDirectStream: Boolean = false,
    providers: List<WebProvider>,
    restrictToProviderDomain: Boolean,
    isFullscreen: Boolean,
    fullscreenHelper: FullscreenHelper,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rankedProviders = remember(providers, isAnime, selectedLanguage) {
        ProviderRouter.rankProviders(providers, isAnime, selectedLanguage)
    }

    var activeProvider by remember(initialProviderId, rankedProviders) {
        mutableStateOf(
            rankedProviders.firstOrNull { it.id == initialProviderId }
                ?: rankedProviders.firstOrNull()
        )
    }
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var showProviderMenu by remember { mutableStateOf(false) }
    var showStreamsMenu by remember { mutableStateOf(false) }
    var capturedStreams by remember { mutableStateOf<List<CapturedStream>>(emptyList()) }
    var playingSniffedStream by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val activeHost = remember(currentUrl, activeProvider) {
        runCatching {
            Uri.parse(activeProvider?.searchUrlTemplate ?: currentUrl).host?.lowercase()
        }.getOrNull()
    }

    BackHandler {
        when {
            fullscreenHelper.isFullscreen -> fullscreenHelper.exitFullscreen()
            playingSniffedStream -> {
                playingSniffedStream = false
                webViewRef?.loadUrl(currentUrl)
            }
            webViewRef?.canGoBack() == true -> webViewRef?.goBack()
            else -> onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            fullscreenHelper.exitFullscreen()
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DeepObsidian)
    ) {
        if (!isFullscreen) {
            Surface(
                color = DarkSlate,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp)
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Back to Mythos",
                            tint = TextPrimary
                        )
                    }
                    IconButton(
                        onClick = {
                            if (playingSniffedStream) {
                                playingSniffedStream = false
                                webViewRef?.loadUrl(currentUrl)
                            } else {
                                webViewRef?.goBack()
                            }
                        },
                        enabled = canGoBack || playingSniffedStream,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Web Back",
                            tint = if (canGoBack || playingSniffedStream) TextPrimary else TextSecondary.copy(alpha = 0.4f)
                        )
                    }
                    IconButton(
                        onClick = { webViewRef?.goForward() },
                        enabled = canGoForward && !playingSniffedStream,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Web Forward",
                            tint = if (canGoForward && !playingSniffedStream) TextPrimary else TextSecondary.copy(alpha = 0.4f)
                        )
                    }
                    IconButton(
                        onClick = { webViewRef?.reload() },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = TextPrimary
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Text(
                        text = if (isDirectStream || playingSniffedStream) {
                            mediaTitle
                        } else {
                            activeProvider?.name ?: mediaTitle
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    // On-Device Sniffed Streams Button
                    if (!isDirectStream && capturedStreams.isNotEmpty()) {
                        Box {
                            Surface(
                                color = SoftCyan.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .clickable { showStreamsMenu = true }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayCircle,
                                        contentDescription = "Detected Streams",
                                        tint = SoftCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${capturedStreams.size}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = SoftCyan
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showStreamsMenu,
                                onDismissRequest = { showStreamsMenu = false },
                                modifier = Modifier.background(DarkSlate)
                            ) {
                                capturedStreams.forEachIndexed { idx, stream ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Play ${stream.type} #${idx + 1} (${stream.host})",
                                                color = TextPrimary
                                            )
                                        },
                                        onClick = {
                                            showStreamsMenu = false
                                            playingSniffedStream = true
                                            webViewRef?.loadDataWithBaseURL(
                                                stream.url,
                                                buildDirectPlayerHtml(stream.url),
                                                "text/html",
                                                "UTF-8",
                                                null
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (!isDirectStream && rankedProviders.isNotEmpty()) {
                        Box {
                            IconButton(
                                onClick = { showProviderMenu = true },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = "Switch Provider",
                                    tint = SoftCyan
                                )
                            }

                            DropdownMenu(
                                expanded = showProviderMenu,
                                onDismissRequest = { showProviderMenu = false },
                                modifier = Modifier.background(DarkSlate)
                            ) {
                                rankedProviders.forEach { provider ->
                                    val isCurrent = provider.id == activeProvider?.id
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = provider.name,
                                                color = if (isCurrent) SoftCyan else TextPrimary
                                            )
                                        },
                                        onClick = {
                                            showProviderMenu = false
                                            playingSniffedStream = false
                                            capturedStreams = emptyList()
                                            activeProvider = provider
                                            val nextUrl = ProviderRouter.buildSearchUrl(provider, mediaTitle)
                                            currentUrl = nextUrl
                                            webViewRef?.loadUrl(nextUrl)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = ElectricViolet,
                    trackColor = DarkSlate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }
        }

        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        setSupportMultipleWindows(false)
                        javaScriptCanOpenWindowsAutomatically = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString()
                            if (reqUrl != null && !isDirectStream && !playingSniffedStream) {
                                detectStreamUrl(reqUrl)?.let { detected ->
                                    view?.post {
                                        if (capturedStreams.none { it.url == detected.url }) {
                                            capturedStreams = capturedStreams + detected
                                        }
                                    }
                                }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val uri = request?.url ?: return false
                            val scheme = uri.scheme?.lowercase() ?: return true

                            // Block non-HTTP redirect schemes (intent://, market://, tel://, etc.)
                            if (scheme != "http" && scheme != "https") {
                                return true
                            }

                            // Optional strict domain lock to prevent ad redirects
                            if (restrictToProviderDomain && !activeHost.isNullOrBlank()) {
                                val targetHost = uri.host?.lowercase().orEmpty()
                                val sameDomain = targetHost == activeHost ||
                                    targetHost.endsWith(".$activeHost")
                                if (!sameDomain) {
                                    return true
                                }
                            }

                            return false
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            canGoBack = view?.canGoBack() == true
                            canGoForward = view?.canGoForward() == true
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                            canGoBack = view?.canGoBack() == true
                            canGoForward = view?.canGoForward() == true
                        }

                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            fullscreenHelper.enterFullscreen(view, callback)
                        }

                        override fun onHideCustomView() {
                            fullscreenHelper.exitFullscreen()
                        }
                    }

                    if (isDirectStream) {
                        loadDataWithBaseURL(
                            currentUrl,
                            buildDirectPlayerHtml(currentUrl),
                            "text/html",
                            "UTF-8",
                            null
                        )
                    } else {
                        loadUrl(currentUrl)
                    }
                    webViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}
