package com.mythos.app.ui.player

import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import com.mythos.app.data.api.ArabicSubtitleOption
import com.mythos.app.data.api.AudioSubtitleJobState
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.ui.theme.MythosTokens
import java.util.Locale

data class SubtitleStyleConfig(
    val colorIndex: Int = 0, // 0=White, 1=Yellow, 2=VioletGlow
    val bgAlphaIndex: Int = 1, // 0=0%, 1=65%, 2=85%
    val edgeTypeIndex: Int = 0, // 0=Outline, 1=DropShadow, 2=None
    val fontSizeSp: Float = 20f,
    val bottomFraction: Float = 0.08f
) {
    @OptIn(UnstableApi::class)
    fun toCaptionStyle(): CaptionStyleCompat {
        val fg = when (colorIndex) {
            1 -> AndroidColor.rgb(255, 213, 79)
            2 -> AndroidColor.rgb(196, 181, 253)
            else -> AndroidColor.WHITE
        }
        val bg = when (bgAlphaIndex) {
            1 -> AndroidColor.argb(165, 10, 10, 15)
            2 -> AndroidColor.argb(215, 10, 10, 15)
            else -> AndroidColor.TRANSPARENT
        }
        val edge = when (edgeTypeIndex) {
            1 -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
            2 -> CaptionStyleCompat.EDGE_TYPE_NONE
            else -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
        }
        return CaptionStyleCompat(
            fg,
            bg,
            AndroidColor.TRANSPARENT,
            edge,
            AndroidColor.BLACK,
            Typeface.DEFAULT_BOLD
        )
    }

    fun composeTextColor(): Color = when (colorIndex) {
        1 -> Color(0xFFFFD54F)
        2 -> Color(0xFFC4B5FD)
        else -> Color.White
    }

    fun composeBgColor(): Color = when (bgAlphaIndex) {
        1 -> Color(0xA50A0A0F)
        2 -> Color(0xD70A0A0F)
        else -> Color.Transparent
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubtitleSettingsSheet(
    subtitlesEnabled: Boolean,
    subtitleOptions: List<ArabicSubtitleOption>,
    selectedSubIndex: Int,
    subOffsetMs: Long,
    autoSyncLabel: String,
    styleConfig: SubtitleStyleConfig,
    audioWorkerUrl: String,
    audioJobState: AudioSubtitleJobState?,
    isTranslatingEn: Boolean = false,
    onDismiss: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectTrack: (Int) -> Unit,
    onOffsetDelta: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onAutoSync: () -> Unit,
    onGenerateFromAudio: () -> Unit,
    onStopAudioGeneration: () -> Unit = {},
    onTranslateEnglishToArabic: () -> Unit = {},
    onStyleChange: (SubtitleStyleConfig) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MythosTokens.surface,
        contentColor = MythosTokens.textPrimary
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Subtitles, contentDescription = null, tint = MythosTokens.primaryLight)
                Text("Subtitles & Sync", style = MaterialTheme.typography.headlineSmall)
            }

            // Generate from audio button
            val isBusy = audioJobState != null && !audioJobState.isTerminal
            Surface(
                color = if (isBusy) MythosTokens.error.copy(alpha = 0.14f) else MythosTokens.primary.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (isBusy) MythosTokens.error.copy(alpha = 0.5f) else MythosTokens.primary.copy(alpha = 0.5f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (isBusy) onStopAudioGeneration() else onGenerateFromAudio()
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (isBusy) MythosTokens.error else MythosTokens.primaryLight,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = when {
                                    audioWorkerUrl.isBlank() -> "Generate subtitles from audio (Set Worker URL)"
                                    isBusy -> "Stop generating subtitles (${audioJobState!!.progress}%)"
                                    audioJobState?.status == "failed" -> "Retry generate subtitles from audio"
                                    else -> "Generate subtitles from audio"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MythosTokens.textPrimary
                            )
                            Text(
                                text = if (isBusy) "Tap to stop • ${audioJobState?.stage.orEmpty()}" else "Uses speech timestamps for accurate Arabic sync",
                                style = MaterialTheme.typography.bodySmall,
                                color = MythosTokens.textSecondary
                            )
                        }
                    }
                }
            }

            // Translate English subtitle to Arabic button
            Surface(
                color = MythosTokens.surfaceElevated,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MythosTokens.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isTranslatingEn) { onTranslateEnglishToArabic() }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Translate,
                        contentDescription = null,
                        tint = MythosTokens.primaryLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = if (isTranslatingEn) "Translating English subtitles..." else "Translate English subtitle to Arabic",
                            style = MaterialTheme.typography.titleMedium,
                            color = MythosTokens.textPrimary
                        )
                        Text(
                            text = "Fetches English track (stream or providers) and translates to Arabic",
                            style = MaterialTheme.typography.bodySmall,
                            color = MythosTokens.textSecondary
                        )
                    }
                }
            }

            // Track selector
            Text("Subtitle Tracks", style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TrackRow(
                    label = "Off",
                    selected = !subtitlesEnabled,
                    onClick = { onToggleEnabled(false) }
                )
                subtitleOptions.take(20).forEachIndexed { idx, opt ->
                    TrackRow(
                        label = "${idx + 1}. ${opt.label}",
                        selected = subtitlesEnabled && idx == selectedSubIndex,
                        onClick = {
                            onToggleEnabled(true)
                            onSelectTrack(idx)
                        }
                    )
                }
            }

            HorizontalDivider(color = MythosTokens.outline)

            // Sync Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = String.format(Locale.US, "Sync Offset (%+.1fs)", subOffsetMs / 1000.0),
                    style = MaterialTheme.typography.titleMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallActionChip(text = autoSyncLabel, icon = Icons.Default.Sync, onClick = onAutoSync)
                    SmallActionChip(text = "Reset", icon = Icons.Default.RestartAlt, onClick = onResetOffset)
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                listOf(-500L to "-0.5s", -100L to "-0.1s", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, lbl) ->
                    Surface(
                        color = MythosTokens.surfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MythosTokens.outline),
                        modifier = Modifier.clickable { onOffsetDelta(delta) }
                    ) {
                        Text(
                            text = lbl,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MythosTokens.textPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MythosTokens.outline)

            // Live Preview + Styling
            Text("Subtitle Style", style = MaterialTheme.typography.titleMedium)

            // Live Arabic RTL Preview
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MythosTokens.background, RoundedCornerShape(12.dp))
                    .padding(vertical = 14.dp, horizontal = 12.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(
                        color = styleConfig.composeBgColor(),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "مرحباً بكم في ميثوس — معاينة الترجمة!",
                            color = styleConfig.composeTextColor(),
                            fontSize = styleConfig.fontSizeSp.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text("Size", style = MaterialTheme.typography.labelMedium, color = MythosTokens.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(16f to "Small", 20f to "Medium", 24f to "Large", 28f to "XL").forEach { (sp, label) ->
                    FilterChip(
                        selected = styleConfig.fontSizeSp == sp,
                        onClick = { onStyleChange(styleConfig.copy(fontSizeSp = sp)) },
                        label = { Text(label) },
                        colors = filterChipColors()
                    )
                }
            }

            Text("Color & Background", style = MaterialTheme.typography.labelMedium, color = MythosTokens.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "White", 1 to "Yellow", 2 to "Violet").forEach { (idx, label) ->
                    FilterChip(
                        selected = styleConfig.colorIndex == idx,
                        onClick = { onStyleChange(styleConfig.copy(colorIndex = idx)) },
                        label = { Text(label) },
                        colors = filterChipColors()
                    )
                }
                listOf(0 to "No Box", 1 to "Dark Box", 2 to "Solid Box").forEach { (idx, label) ->
                    FilterChip(
                        selected = styleConfig.bgAlphaIndex == idx,
                        onClick = { onStyleChange(styleConfig.copy(bgAlphaIndex = idx)) },
                        label = { Text(label) },
                        colors = filterChipColors()
                    )
                }
            }

            Text("Position", style = MaterialTheme.typography.labelMedium, color = MythosTokens.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.05f to "Low", 0.08f to "Default", 0.14f to "High").forEach { (frac, label) ->
                    FilterChip(
                        selected = styleConfig.bottomFraction == frac,
                        onClick = { onStyleChange(styleConfig.copy(bottomFraction = frac)) },
                        label = { Text(label) },
                        colors = filterChipColors()
                    )
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerSettingsSheet(
    playbackSpeed: Float,
    resizeMode: Int,
    candidates: List<StreamCandidate>,
    failedSourceUrls: Set<String>,
    currentTitle: String,
    onDismiss: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectResizeMode: (Int) -> Unit,
    onSelectCandidate: (StreamCandidate) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MythosTokens.surface,
        contentColor = MythosTokens.textPrimary
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp)
        ) {
            Text("Playback Settings", style = MaterialTheme.typography.headlineSmall)

            Text("Playback Speed", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                    FilterChip(
                        selected = playbackSpeed == spd,
                        onClick = { onSelectSpeed(spd) },
                        label = { Text("${spd}x") },
                        colors = filterChipColors()
                    )
                }
            }

            Text("Aspect Ratio", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit",
                    AspectRatioFrameLayout.RESIZE_MODE_FILL to "Stretch",
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom / Crop"
                ).forEach { (mode, label) ->
                    FilterChip(
                        selected = resizeMode == mode,
                        onClick = { onSelectResizeMode(mode) },
                        label = { Text(label) },
                        colors = filterChipColors()
                    )
                }
            }

            if (candidates.size > 1) {
                HorizontalDivider(color = MythosTokens.outline)
                Text("Stream Sources (${candidates.size})", style = MaterialTheme.typography.titleMedium)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    candidates.forEach { cand ->
                        val active = currentTitle.contains(cand.label)
                        val failed = cand.url in failedSourceUrls
                        TrackRow(
                            label = if (failed) "${cand.label} (Failed)" else cand.label,
                            selected = active,
                            onClick = { onSelectCandidate(cand) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) MythosTokens.primary.copy(alpha = 0.18f) else MythosTokens.surfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) MythosTokens.primary else MythosTokens.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) MythosTokens.primaryLight else MythosTokens.textPrimary,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = MythosTokens.primaryLight,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SmallActionChip(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        color = MythosTokens.surfaceElevated,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MythosTokens.outline),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MythosTokens.primaryLight, modifier = Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = MythosTokens.textPrimary)
        }
    }
}

@Composable
private fun filterChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MythosTokens.surfaceElevated,
    labelColor = MythosTokens.textSecondary,
    selectedContainerColor = MythosTokens.primary,
    selectedLabelColor = MythosTokens.textPrimary
)
