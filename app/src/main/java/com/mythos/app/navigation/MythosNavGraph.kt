package com.mythos.app.navigation

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mythos.app.data.SettingsRepository
import com.mythos.app.data.extractor.OnDeviceStreamFetcher
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.MediaType
import com.mythos.app.ui.components.MythosSplashOverlay
import com.mythos.app.ui.detail.MediaDetailSheet
import com.mythos.app.ui.explore.ExploreScreen
import com.mythos.app.ui.home.HomeScreen
import com.mythos.app.ui.home.HomeViewModel
import com.mythos.app.ui.player.HiddenStreamResolver
import com.mythos.app.ui.player.NativePlayerScreen
import com.mythos.app.ui.settings.SettingsScreen
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.ElectricVioletGlow
import com.mythos.app.ui.theme.OutlineSubtle
import com.mythos.app.ui.theme.SurfaceGlass
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary
import com.mythos.app.ui.watchlist.WatchlistScreen
import kotlinx.coroutines.launch

sealed class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    data object Home : BottomTab("home", "Home", Icons.Default.Home)
    data object Explore : BottomTab("explore", "Explore", Icons.Default.Explore)
    data object Watchlist : BottomTab("watchlist", "Watchlist", Icons.Default.Bookmark)
    data object Settings : BottomTab("settings", "Settings", Icons.Default.Settings)
}

private val BOTTOM_TABS = listOf(
    BottomTab.Home,
    BottomTab.Explore,
    BottomTab.Watchlist,
    BottomTab.Settings
)

