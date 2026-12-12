package com.mythos.app.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mythos.app.data.api.TmdbApiClient
import com.mythos.app.data.api.TmdbEpisodeDto
import com.mythos.app.data.extractor.OnDeviceStreamFetcher
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.MediaType
import com.mythos.app.data.plugin.MythosPlugin
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.ElevatedSlate
import com.mythos.app.ui.theme.ErrorRed
import com.mythos.app.ui.theme.OutlineSubtle
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaDetailSheet(
    item: MediaItem,
    isBookmarked: Boolean,
    tmdbApiKey: String,
    plugins: List<MythosPlugin>,
    onDismiss: () -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onPlayCandidate: (selected: StreamCandidate, allCandidates: List<StreamCandidate>, season: Int, episode: Int) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val streamFetcher = remember(context) { OnDeviceStreamFetcher(context) }
    val tmdbApi = remember(tmdbApiKey) { TmdbApiClient.create { tmdbApiKey } }

    var seasonCount by remember(item.id) { mutableIntStateOf(1) }
    var season by remember(item.id) { mutableIntStateOf(1) }
    var episode by remember(item.id) { mutableIntStateOf(1) }
    var synopsisExpanded by remember(item.id) { mutableStateOf(false) }
    var episodes by remember(item.id) { mutableStateOf<List<TmdbEpisodeDto>>(emptyList()) }
    var isLoadingEpisodes by remember(item.id) { mutableStateOf(false) }

    var isResolvingAutoPlay by remember(item.id) { mutableStateOf(false) }
    var foundCandidates by remember(item.id) { mutableStateOf<List<StreamCandidate>>(emptyList()) }
    var noStreamsFound by remember(item.id) { mutableStateOf(false) }

    LaunchedEffect(item.id, tmdbApiKey) {
        if (item.mediaType == MediaType.TV && tmdbApiKey.isNotBlank()) {
            runCatching { tmdbApi.getTvDetails(item.id) }.onSuccess { details ->
                seasonCount = details.numberOfSeasons.coerceAtLeast(1)
            }
        }
    }

    LaunchedEffect(item.id, season, tmdbApiKey) {
        if (item.mediaType == MediaType.TV && tmdbApiKey.isNotBlank()) {
            isLoadingEpisodes = true
            runCatching { tmdbApi.getTvSeason(item.id, season) }.onSuccess { resp ->
                episodes = resp.episodes
                if (episodes.isNotEmpty() && episodes.none { it.episodeNumber == episode }) {
                    episode = episodes.first().episodeNumber
                }
            }
            isLoadingEpisodes = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkSlate,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(DeepObsidian)
            ) {
                if (item.backdropUrl != null) {
                    AsyncImage(
                        model = item.backdropUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, DarkSlate)
                            )
                        )
                )

                Surface(
                    color = DeepObsidian.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(14.dp)
                ) {
                    IconButton(onClick = { onToggleWatchlist(item) }) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = if (isBookmarked) "Remove from Watchlist" else "Add to Watchlist",
                            tint = if (isBookmarked) SoftCyan else TextPrimary
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (item.releaseYear.isNotBlank()) {
                        Text(
                            text = item.releaseYear,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    if (item.rating > 0.0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = com.mythos.app.ui.theme.StarGold,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = item.formattedRating,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                    }
                    Surface(
                        color = ElevatedSlate,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (item.isAnime) "ANIME" else item.mediaType.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = ElectricViolet.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.5.dp, ElectricViolet.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "Arabic + AI Synced",
                            style = MaterialTheme.typography.labelSmall,
                            color = SoftCyan,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                if (item.genreNames.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(item.genreNames) { genre ->
                            Surface(
                                color = ElevatedSlate,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = genre,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                if (item.overview.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = item.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = if (synopsisExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.overview.length > 130) {
                        Text(
                            text = if (synopsisExpanded) "Show less" else "Read more",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = SoftCyan,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clickable { synopsisExpanded = !synopsisExpanded }
                        )
                    }
                }

                // Real Season & Episode List for TV / Anime
                if (item.mediaType == MediaType.TV) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Seasons & Episodes",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items((1..seasonCount).toList()) { s ->
                            val selected = s == season
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    season = s
                                    foundCandidates = emptyList()
                                },
                                label = { Text("Season $s") },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ElevatedSlate,
                                    labelColor = TextSecondary,
                                    selectedContainerColor = ElectricViolet,
                                    selectedLabelColor = TextPrimary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = OutlineSubtle,
                                    selectedBorderColor = ElectricViolet
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (isLoadingEpisodes && episodes.isEmpty()) {
                        CircularProgressIndicator(
                            color = SoftCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    } else if (episodes.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(episodes, key = { it.id }) { ep ->
                                val isSelected = ep.episodeNumber == episode
                                Surface(
                                    color = if (isSelected) ElectricViolet.copy(alpha = 0.22f) else ElevatedSlate,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) ElectricViolet else OutlineSubtle
                                    ),
                                    modifier = Modifier
                                        .width(170.dp)
                                        .clickable {
                                            episode = ep.episodeNumber
                                            foundCandidates = emptyList()
                                        }
                                ) {
                                    Column {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(92.dp)
                                                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                                                .background(DeepObsidian)
                                        ) {
                                            if (ep.stillUrl != null) {
                                                AsyncImage(
                                                    model = ep.stillUrl,
                                                    contentDescription = ep.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Surface(
                                                color = DeepObsidian.copy(alpha = 0.8f),
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .padding(6.dp)
                                            ) {
                                                Text(
                                                    text = "E${ep.episodeNumber}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SoftCyan,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(
                                                text = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            ep.runtime?.let { mins ->
                                                Text(
                                                    text = "${mins}m",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        isResolvingAutoPlay = true
                        noStreamsFound = false
                        scope.launch {
                            val candidates = try {
                                streamFetcher.fetchCandidates(
                                    item = item,
                                    season = season,
                                    episode = episode,
                                    plugins = plugins
                                )
                            } catch (_: Exception) {
                                emptyList()
                            } finally {
                                isResolvingAutoPlay = false
                            }
                            if (candidates.isEmpty()) {
                                noStreamsFound = true
                                foundCandidates = emptyList()
                            } else if (candidates.size == 1) {
                                onPlayCandidate(candidates.first(), candidates, season, episode)
                            } else {
                                foundCandidates = candidates
                            }
                        }
                    },
                    enabled = !isResolvingAutoPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricViolet,
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    if (isResolvingAutoPlay) {
                        CircularProgressIndicator(
                            color = TextPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Fetching Streams...",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (item.mediaType == MediaType.TV) {
                                "Find Streams • S${season}E${episode}"
                            } else {
                                "Find Streams & Play"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                // Stream & Quality Picker
                if (foundCandidates.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Select Stream / Quality (${foundCandidates.size} found)",
                        style = MaterialTheme.typography.labelMedium,
                        color = SoftCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(end = 8.dp)
                    ) {
                        items(foundCandidates) { cand ->
                            AssistChip(
                                onClick = {
                                    onPlayCandidate(cand, foundCandidates, season, episode)
                                },
                                label = { Text(cand.label) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = ElevatedSlate,
                                    labelColor = TextPrimary,
                                    leadingIconContentColor = SoftCyan
                                )
                            )
                        }
                    }
                }

                if (noStreamsFound) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "No playable streams found from enabled JS plugins for this title.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRed
                    )
                }
            }
        }
    }
}
