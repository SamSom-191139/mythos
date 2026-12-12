package com.mythos.app.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mythos.app.data.ProviderConfig
import com.mythos.app.data.model.MediaItem
import com.mythos.app.ui.components.ApiKeyMissingBanner
import com.mythos.app.ui.components.MediaCard
import com.mythos.app.ui.components.MediaGridSkeleton
import com.mythos.app.ui.components.MythosSearchBar
import com.mythos.app.ui.home.ExploreCategory
import com.mythos.app.ui.home.ExploreUiState
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.OutlineSubtle
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.SurfaceGlass
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary

@Composable
fun ExploreScreen(
    state: ExploreUiState,
    hasApiKey: Boolean,
    onCategorySelected: (ExploreCategory) -> Unit,
    onLanguageSelected: (String) -> Unit,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
        ) {
            Text(
                text = "Explore",
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            MythosSearchBar(
                query = state.searchQuery,
                onQueryChange = onSearchQueryChange,
                onClear = { onSearchQueryChange("") }
            )
        }

        if (!hasApiKey) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                ApiKeyMissingBanner(onOpenSettings = onOpenSettings)
            }
            return
        }

        if (state.searchQuery.isBlank()) {
            // Category Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ExploreCategory.entries) { category ->
                    val selected = state.selectedCategory == category
                    FilterChip(
                        selected = selected,
                        onClick = { onCategorySelected(category) },
                        label = { Text(category.label) },
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceGlass,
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

            Spacer(modifier = Modifier.height(4.dp))

            // Language Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ProviderConfig.SUPPORTED_LANGUAGES) { lang ->
                    val selected = state.selectedLanguage == lang.code
                    FilterChip(
                        selected = selected,
                        onClick = { onLanguageSelected(lang.code) },
                        label = { Text(lang.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = DarkSlate,
                            labelColor = TextSecondary,
                            selectedContainerColor = SoftCyan.copy(alpha = 0.2f),
                            selectedLabelColor = SoftCyan
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = OutlineSubtle,
                            selectedBorderColor = SoftCyan
                        )
                    )
                }
            }
        }

        val activeList = if (state.searchQuery.isNotBlank()) state.searchResults else state.items
        val loading = if (state.searchQuery.isNotBlank()) state.isSearching else state.isLoading

        when {
            loading && activeList.isEmpty() -> {
                MediaGridSkeleton()
            }

            state.errorMessage != null && activeList.isEmpty() && state.searchQuery.isBlank() -> {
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
            }

            activeList.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No titles match the selected filters.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(activeList, key = { "${it.mediaType}_${it.id}" }) { item ->
                        MediaCard(item = item, onClick = { onMediaClick(item) })
                    }
                }
            }
        }
    }
}
