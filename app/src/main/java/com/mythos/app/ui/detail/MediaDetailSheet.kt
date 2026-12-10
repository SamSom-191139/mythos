package com.mythos.app.ui.detail

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.OpenInBrowser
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mythos.app.data.ProviderConfig
import com.mythos.app.data.ProviderRouter
import com.mythos.app.data.api.CineProApiService
import com.mythos.app.data.api.OmssSource
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.MediaType
import com.mythos.app.data.model.WebProvider
import kotlinx.coroutines.launch
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.ElevatedSlate
import com.mythos.app.ui.theme.OutlineSubtle
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaDetailSheet(
    item: MediaItem,
    isBookmarked: Boolean,
    defaultLanguage: String,
    cineProServerUrl: String,
    providers: List<WebProvider>,
    onDismiss: () -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onLaunchProvider: (provider: WebProvider, url: String, selectedLanguage: String) -> Unit,
    onLaunchDirectStream: (url: String, label: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val cineProApi = remember { CineProApiService() }
    var selectedLanguage by remember(item.id, defaultLanguage) {
        mutableStateOf(defaultLanguage)
    }

    var season by remember(item.id) { mutableIntStateOf(1) }
    var episode by remember(item.id) { mutableIntStateOf(1) }
    var cineProSources by remember(item.id) { mutableStateOf<List<OmssSource>>(emptyList()) }
    var isFetchingCinePro by remember(item.id) { mutableStateOf(false) }
    var cineProError by remember(item.id) { mutableStateOf<String?>(null) }

    fun fetchCineProSources() {
        if (cineProServerUrl.isBlank()) return
        scope.launch {
            isFetchingCinePro = true
            cineProError = null
            val result = if (item.mediaType == MediaType.TV) {
                cineProApi.getTvSources(cineProServerUrl, item.id, season, episode)
            } else {
                cineProApi.getMovieSources(cineProServerUrl, item.id)
            }
            isFetchingCinePro = false
            result.onSuccess { resp ->
                cineProSources = resp.sources
                if (resp.sources.isEmpty()) {
                    cineProError = "No streams returned by CinePro Core"
                }
            }.onFailure { err ->
                cineProError = err.localizedMessage ?: "Failed to fetch CinePro streams"
            }
        }
    }

    LaunchedEffect(item.id, cineProServerUrl) {
        if (cineProServerUrl.isNotBlank() && item.mediaType == MediaType.MOVIE) {
            fetchCineProSources()
        }
    }

    val rankedProviders = remember(providers, item.isAnime, selectedLanguage) {
        ProviderRouter.rankProviders(providers, item.isAnime, selectedLanguage)
    }
    val primaryProvider = rankedProviders.firstOrNull()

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
            // Backdrop header with gradient fade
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

                // Watchlist toggle button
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

                // Metadata row: Year, Rating, Type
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
                                tint = SoftCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = item.formattedRating,
                                style = MaterialTheme.typography.labelMedium,
                                color = SoftCyan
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
                }

                // Genres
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

                // Synopsis
                if (item.overview.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = item.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Preferred Language Selector
                Text(
                    text = "Preferred Language",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(ProviderConfig.SUPPORTED_LANGUAGES) { lang ->
                        val isSelected = selectedLanguage.equals(lang.code, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedLanguage = lang.code },
                            label = { Text(lang.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ElevatedSlate,
                                labelColor = TextSecondary,
                                selectedContainerColor = SoftCyan.copy(alpha = 0.22f),
                                selectedLabelColor = SoftCyan
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = OutlineSubtle,
                                selectedBorderColor = SoftCyan
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Primary Watch Button
                Button(
                    onClick = {
                        primaryProvider?.let { provider ->
                            val url = ProviderRouter.buildSearchUrl(provider, item.title)
                            onLaunchProvider(provider, url, selectedLanguage)
                        }
                    },
                    enabled = primaryProvider != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricViolet,
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (primaryProvider != null) {
                            "Watch on ${primaryProvider.name}"
                        } else {
                            "No Web Providers Configured"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }

                // Alternative Providers Row
                if (rankedProviders.size > 1) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Alternative Providers",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(rankedProviders.drop(1), key = { it.id }) { alt ->
                            AssistChip(
                                onClick = {
                                    val url = ProviderRouter.buildSearchUrl(alt, item.title)
                                    onLaunchProvider(alt, url, selectedLanguage)
                                },
                                label = { Text(alt.name) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.OpenInBrowser,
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

                // CinePro Core (OMSS) Direct Streams
                if (cineProServerUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "CinePro Core Streams",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    if (item.mediaType == MediaType.TV) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { if (season > 1) season-- },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("S-") }
                            Text(
                                text = "S$season",
                                style = MaterialTheme.typography.labelMedium,
                                color = SoftCyan
                            )
                            OutlinedButton(
                                onClick = { season++ },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("S+") }

                            Spacer(modifier = Modifier.width(6.dp))

                            OutlinedButton(
                                onClick = { if (episode > 1) episode-- },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("E-") }
                            Text(
                                text = "E$episode",
                                style = MaterialTheme.typography.labelMedium,
                                color = SoftCyan
                            )
                            OutlinedButton(
                                onClick = { episode++ },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("E+") }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    OutlinedButton(
                        onClick = { fetchCineProSources() },
                        enabled = !isFetchingCinePro,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isFetchingCinePro) {
                            CircularProgressIndicator(
                                color = SoftCyan,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Resolving CinePro Streams...")
                        } else {
                            Text(
                                if (item.mediaType == MediaType.TV) {
                                    "Fetch S${season}E${episode} Streams"
                                } else {
                                    "Refresh CinePro Streams"
                                }
                            )
                        }
                    }

                    cineProError?.let { err ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }

                    if (cineProSources.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(cineProSources) { source ->
                                val providerName = source.provider?.name?.takeIf { it.isNotBlank() }
                                    ?: "CinePro"
                                val label = "$providerName • ${source.quality} (${source.type.uppercase()})"
                                AssistChip(
                                    onClick = { onLaunchDirectStream(source.url, label) },
                                    label = { Text(label) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = ElectricViolet.copy(alpha = 0.25f),
                                        labelColor = TextPrimary,
                                        leadingIconContentColor = SoftCyan
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
