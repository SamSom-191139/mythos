package com.mythos.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mythos.app.R
import com.mythos.app.data.model.MediaItem
import com.mythos.app.ui.components.ApiKeyMissingBanner
import com.mythos.app.ui.components.HomeSkeletonLoader
import com.mythos.app.ui.components.MediaCard
import com.mythos.app.ui.components.MediaGridSkeleton
import com.mythos.app.ui.components.MythosSearchBar
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.OutlineSubtle
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.StarGold
import com.mythos.app.ui.theme.SurfaceGlass
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary

@Composable
fun HomeScreen(
    state: HomeUiState,
    onSearchQueryChange: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onMediaClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DeepObsidian)
    ) {
        // Top Header + Search Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = SurfaceGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.45f)),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_logo),
                            contentDescription = "Mythos",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp)
                        )
                    }
                    Text(
                        text = "Mythos",
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextPrimary
                    )
                }
                if (state.hasApiKey && !state.isLoading) {
                    Surface(
                        color = SurfaceGlass,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, OutlineSubtle),
                        modifier = Modifier.clickable(onClick = onRetry)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = TextSecondary,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            MythosSearchBar(
                query = state.searchQuery,
                onQueryChange = onSearchQueryChange,
                onClear = { onSearchQueryChange("") }
            )
        }

        if (!state.hasApiKey) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                ApiKeyMissingBanner(onOpenSettings = onOpenSettings)
            }
            return
        }

        // Active Search Results
        if (state.searchQuery.isNotBlank()) {
            if (state.isSearching) {
                MediaGridSkeleton()
            } else if (state.searchResults.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No results found for \"${state.searchQuery}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.searchResults, key = { "${it.mediaType}_${it.id}" }) { item ->
                        MediaCard(item = item, onClick = { onMediaClick(item) })
                    }
                }
            }
            return
        }

        if (state.isLoading && state.trending.isEmpty()) {
            HomeSkeletonLoader()
            return
        }

        if (state.errorMessage != null && state.trending.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
                ) {
                    Text("Retry")
                }
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            state.spotlight?.let { spotlight ->
                item {
                    SpotlightBanner(
                        item = spotlight,
                        onClick = { onMediaClick(spotlight) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (state.trending.isNotEmpty()) {
                item {
                    MediaCarousel(
                        title = "Trending Now",
                        items = state.trending,
                        onMediaClick = onMediaClick
                    )
                }
            }

            if (state.latestReleases.isNotEmpty()) {
                item {
                    MediaCarousel(
                        title = "Latest Releases",
                        items = state.latestReleases,
                        onMediaClick = onMediaClick
                    )
                }
            }

            if (state.topRated.isNotEmpty()) {
                item {
                    MediaCarousel(
                        title = "Top Rated",
                        items = state.topRated,
                        onMediaClick = onMediaClick
                    )
                }
            }

            if (state.popularSeries.isNotEmpty()) {
                item {
                    MediaCarousel(
                        title = "Popular Series",
                        items = state.popularSeries,
                        onMediaClick = onMediaClick
                    )
                }
            }

            if (state.anime.isNotEmpty()) {
                item {
                    MediaCarousel(
                        title = "Anime",
                        items = state.anime,
                        onMediaClick = onMediaClick
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotlightBanner(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(DarkSlate)
            .border(1.dp, OutlineSubtle, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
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
                        colors = listOf(
                            DeepObsidian.copy(alpha = 0.1f),
                            DeepObsidian.copy(alpha = 0.55f),
                            DeepObsidian.copy(alpha = 0.96f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = ElectricViolet,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "SPOTLIGHT",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (item.rating > 0.0) {
                    Surface(
                        color = DeepObsidian.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.5.dp, OutlineSubtle)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = StarGold,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = item.formattedRating,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                    }
                }
                if (item.releaseYear.isNotBlank()) {
                    Text(
                        text = item.releaseYear,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = item.title,
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (item.overview.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.overview,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.background(
                    com.mythos.app.ui.theme.MythosTokens.brandGradient,
                    RoundedCornerShape(12.dp)
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Watch Now",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaCarousel(
    title: String,
    items: List<MediaItem>,
    onMediaClick: (MediaItem) -> Unit
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ElectricViolet)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "${title}_${it.mediaType}_${it.id}" }) { item ->
                MediaCard(
                    item = item,
                    onClick = { onMediaClick(item) },
                    modifier = Modifier.width(124.dp)
                )
            }
        }
    }
}
