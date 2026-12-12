package com.mythos.app.ui.player

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.media.AudioManager
import android.util.TypedValue
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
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
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.mythos.app.data.api.ArabicSubtitleOption
import com.mythos.app.data.api.AudioSubtitleJobState
import com.mythos.app.data.api.AudioSubtitleWorkerClient
import com.mythos.app.data.api.AutoSyncAligner
import com.mythos.app.data.api.AutoSyncResult
import com.mythos.app.data.api.SubtitleService
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.data.model.MediaType
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.MythosTokens
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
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
    audioWorkerUrl: String = "",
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
    var styleConfig by remember { mutableStateOf(SubtitleStyleConfig()) }
    var showSubSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPosMs by remember(streamUrl) { mutableLongStateOf(0L) }
    var bufferedPosMs by remember(streamUrl) { mutableLongStateOf(0L) }
    var durationMs by remember(streamUrl) { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var is2xBoost by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var gestureFeedback by remember { mutableStateOf<String?>(null) }
    var brightnessLevel by remember { mutableFloatStateOf(0.5f) }
    var isTranslatingEn by remember(streamUrl) { mutableStateOf(false) }
    var audioJobState by remember(streamUrl) { mutableStateOf<AudioSubtitleJobState?>(null) }
    var audioJobRequestNonce by remember(streamUrl) { mutableIntStateOf(0) }
    var audioJobTriggeredAuto by remember(streamUrl) { mutableStateOf(false) }
    var audioJobErrorDismissed by remember(streamUrl) { mutableStateOf(false) }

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
        val playerOkHttp = OkHttpClient.Builder()
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val okHttpFactory = OkHttpDataSource.Factory(playerOkHttp)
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

    LaunchedEffect(audioJobRequestNonce, streamUrl, audioWorkerUrl) {
        if (audioJobRequestNonce <= 0 || audioWorkerUrl.isBlank()) return@LaunchedEffect
        audioJobErrorDismissed = false
        val previousFailedId = audioJobState?.takeIf { it.status == "failed" }?.jobId
        val startResult = if (!previousFailedId.isNullOrBlank()) {
            AudioSubtitleWorkerClient.retryJob(audioWorkerUrl, previousFailedId)
        } else {
            AudioSubtitleWorkerClient.enqueueJob(
                workerUrl = audioWorkerUrl,
                streamUrl = streamUrl,
                referer = referer,
                tmdbId = tmdbId,
                mediaType = mediaType,
                season = season,
                episode = episode,
                geminiApiKey = geminiApiKey
            )
        }

        var current = startResult.getOrElse { err ->
            audioJobState = AudioSubtitleJobState(
                jobId = previousFailedId.orEmpty(),
                status = "failed",
                progress = 0,
                stage = "error",
                error = err.message ?: "Failed to start audio subtitle job"
            )
            return@LaunchedEffect
        }
        audioJobState = current

        var pollFailures = 0
        while (!current.isTerminal) {
            delay(2000L)
            val pollResult = AudioSubtitleWorkerClient.getJobStatus(audioWorkerUrl, current.jobId)
            val next = pollResult.getOrNull()
            if (next == null) {
                pollFailures++
                if (pollFailures >= 3) {
                    val err = pollResult.exceptionOrNull()
                    audioJobState = current.copy(
                        status = "failed",
                        stage = "error",
                        error = err?.message ?: "Lost connection to subtitle worker"
                    )
                    return@LaunchedEffect
                }
                continue
            }
            pollFailures = 0
            current = next
            audioJobState = current
        }

        if (current.status == "completed" && !current.arSrtUrl.isNullOrBlank()) {
            val aiSyncedOption = ArabicSubtitleOption(
                id = "ai_audio_synced",
                url = current.arSrtUrl!!,
                label = "Arabic (AI, synced)",
                isWebRelease = true,
                isVtt = false,
                isTranslatedFromEn = false
            )
            subtitleOptions = listOf(aiSyncedOption) + subtitleOptions.filterNot { it.id == "ai_audio_synced" }
            selectedSubIndex = 0
            subOffsetMs = 0L
            autoSyncedSubUrl = aiSyncedOption.url
            autoSyncLabel = "Audio Synced"
            subtitlesEnabled = true
            onSubtitleEnabledChange(true)
        }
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
        kotlinx.coroutines.delay(18_000)
        val stuckAtZero = exoPlayer.currentPosition <= 0L &&
            (exoPlayer.playbackState == Player.STATE_BUFFERING ||
                exoPlayer.playbackState == Player.STATE_IDLE)
        if (stuckAtZero) {
            advanceToNextCandidate()
        }
    }

    val playbackPrefs = remember(context) { context.getSharedPreferences("mythos_playback", Context.MODE_PRIVATE) }
    val posKey = remember(tmdbId, mediaType, season, episode) {
        "pos_${tmdbId}_${mediaType.name}_${season}_${episode}"
    }
    val subOffsetKey = remember(tmdbId, mediaType) { "suboff_${tmdbId}_${mediaType.name}" }
    var restoredSavedPos by remember(streamUrl) { mutableStateOf(false) }

    LaunchedEffect(subOffsetKey) {
        if (tmdbId > 0) {
            val saved = playbackPrefs.getLong(subOffsetKey, 0L)
            if (saved != 0L) subOffsetMs = saved
        }
    }

    LaunchedEffect(subOffsetMs, subOffsetKey) {
        if (tmdbId > 0) {
            playbackPrefs.edit().putLong(subOffsetKey, subOffsetMs).apply()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            isPlaying = exoPlayer.isPlaying
            isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING
            if (!isScrubbing) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            bufferedPosMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            kotlinx.coroutines.delay(400L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, isScrubbing, showSubSheet, showSettingsSheet) {
        if (controlsVisible && isPlaying && !isScrubbing && !showSubSheet && !showSettingsSheet) {
            kotlinx.coroutines.delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(gestureFeedback) {
        if (gestureFeedback != null) {
            kotlinx.coroutines.delay(900L)
            gestureFeedback = null
        }
    }

    LaunchedEffect(playbackSpeed, is2xBoost, exoPlayer) {
        exoPlayer.setPlaybackSpeed(if (is2xBoost) 2.0f else playbackSpeed)
    }

    DisposableEffect(exoPlayer, availableCandidates, title, onSelectCandidate, failedSourceUrls) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val rootCause = generateSequence<Throwable>(error) { it.cause }.lastOrNull()
                val detail = rootCause?.localizedMessage ?: error.localizedMessage ?: error.errorCodeName
                if (advanceToNextCandidate()) {
                    gestureFeedback = "Source failed ($detail), switching..."
                } else {
                    playerError = "${error.errorCodeName}: $detail"
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                isPlaying = exoPlayer.isPlaying
                if (playbackState == Player.STATE_READY && !restoredSavedPos && tmdbId > 0) {
                    restoredSavedPos = true
                    val saved = playbackPrefs.getLong(posKey, 0L)
                    val dur = exoPlayer.duration
                    if (saved > 15_000L && (dur <= 0L || saved < dur - 15_000L)) {
                        exoPlayer.seekTo(saved)
                        gestureFeedback = "Resumed from ${formatPlayerTime(saved)}"
                    }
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

        val noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    exoPlayer.pause()
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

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
            if (tmdbId > 0 && exoPlayer.currentPosition > 10_000L) {
                playbackPrefs.edit().putLong(posKey, exoPlayer.currentPosition).apply()
            }
            runCatching { context.unregisterReceiver(noisyReceiver) }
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

    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    this.resizeMode = resizeMode
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    subtitleView?.apply {
                        visibility = if (subtitlesEnabled) android.view.View.VISIBLE else android.view.View.GONE
                        setApplyEmbeddedStyles(false)
                        setApplyEmbeddedFontSizes(false)
                        setStyle(styleConfig.toCaptionStyle())
                        setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, styleConfig.fontSizeSp)
                        setBottomPaddingFraction(styleConfig.bottomFraction)
                    }
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
                if (view.resizeMode != resizeMode) {
                    view.resizeMode = resizeMode
                }
                view.subtitleView?.apply {
                    visibility = if (subtitlesEnabled) android.view.View.VISIBLE else android.view.View.GONE
                    setApplyEmbeddedStyles(false)
                    setApplyEmbeddedFontSizes(false)
                    setStyle(styleConfig.toCaptionStyle())
                    setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, styleConfig.fontSizeSp)
                    setBottomPaddingFraction(styleConfig.bottomFraction)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture layer: tap to toggle controls, double-tap +/-10s, long-press 2x, vertical swipe brightness/volume
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(exoPlayer) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            val isRight = offset.x > size.width / 2f
                            val delta = if (isRight) 10_000L else -10_000L
                            val target = (exoPlayer.currentPosition + delta).coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                            exoPlayer.seekTo(target)
                            currentPosMs = target
                            gestureFeedback = if (isRight) "+10s" else "-10s"
                        },
                        onLongPress = {
                            is2xBoost = true
                            gestureFeedback = "2x Speed"
                        },
                        onPress = {
                            tryAwaitRelease()
                            is2xBoost = false
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val isLeft = change.position.x < size.width / 2f
                        val deltaRatio = -dragAmount / size.height.coerceAtLeast(1)
                        if (isLeft) {
                            brightnessLevel = (brightnessLevel + deltaRatio).coerceIn(0.05f, 1.0f)
                            activity?.window?.let { win ->
                                val lp = win.attributes
                                lp.screenBrightness = brightnessLevel
                                win.attributes = lp
                            }
                            gestureFeedback = "Brightness ${(brightnessLevel * 100).toInt()}%"
                        } else {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val step = if (dragAmount < 0) 1 else -1
                            val nextVol = (curVol + step).coerceIn(0, maxVol)
                            if (kotlin.math.abs(dragAmount) > 12f) {
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                gestureFeedback = "Volume ${(nextVol * 100 / maxVol)}%"
                            }
                        }
                    }
                }
        )

        // Branded Buffering Indicator
        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                color = MythosTokens.primary,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp)
            )
        }

        // Gesture / Resume feedback pill
        AnimatedVisibility(
            visible = gestureFeedback != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 110.dp)
        ) {
            Surface(
                color = MythosTokens.background.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MythosTokens.primary.copy(alpha = 0.6f))
            ) {
                Text(
                    text = gestureFeedback.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MythosTokens.textPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Custom Branded Player Overlay
        AnimatedVisibility(
            visible = controlsVisible && playerError == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MythosTokens.background.copy(alpha = 0.78f),
                                Color.Transparent,
                                Color.Transparent,
                                MythosTokens.background.copy(alpha = 0.88f)
                            )
                        )
                    )
                    .safeDrawingPadding()
            ) {
                // Top Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MythosTokens.textPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MythosTokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = if (subtitlesEnabled && subtitleOptions.isNotEmpty()) MythosTokens.primary.copy(alpha = 0.25f) else MythosTokens.surface.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (subtitlesEnabled && subtitleOptions.isNotEmpty()) MythosTokens.primary else MythosTokens.outline),
                            modifier = Modifier.clickable { showSubSheet = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Subtitles,
                                    contentDescription = "Subtitles",
                                    tint = if (subtitlesEnabled && subtitleOptions.isNotEmpty()) MythosTokens.primaryLight else MythosTokens.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (subtitlesEnabled && subtitleOptions.isNotEmpty()) "Subtitles" else "Sub: Off",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MythosTokens.textPrimary
                                )
                            }
                        }

                        Surface(
                            color = MythosTokens.surface.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MythosTokens.outline),
                            modifier = Modifier.clickable { showSettingsSheet = true }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Playback Settings",
                                tint = MythosTokens.textPrimary,
                                modifier = Modifier.padding(8.dp).size(18.dp)
                            )
                        }
                    }
                }

                // Center Play / Pause / Skip 10s
                if (!isBuffering) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        IconButton(
                            onClick = {
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                currentPosMs = target
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MythosTokens.surface.copy(alpha = 0.65f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay10,
                                contentDescription = "Rewind 10 seconds",
                                tint = MythosTokens.textPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(MythosTokens.brandGradient)
                                .clickable {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    isPlaying = exoPlayer.isPlaying
                                }
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = MythosTokens.textPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(exoPlayer.duration.coerceAtLeast(0L))
                                exoPlayer.seekTo(target)
                                currentPosMs = target
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MythosTokens.surface.copy(alpha = 0.65f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward10,
                                contentDescription = "Forward 10 seconds",
                                tint = MythosTokens.textPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                // Bottom Seek Bar + Times + Next Episode
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    val safeDuration = durationMs.coerceAtLeast(1L).toFloat()
                    val sliderValue = (if (isScrubbing) scrubPosMs else currentPosMs).toFloat().coerceIn(0f, safeDuration)
                    Slider(
                        value = sliderValue,
                        onValueChange = {
                            isScrubbing = true
                            scrubPosMs = it.toLong()
                        },
                        onValueChangeFinished = {
                            exoPlayer.seekTo(scrubPosMs)
                            currentPosMs = scrubPosMs
                            isScrubbing = false
                        },
                        valueRange = 0f..safeDuration,
                        colors = SliderDefaults.colors(
                            thumbColor = MythosTokens.primaryLight,
                            activeTrackColor = MythosTokens.primary,
                            inactiveTrackColor = MythosTokens.textSecondary.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val shownPos = if (isScrubbing) scrubPosMs else currentPosMs
                        val remaining = (durationMs - shownPos).coerceAtLeast(0L)
                        Text(
                            text = "${formatPlayerTime(shownPos)}  /  -${formatPlayerTime(remaining)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MythosTokens.textPrimary
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (availableCandidates.size > 1 && onSelectCandidate != null) {
                                Surface(
                                    color = MythosTokens.surfaceElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MythosTokens.outline),
                                    modifier = Modifier.clickable { showSettingsSheet = true }
                                ) {
                                    Text(
                                        text = "Sources (${availableCandidates.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MythosTokens.textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            if (mediaType == MediaType.TV && onNextEpisode != null) {
                                Surface(
                                    color = MythosTokens.primary,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.clickable { onNextEpisode() }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "Next Ep",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MythosTokens.textPrimary
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Icon(
                                            imageVector = Icons.Default.SkipNext,
                                            contentDescription = null,
                                            tint = MythosTokens.textPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showSubSheet) {
            SubtitleSettingsSheet(
                subtitlesEnabled = subtitlesEnabled,
                subtitleOptions = subtitleOptions,
                selectedSubIndex = selectedSubIndex,
                subOffsetMs = subOffsetMs,
                autoSyncLabel = autoSyncLabel,
                styleConfig = styleConfig,
                audioWorkerUrl = audioWorkerUrl,
                audioJobState = audioJobState,
                isTranslatingEn = isTranslatingEn,
                onDismiss = { showSubSheet = false },
                onToggleEnabled = { enabled ->
                    subtitlesEnabled = enabled
                    onSubtitleEnabledChange(enabled)
                },
                onSelectTrack = { idx ->
                    userPickedSub = true
                    autoSyncedSubUrl = ""
                    selectedSubIndex = idx
                    subOffsetMs = 0L
                },
                onOffsetDelta = { delta -> subOffsetMs += delta },
                onResetOffset = { subOffsetMs = 0L },
                onAutoSync = {
                    if (lastLocalSubText.isNotBlank()) {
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
                },
                onGenerateFromAudio = {
                    showSubSheet = false
                    if (audioWorkerUrl.isBlank()) {
                        audioJobErrorDismissed = false
                        audioJobState = AudioSubtitleJobState(
                            jobId = "",
                            status = "failed",
                            progress = 0,
                            stage = "config",
                            error = "Set Worker URL in Settings (e.g. http://<PC-IP>:8765)"
                        )
                    } else if (audioJobState == null || audioJobState?.isTerminal == true) {
                        audioJobRequestNonce++
                    }
                },
                onStopAudioGeneration = {
                    audioJobRequestNonce = 0
                    audioJobState = null
                },
                onTranslateEnglishToArabic = {
                    if (!isTranslatingEn) {
                        isTranslatingEn = true
                        showSubSheet = false
                        gestureFeedback = "Searching English subtitles..."
                        scope.launch {
                            val embeddedEn = if (isHlsStream) {
                                autoSyncAligner.fetchFullHlsEnglishSubtitleText(streamUrl, referer)
                            } else null

                            val newOptions = if (!embeddedEn.isNullOrBlank()) {
                                val hlsKey = "hls_en:$streamUrl"
                                subtitleService.cachePreExtracted("$hlsKey|$episode", embeddedEn)
                                listOf(
                                    ArabicSubtitleOption(
                                        id = "hls_en_ai_manual",
                                        url = hlsKey,
                                        label = "AR (AI • Stream English)",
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
                                subtitleService.filterValidSubtitles(enFallback, episode, openSubtitlesApiKey)
                            } else {
                                emptyList()
                            }

                            if (newOptions.isNotEmpty()) {
                                val existingUrls = newOptions.map { it.url }.toSet()
                                subtitleOptions = newOptions + subtitleOptions.filterNot { it.url in existingUrls }
                                userPickedSub = true
                                autoSyncedSubUrl = ""
                                selectedSubIndex = 0
                                subOffsetMs = 0L
                                subtitlesEnabled = true
                                onSubtitleEnabledChange(true)
                                gestureFeedback = "Translating English to Arabic..."
                            } else {
                                gestureFeedback = "No English subtitles found"
                            }
                            isTranslatingEn = false
                        }
                    }
                },
                onStyleChange = { styleConfig = it }
            )
        }

        if (showSettingsSheet) {
            PlayerSettingsSheet(
                playbackSpeed = playbackSpeed,
                resizeMode = resizeMode,
                candidates = availableCandidates,
                failedSourceUrls = failedSourceUrls,
                currentTitle = title,
                onDismiss = { showSettingsSheet = false },
                onSelectSpeed = { playbackSpeed = it },
                onSelectResizeMode = { resizeMode = it },
                onSelectCandidate = { cand ->
                    showSettingsSheet = false
                    onSelectCandidate?.invoke(cand, failedSourceUrls)
                }
            )
        }

        audioJobState?.let { job ->
            if (job.status == "queued" || job.status == "running") {
                Surface(
                    color = DarkSlate.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 64.dp, end = 16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Generating subtitles... ${job.progress}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = SoftCyan
                        )
                        Surface(
                            color = MythosTokens.error.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.clickable {
                                audioJobRequestNonce = 0
                                audioJobState = null
                            }
                        ) {
                            Text(
                                text = "Stop",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFF8A80),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            } else if (job.status == "failed" && !audioJobErrorDismissed) {
                Surface(
                    color = DarkSlate.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 64.dp, end = 16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (job.stage == "config") job.error ?: "Set Worker URL in Settings" else "Subtitles failed: ${job.error ?: "Unknown error"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFF8A80),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(220.dp)
                        )
                        if (job.stage != "config") {
                            Surface(
                                color = ElectricViolet,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.clickable { audioJobRequestNonce++ }
                            ) {
                                Text(
                                    text = "Retry",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier
                                .clickable { audioJobErrorDismissed = true }
                                .padding(horizontal = 4.dp)
                        )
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

private fun formatPlayerTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
