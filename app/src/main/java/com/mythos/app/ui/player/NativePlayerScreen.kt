package com.mythos.app.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.util.TypedValue
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.mythos.app.data.api.ArabicSubtitleOption
import com.mythos.app.data.api.AutoSyncAligner
import com.mythos.app.data.api.AutoSyncResult
import com.mythos.app.data.api.SubtitleService
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.data.model.MediaType
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.Locale

/**
 * Fullscreen native ExoPlayer screen with automatic Arabic (.srt) subtitles,
 * WEB-DL release prioritization, subtitle track switcher, and real-time -0.5s/+0.5s sync.
 */
@OptIn(UnstableApi::class)
@Composable
fun NativePlayerScreen(
    streamUrl: String,
    title: String,
    referer: String,
    embeddedSubtitleUrl: String = "",
    tmdbId: Int = 0,
    mediaType: MediaType = MediaType.MOVIE,
    season: Int = 1,
    episode: Int = 1,
    tmdbApiKey: String = "",
    wyzieApiKey: String = "",
    subdlApiKey: String = "",
    openSubtitlesApiKey: String = "",
    geminiApiKey: String = "",
    subtitlesEnabled: Boolean = true,
    onSubtitleEnabledChange: (Boolean) -> Unit = {},
    availableCandidates: List<StreamCandidate> = emptyList(),
    initialFailedSourceUrls: Set<String> = emptySet(),
    onSelectCandidate: ((StreamCandidate, Set<String>) -> Unit)? = null,
    onNextEpisode: (() -> Unit)? = null,
    onBack: () -> Unit,
    onOpenInWebFallback: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val subtitleService = remember { SubtitleService() }
    val autoSyncAligner = remember { AutoSyncAligner() }
    var autoSyncLabel by remember(streamUrl) { mutableStateOf("AutoSync") }
    var autoSyncedSubUrl by remember(streamUrl) { mutableStateOf("") }
    var lastLocalSubText by remember { mutableStateOf("") }
    var playerError by remember { mutableStateOf<String?>(null) }
    var failedSourceUrls by remember(availableCandidates) { mutableStateOf(initialFailedSourceUrls) }
    var subtitleOptions by remember { mutableStateOf<List<ArabicSubtitleOption>>(emptyList()) }
    var selectedSubIndex by remember(streamUrl) { mutableIntStateOf(0) }
    var subOffsetMs by remember(streamUrl) { mutableLongStateOf(0L) }
    var userPickedSub by remember(streamUrl) { mutableStateOf(false) }
    var videoFps by remember { mutableFloatStateOf(0f) }
    var showSubMenu by remember { mutableStateOf(false) }
    val isAkwamStream = remember(title, streamUrl) {
        title.contains("Akwam", ignoreCase = true) || title.contains("Arabic Server", ignoreCase = true)
    }
    var subtitlesEnabled by remember(subtitlesEnabled, isAkwamStream) {
        mutableStateOf(if (isAkwamStream) false else subtitlesEnabled)
    }
    var showSubStyleMenu by remember { mutableStateOf(false) }
    var subStyleIndex by remember { mutableIntStateOf(0) }
    var subFontSizeSp by remember { mutableFloatStateOf(20f) }
    var showSourceMenu by remember { mutableStateOf(false) }

    val subtitleStyles = remember {
        listOf(
            "White • Outline" to CaptionStyleCompat(
                AndroidColor.WHITE,
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                AndroidColor.BLACK,
                Typeface.DEFAULT_BOLD
            ),
            "Yellow • Outline" to CaptionStyleCompat(
                AndroidColor.rgb(255, 213, 79),
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                AndroidColor.BLACK,
                Typeface.DEFAULT_BOLD
            ),
            "White • Dark Box" to CaptionStyleCompat(
                AndroidColor.WHITE,
                AndroidColor.argb(170, 0, 0, 0),
                AndroidColor.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_NONE,
                AndroidColor.BLACK,
                Typeface.DEFAULT_BOLD
            ),
            "Yellow • Dark Box" to CaptionStyleCompat(
                AndroidColor.rgb(255, 213, 79),
                AndroidColor.argb(170, 0, 0, 0),
                AndroidColor.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_NONE,
                AndroidColor.BLACK,
                Typeface.DEFAULT_BOLD
            )
        )
    }

    val isHlsStream = remember(streamUrl) {
        val lower = streamUrl.lowercase()
        lower.contains(".m3u8") || lower.contains("/playlist/")
    }

    fun buildMediaItem(subtitleConfig: MediaItem.SubtitleConfiguration? = null): MediaItem {
        return MediaItem.Builder()
            .setUri(streamUrl)
            .apply {
                if (isHlsStream) setMimeType(MimeTypes.APPLICATION_M3U8)
                if (subtitleConfig != null) setSubtitleConfigurations(listOf(subtitleConfig))
            }
            .build()
    }

    val exoPlayer = remember(streamUrl, referer) {
        val cookie = runCatching { CookieManager.getInstance().getCookie(streamUrl) }.getOrNull()
        val headers = buildMap {
            put(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            )
            if (referer.isNotBlank()) {
                val safeRef = buildString {
                    for (ch in referer) {
                        if (ch.code <= 0x7F) append(ch)
                        else append(java.net.URLEncoder.encode(ch.toString(), "UTF-8"))
                    }
                }
                put("Referer", safeRef)
                runCatching { android.net.Uri.parse(referer) }.getOrNull()?.let { uri ->
                    if (!uri.scheme.isNullOrBlank() && !uri.host.isNullOrBlank()) {
                        put("Origin", "${uri.scheme}://${uri.host}")
                    }
                }
            }
            if (!cookie.isNullOrBlank()) {
                put("Cookie", cookie)
            }
        }
        val okHttpFactory = OkHttpDataSource.Factory(OkHttpClient())
            .setDefaultRequestProperties(headers)
        val dataSourceFactory = DefaultDataSource.Factory(context, okHttpFactory)

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setPreferredTextLanguage("ar")
                    .build()
                setMediaItem(buildMediaItem())
                playWhenReady = true
                prepare()
            }
    }

    LaunchedEffect(tmdbId, season, episode, tmdbApiKey, wyzieApiKey, subdlApiKey, openSubtitlesApiKey, embeddedSubtitleUrl) {
        val list = mutableListOf<ArabicSubtitleOption>()
        if (embeddedSubtitleUrl.isNotBlank()) {
            val lowSub = embeddedSubtitleUrl.lowercase()
            val looksArabic = lowSub.contains("/ar") || lowSub.contains("lang=ar") ||
                lowSub.contains("arabic") || lowSub.contains("_ar.") || lowSub.contains("-ar.")
            list.add(
                ArabicSubtitleOption(
                    id = "embedded",
                    url = embeddedSubtitleUrl,
                    label = if (looksArabic) "Provider Arabic Sub" else "AR (AI • Player Synced)",
                    isWebRelease = true,
                    isVtt = lowSub.contains(".vtt"),
                    isTranslatedFromEn = !looksArabic
                )
            )
        }
        if (tmdbId > 0 && (tmdbApiKey.isNotBlank() || wyzieApiKey.isNotBlank() || subdlApiKey.isNotBlank() || openSubtitlesApiKey.isNotBlank())) {
            list += subtitleService.fetchArabicSubtitles(
                tmdbId = tmdbId,
                mediaType = mediaType,
                season = season,
                episode = episode,
                tmdbApiKey = tmdbApiKey,
                wyzieApiKey = wyzieApiKey,
                subdlApiKey = subdlApiKey,
                openSubtitlesApiKey = openSubtitlesApiKey,
                title = title
            )
        }
        var deduped = subtitleService.filterValidSubtitles(list.distinctBy { it.url }, episode, openSubtitlesApiKey)
        if (deduped.isEmpty() && !isAkwamStream) {
            val embeddedEn = if (isHlsStream) {
                autoSyncAligner.fetchFullHlsEnglishSubtitleText(streamUrl, referer)
            } else null

            if (!embeddedEn.isNullOrBlank()) {
                val hlsKey = "hls_en:$streamUrl"
                subtitleService.cachePreExtracted("$hlsKey|$episode", embeddedEn)
                deduped = listOf(
                    ArabicSubtitleOption(
                        id = "hls_en_ai",
                        url = hlsKey,
                        label = "AR (AI • Stream Synced)",
                        isWebRelease = true,
                        isTranslatedFromEn = true
                    )
                )
            } else if (tmdbId > 0) {
                val enFallback = subtitleService.fetchEnglishSubtitleFallback(
                    tmdbId = tmdbId,
                    mediaType = mediaType,
                    season = season,
                    episode = episode,
                    tmdbApiKey = tmdbApiKey,
                    subdlApiKey = subdlApiKey,
                    title = title
                )
                deduped = subtitleService.filterValidSubtitles(enFallback, episode, openSubtitlesApiKey)
            }
        }
        if (!isAkwamStream && isHlsStream && deduped.size > 1) {
            val best = autoSyncAligner.findBestMatchingSubtitle(streamUrl, referer, deduped) { opt ->
                val uri = subtitleService.downloadAndSyncSrt(
                    context = context,
                    subtitleUrl = opt.url,
                    subtitleFps = opt.fps,
                    videoFps = videoFps,
                    offsetMs = 0L,
                    isVtt = opt.isVtt,
                    openSubtitlesApiKey = openSubtitlesApiKey,
                    episode = episode
                )
                uri?.path?.let { p -> runCatching { File(p).readText(Charsets.UTF_8) }.getOrNull() }
            }
            if (best != null && !userPickedSub) {
                selectedSubIndex = best.index
                subOffsetMs = best.offsetMs
                autoSyncedSubUrl = deduped[best.index].url
                autoSyncLabel = if (best.offsetMs == 0L) "In Sync" else String.format(Locale.US, "Synced %+.1fs", best.offsetMs / 1000.0)
            }
        }
        subtitleOptions = deduped
    }

    LaunchedEffect(subtitlesEnabled, exoPlayer) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
            .build()
    }

    LaunchedEffect(subtitleOptions, selectedSubIndex, subOffsetMs, videoFps) {
        val option = subtitleOptions.getOrNull(selectedSubIndex) ?: return@LaunchedEffect
        val localUri = subtitleService.downloadAndSyncSrt(
            context = context,
            subtitleUrl = option.url,
            subtitleFps = option.fps,
            videoFps = videoFps,
            offsetMs = subOffsetMs,
            isVtt = option.isVtt,
            openSubtitlesApiKey = openSubtitlesApiKey,
            episode = episode,
            geminiApiKey = geminiApiKey,
            translateFromEn = option.isTranslatedFromEn
        )
        if (localUri == null) {
            if (!userPickedSub && selectedSubIndex + 1 < subtitleOptions.size) {
                selectedSubIndex++
            } else if (userPickedSub) {
                autoSyncLabel = "Sub Failed"
            }
            return@LaunchedEffect
        }

        localUri.path?.let { p ->
            runCatching { File(p).readText(Charsets.UTF_8) }.getOrNull()?.let { txt ->
                lastLocalSubText = txt
                if (subOffsetMs == 0L && autoSyncedSubUrl != option.url && isHlsStream) {
                    autoSyncedSubUrl = option.url
                    when (val res = autoSyncAligner.alignWithStreamReference(streamUrl, referer, txt)) {
                        is AutoSyncResult.Aligned -> {
                            if (res.offsetMs != 0L) {
                                subOffsetMs = res.offsetMs
                                autoSyncLabel = String.format(Locale.US, "Synced %+.1fs", res.offsetMs / 1000.0)
                                return@LaunchedEffect
                            } else {
                                autoSyncLabel = "In Sync"
                            }
                        }
                        AutoSyncResult.NoReferenceTrack -> autoSyncLabel = "AutoSync"
                        AutoSyncResult.LowConfidence -> autoSyncLabel = "AutoSync"
                    }
                }
            }
        }

        val mime = if (option.isVtt && !option.isTranslatedFromEn) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
        val subConfig = MediaItem.SubtitleConfiguration.Builder(localUri)
            .setMimeType(mime)
            .setLanguage("ar")
            .setLabel("Arabic")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()

        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val wasPlaying = exoPlayer.playWhenReady
        exoPlayer.setMediaItem(buildMediaItem(subConfig), pos)
        exoPlayer.playWhenReady = wasPlaying
        exoPlayer.prepare()
    }

    fun advanceToNextCandidate(): Boolean {
        val failedCandidate = availableCandidates.firstOrNull { candidate ->
            title.contains(candidate.label)
        }
        val failedUrl = failedCandidate?.url ?: streamUrl
        failedSourceUrls = failedSourceUrls + failedUrl
        val failedIndex = failedCandidate?.let(availableCandidates::indexOf) ?: -1
        val nextCandidate = if (failedIndex >= 0) {
            availableCandidates.drop(failedIndex + 1).firstOrNull {
                it.url !in failedSourceUrls && it.url != streamUrl
            }
        } else {
            availableCandidates.firstOrNull {
                it.url !in failedSourceUrls && it.url != streamUrl
            }
        }
        return if (nextCandidate != null && onSelectCandidate != null) {
            playerError = null
            onSelectCandidate(nextCandidate, failedSourceUrls)
            true
        } else {
            false
        }
    }

    LaunchedEffect(streamUrl, exoPlayer) {
        kotlinx.coroutines.delay(9_000)
        val stuckAtZero = exoPlayer.currentPosition <= 0L &&
            (exoPlayer.playbackState == Player.STATE_BUFFERING ||
                exoPlayer.playbackState == Player.STATE_IDLE ||
                exoPlayer.duration <= 0L)
        if (stuckAtZero) {
            advanceToNextCandidate()
        }
    }

    DisposableEffect(exoPlayer, availableCandidates, title, onSelectCandidate, failedSourceUrls) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val rootCause = generateSequence<Throwable>(error) { it.cause }.lastOrNull()
                if (!advanceToNextCandidate()) {
                    playerError = "${error.errorCodeName}: ${rootCause?.localizedMessage ?: error.localizedMessage ?: "Playback failed"}"
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                val detected = exoPlayer.videoFormat?.frameRate ?: 0f
                if (detected > 1f && videoFps <= 1f) {
                    videoFps = detected
                }
            }
        }
        exoPlayer.addListener(listener)

        activity?.let { act ->
            val window = act.window
            WindowCompat.getInsetsController(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }

        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            activity?.let { act ->
                val window = act.window
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    subtitleView?.apply {
                        visibility = if (subtitlesEnabled) android.view.View.VISIBLE else android.view.View.GONE
                        setApplyEmbeddedStyles(false)
                        setApplyEmbeddedFontSizes(false)
                        setStyle(subtitleStyles[subStyleIndex].second)
                        setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subFontSizeSp)
                        setBottomPaddingFraction(0.08f)
                    }
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
                view.subtitleView?.apply {
                    visibility = if (subtitlesEnabled) android.view.View.VISIBLE else android.view.View.GONE
                    setApplyEmbeddedStyles(false)
                    setApplyEmbeddedFontSizes(false)
                    setStyle(subtitleStyles[subStyleIndex].second)
                    setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subFontSizeSp)
                    setBottomPaddingFraction(0.08f)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top overlay bar with Back button, Title, and Arabic Subtitle Sync Controls
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                if (availableCandidates.size > 1 && onSelectCandidate != null) {
                    Box {
                        Surface(
                            color = ElectricViolet.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable { showSourceMenu = true }
                        ) {
                            Text(
                                text = "Sources (${availableCandidates.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showSourceMenu,
                            onDismissRequest = { showSourceMenu = false },
                            modifier = Modifier.background(DarkSlate)
                        ) {
                            availableCandidates.forEach { cand ->
                                val isCurrent = cand.url == streamUrl || title.endsWith("• ${cand.label}")
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = cand.label,
                                            color = if (isCurrent) SoftCyan else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        showSourceMenu = false
                                        onSelectCandidate(cand, failedSourceUrls)
                                    }
                                )
                            }
                        }
                    }
                }

                if (mediaType == MediaType.TV && onNextEpisode != null) {
                    Surface(
                        color = ElectricViolet,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { onNextEpisode() }
                    ) {
                        Text(
                            text = "Next Ep ▶",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }

                if (subtitleOptions.isNotEmpty()) {
                    Surface(
                        color = DarkSlate.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { subOffsetMs -= 100L }
                    ) {
                        Text(
                            text = "-0.1s",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    Box {
                        val offsetText = if (subOffsetMs == 0L) "" else String.format(Locale.US, " (%+.1fs)", subOffsetMs / 1000.0)
                        Surface(
                            color = if (subtitlesEnabled) SoftCyan.copy(alpha = 0.25f) else DarkSlate.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable { showSubMenu = true }
                        ) {
                            Text(
                                text = if (subtitlesEnabled) "AR #${selectedSubIndex + 1}$offsetText" else "AR: Off",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (subtitlesEnabled) SoftCyan else TextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showSubMenu,
                            onDismissRequest = { showSubMenu = false },
                            modifier = Modifier.background(DarkSlate)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (subtitlesEnabled) "Turn Subtitles Off" else "Turn Subtitles On",
                                        color = if (subtitlesEnabled) TextSecondary else SoftCyan
                                    )
                                },
                                onClick = {
                                    subtitlesEnabled = !subtitlesEnabled
                                    onSubtitleEnabledChange(subtitlesEnabled)
                                    showSubMenu = false
                                }
                            )
                            subtitleOptions.take(8).forEachIndexed { idx, opt ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${idx + 1}. ${opt.label}",
                                            color = if (subtitlesEnabled && idx == selectedSubIndex) SoftCyan else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        showSubMenu = false
                                        subtitlesEnabled = true
                                        onSubtitleEnabledChange(true)
                                        userPickedSub = true
                                        autoSyncedSubUrl = ""
                                        selectedSubIndex = idx
                                        subOffsetMs = 0L
                                    }
                                )
                            }
                        }
                    }

                    Surface(
                        color = DarkSlate.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { subOffsetMs += 100L }
                    ) {
                        Text(
                            text = "+0.1s",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    Surface(
                        color = ElectricViolet.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable {
                            if (lastLocalSubText.isBlank()) return@clickable
                            autoSyncLabel = "Syncing..."
                            scope.launch {
                                when (val res = autoSyncAligner.alignWithStreamReference(streamUrl, referer, lastLocalSubText)) {
                                    is AutoSyncResult.Aligned -> {
                                        subOffsetMs += res.offsetMs
                                        autoSyncLabel = String.format(Locale.US, "Synced %+.1fs", subOffsetMs / 1000.0)
                                    }
                                    AutoSyncResult.NoReferenceTrack -> autoSyncLabel = "No Ref"
                                    AutoSyncResult.LowConfidence -> autoSyncLabel = "Low Match"
                                }
                            }
                        }
                    ) {
                        Text(
                            text = autoSyncLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    Box {
                        Surface(
                            color = DarkSlate.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable { showSubStyleMenu = true }
                        ) {
                            Text(
                                text = "Aa",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showSubStyleMenu,
                            onDismissRequest = { showSubStyleMenu = false },
                            modifier = Modifier.background(DarkSlate)
                        ) {
                            subtitleStyles.forEachIndexed { idx, (name, _) ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = name,
                                            color = if (idx == subStyleIndex) SoftCyan else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        subStyleIndex = idx
                                        showSubStyleMenu = false
                                    }
                                )
                            }
                            listOf(16f to "Size: Small", 20f to "Size: Medium", 24f to "Size: Large", 28f to "Size: XL").forEach { (sp, label) ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = label,
                                            color = if (subFontSizeSp == sp) SoftCyan else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        subFontSizeSp = sp
                                        showSubStyleMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        playerError?.let { err ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.85f))
                    .padding(24.dp)
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row {
                    Button(
                        onClick = onBack,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
                    ) {
                        Text("Close")
                    }
                    if (onOpenInWebFallback != null) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Button(onClick = onOpenInWebFallback) {
                            Text("Open Web")
                        }
                    }
                }
            }
        }
    }
}