@Composable
fun MythosNavGraph(
    settingsRepository: SettingsRepository
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(settingsRepository)
    )

    LaunchedEffect(Unit) {
        if (!settingsRepository.isSafaaSynced()) {
            val runner = com.mythos.app.data.plugin.JsPluginRunner(context)
            runner.fetchPluginsFromUrl(com.mythos.app.data.plugin.MythosPlugin.SAFAA_SALAM_REPO_URL)
                .onSuccess { imported ->
                    settingsRepository.upsertPlugins(imported)
                    settingsRepository.markSafaaSynced()
                }
        }
    }

    val homeState by homeViewModel.homeState.collectAsState()
    val exploreState by homeViewModel.exploreState.collectAsState()
    val tmdbApiKey by settingsRepository.tmdbApiKeyFlow.collectAsState(initial = "")
    val wyzieApiKey by settingsRepository.wyzieApiKeyFlow.collectAsState(initial = "")
    val subdlApiKey by settingsRepository.subdlApiKeyFlow.collectAsState(initial = "")
    val openSubtitlesApiKey by settingsRepository.openSubtitlesApiKeyFlow.collectAsState(initial = "")
    val geminiApiKey by settingsRepository.geminiApiKeyFlow.collectAsState(initial = "")
    val audioWorkerUrl by settingsRepository.audioWorkerUrlFlow.collectAsState(
        initial = SettingsRepository.DEFAULT_AUDIO_WORKER_URL
    )
    val subtitlesEnabled by settingsRepository.subtitlesEnabledFlow.collectAsState(initial = true)
    val defaultLanguage by settingsRepository.defaultLanguageFlow.collectAsState(initial = "en")
    val plugins by settingsRepository.pluginsFlow.collectAsState(initial = emptyList())
    val watchlist by settingsRepository.watchlistFlow.collectAsState(initial = emptyList())

    var selectedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var activeMedia by remember { mutableStateOf<MediaItem?>(null) }
    var activeStreamUrl by remember { mutableStateOf("") }
    var activeStreamReferer by remember { mutableStateOf("") }
    var activeStreamTitle by remember { mutableStateOf("") }
    var pendingCandidates by remember { mutableStateOf<List<StreamCandidate>>(emptyList()) }
    var allSessionCandidates by remember { mutableStateOf<List<StreamCandidate>>(emptyList()) }
    var failedSessionSourceUrls by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingTitle by remember { mutableStateOf("") }
    var pendingTmdbId by remember { mutableIntStateOf(0) }
    var pendingMediaType by remember { mutableStateOf(MediaType.MOVIE) }
    var pendingSeason by remember { mutableIntStateOf(1) }
    var pendingEpisode by remember { mutableIntStateOf(1) }
    var pendingEmbeddedSubUrl by remember { mutableStateOf("") }
    var showSplash by remember { mutableStateOf(true) }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute != null &&
        !currentRoute.startsWith("resolver") &&
        currentRoute != "player"

    Box {
    Scaffold(
        containerColor = DeepObsidian,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(thickness = 0.75.dp, color = OutlineSubtle)
                    NavigationBar(
                        containerColor = SurfaceGlass,
                        tonalElevation = 0.dp
                    ) {
                        val currentDest = navBackStackEntry?.destination
                        BOTTOM_TABS.forEach { tab ->
                            val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricVioletGlow,
                                    selectedTextColor = TextPrimary,
                                    indicatorColor = ElectricViolet.copy(alpha = 0.22f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(BottomTab.Home.route) {
                HomeScreen(
                    state = homeState,
                    onSearchQueryChange = homeViewModel::onHomeSearchQueryChange,
                    onRetry = homeViewModel::loadHomeFeed,
                    onOpenSettings = { navController.navigate(BottomTab.Settings.route) },
                    onMediaClick = { selectedMedia = it }
                )
            }

            composable(BottomTab.Explore.route) {
                ExploreScreen(
                    state = exploreState,
                    hasApiKey = homeState.hasApiKey,
                    onCategorySelected = homeViewModel::selectExploreCategory,
                    onLanguageSelected = homeViewModel::selectExploreLanguage,
                    onSearchQueryChange = homeViewModel::onExploreSearchQueryChange,
                    onRetry = homeViewModel::loadExploreFeed,
                    onOpenSettings = { navController.navigate(BottomTab.Settings.route) },
                    onMediaClick = { selectedMedia = it }
                )
            }

            composable(BottomTab.Watchlist.route) {
                WatchlistScreen(
                    watchlist = watchlist,
                    onMediaClick = { selectedMedia = it }
                )
            }

            composable(BottomTab.Settings.route) {
                SettingsScreen(
                    tmdbApiKey = tmdbApiKey,
                    wyzieApiKey = wyzieApiKey,
                    subdlApiKey = subdlApiKey,
                    openSubtitlesApiKey = openSubtitlesApiKey,
                    geminiApiKey = geminiApiKey,
                    audioWorkerUrl = audioWorkerUrl,
                    subtitlesEnabled = subtitlesEnabled,
                    onSubtitleEnabledChange = { enabled -> scope.launch { settingsRepository.setSubtitlesEnabled(enabled) } },
                    defaultLanguage = defaultLanguage,
                    plugins = plugins,
                    onSaveApiKey = { key -> scope.launch { settingsRepository.setTmdbApiKey(key) } },
                    onSaveWyzieApiKey = { key -> scope.launch { settingsRepository.setWyzieApiKey(key) } },
                    onSaveSubdlApiKey = { key -> scope.launch { settingsRepository.setSubdlApiKey(key) } },
                    onSaveOpenSubtitlesApiKey = { key -> scope.launch { settingsRepository.setOpenSubtitlesApiKey(key) } },
                    onSaveGeminiApiKey = { key -> scope.launch { settingsRepository.setGeminiApiKey(key) } },
                    onSaveAudioWorkerUrl = { url -> scope.launch { settingsRepository.setAudioWorkerUrl(url) } },
                    onSelectDefaultLanguage = { lang ->
                        scope.launch { settingsRepository.setDefaultLanguage(lang) }
                    },
                    onUpsertPlugin = { plugin ->
                        scope.launch { settingsRepository.upsertPlugin(plugin) }
                    },
                    onUpsertPlugins = { imported ->
                        scope.launch { settingsRepository.upsertPlugins(imported) }
                    },
                    onDeletePlugin = { id ->
                        scope.launch { settingsRepository.deletePlugin(id) }
                    },
                    onTogglePlugin = { id, enabled ->
                        scope.launch { settingsRepository.togglePlugin(id, enabled) }
                    },
                    onResetPlugins = {
                        scope.launch { settingsRepository.resetDefaultPlugins() }
                    }
                )
            }

            composable("resolver") {
                HiddenStreamResolver(
                    title = pendingTitle,
                    candidates = pendingCandidates,
                    onResolved = { streamUrl, referer, label, subtitleUrl ->
                        activeStreamUrl = streamUrl
                        activeStreamReferer = referer
                        activeStreamTitle = "$pendingTitle • $label"
                        if (subtitleUrl.isNotBlank() && pendingEmbeddedSubUrl.isBlank()) {
                            pendingEmbeddedSubUrl = subtitleUrl
                        }
                        navController.navigate("player") {
                            popUpTo("resolver") { inclusive = true }
                        }
                    },
                    onFailed = { navController.popBackStack() },
                    onCancel = { navController.popBackStack() }
                )
            }

            composable("player") {
                NativePlayerScreen(
                    streamUrl = activeStreamUrl,
                    title = activeStreamTitle,
                    referer = activeStreamReferer,
                    embeddedSubtitleUrl = pendingEmbeddedSubUrl,
                    tmdbId = pendingTmdbId,
                    mediaType = pendingMediaType,
                    season = pendingSeason,
                    episode = pendingEpisode,
                    tmdbApiKey = tmdbApiKey,
                    wyzieApiKey = wyzieApiKey,
                    subdlApiKey = subdlApiKey,
                    openSubtitlesApiKey = openSubtitlesApiKey,
                    geminiApiKey = geminiApiKey,
                    audioWorkerUrl = audioWorkerUrl,
                    subtitlesEnabled = subtitlesEnabled,
                    onSubtitleEnabledChange = { enabled -> scope.launch { settingsRepository.setSubtitlesEnabled(enabled) } },
                    availableCandidates = allSessionCandidates,
                    initialFailedSourceUrls = failedSessionSourceUrls,
                    onSelectCandidate = { cand, failedSourceUrls ->
                        failedSessionSourceUrls = failedSourceUrls
                        pendingEmbeddedSubUrl = cand.subtitleUrl
                        if (cand.isDirectStream) {
                            activeStreamUrl = cand.url
                            activeStreamReferer = cand.referer
                            activeStreamTitle = "${activeMedia?.title ?: pendingTitle} • ${cand.label}"
                        } else {
                            pendingCandidates = listOf(cand) + allSessionCandidates.filterNot {
                                it.url == cand.url || it.url in failedSourceUrls
                            }
                            val epLabel = if (pendingMediaType == MediaType.TV) " S${pendingSeason}E$pendingEpisode" else ""
                            pendingTitle = "${activeMedia?.title ?: pendingTitle.substringBefore(" S")}$epLabel"
                            navController.navigate("resolver") {
                                popUpTo("player") { inclusive = true }
                            }
                        }
                    },
                    onNextEpisode = {
                        val currentMedia = activeMedia ?: return@NativePlayerScreen
                        val nextEp = pendingEpisode + 1
                        pendingEpisode = nextEp
                        scope.launch {
                            val fetcher = OnDeviceStreamFetcher(context)
                            val nextCandidates = fetcher.fetchCandidates(
                                item = currentMedia,
                                season = pendingSeason,
                                episode = nextEp,
                                plugins = plugins
                            )
                            if (nextCandidates.isNotEmpty()) {
                                allSessionCandidates = nextCandidates
                                failedSessionSourceUrls = emptySet()
                                val first = nextCandidates.first()
                                pendingEmbeddedSubUrl = first.subtitleUrl
                                if (first.isDirectStream) {
                                    activeStreamUrl = first.url
                                    activeStreamReferer = first.referer
                                    activeStreamTitle = "${currentMedia.title} S${pendingSeason}E$nextEp • ${first.label}"
                                } else {
                                    pendingCandidates = nextCandidates
                                    pendingTitle = "${currentMedia.title} S${pendingSeason}E$nextEp"
                                    navController.navigate("resolver") {
                                        popUpTo("player") { inclusive = true }
                                    }
                                }
                            }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }

    selectedMedia?.let { item ->
        val isBookmarked = watchlist.any { it.id == item.id && it.mediaType == item.mediaType }
        MediaDetailSheet(
            item = item,
            isBookmarked = isBookmarked,
            tmdbApiKey = tmdbApiKey,
            plugins = plugins,
            onDismiss = { selectedMedia = null },
            onToggleWatchlist = { media ->
                scope.launch { settingsRepository.toggleWatchlist(media) }
            },
            onPlayCandidate = { selected, allCandidates, season, episode ->
                selectedMedia = null
                activeMedia = item
                pendingTmdbId = item.id
                pendingMediaType = item.mediaType
                pendingSeason = season
                pendingEpisode = episode
                allSessionCandidates = allCandidates
                failedSessionSourceUrls = emptySet()
                pendingEmbeddedSubUrl = selected.subtitleUrl
                val epLabel = if (item.mediaType == MediaType.TV) " S${season}E$episode" else ""
                if (selected.isDirectStream) {
                    activeStreamUrl = selected.url
                    activeStreamReferer = selected.referer
                    activeStreamTitle = "${item.title}$epLabel • ${selected.label}"
                    navController.navigate("player")
                } else {
                    pendingCandidates = listOf(selected) + allCandidates.filterNot { it.url == selected.url }
                    pendingTitle = "${item.title}$epLabel"
                    navController.navigate("resolver")
                }
            }
        )
    }

    MythosSplashOverlay(
        visible = showSplash,
        onFinished = { showSplash = false }
    )
    }
}
