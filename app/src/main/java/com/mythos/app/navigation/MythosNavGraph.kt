package com.mythos.app.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.mythos.app.data.extractor.StreamCandidate
import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.WebProvider
import com.mythos.app.ui.browser.BrowserScreen
import com.mythos.app.ui.browser.FullscreenHelper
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
    settingsRepository: SettingsRepository,
    fullscreenHelper: FullscreenHelper,
    isFullscreen: Boolean
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(settingsRepository)
    )

    val homeState by homeViewModel.homeState.collectAsState()
    val exploreState by homeViewModel.exploreState.collectAsState()
    val tmdbApiKey by settingsRepository.tmdbApiKeyFlow.collectAsState(initial = "")
    val cineProServerUrl by settingsRepository.cineProServerUrlFlow.collectAsState(initial = "")
    val defaultLanguage by settingsRepository.defaultLanguageFlow.collectAsState(initial = "en")
    val restrictDomain by settingsRepository.restrictToProviderDomainFlow.collectAsState(initial = false)
    val providers by settingsRepository.providersFlow.collectAsState(initial = emptyList())
    val plugins by settingsRepository.pluginsFlow.collectAsState(initial = emptyList())
    val watchlist by settingsRepository.watchlistFlow.collectAsState(initial = emptyList())

    var selectedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var pendingCandidates by remember { mutableStateOf<List<StreamCandidate>>(emptyList()) }
    var pendingTitle by remember { mutableStateOf("") }
    var pendingIsAnime by remember { mutableStateOf(false) }
    var pendingFallbackProvider by remember { mutableStateOf<WebProvider?>(null) }
    var pendingFallbackUrl by remember { mutableStateOf<String?>(null) }
    var pendingLanguage by remember { mutableStateOf("en") }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute != null &&
        !currentRoute.startsWith("browser/") &&
        !currentRoute.startsWith("resolver") &&
        !currentRoute.startsWith("player/")

    Scaffold(
        containerColor = DeepObsidian,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = DarkSlate) {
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
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = TextPrimary,
                                selectedTextColor = TextPrimary,
                                indicatorColor = ElectricViolet,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary
                            )
                        )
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
                    cineProServerUrl = cineProServerUrl,
                    defaultLanguage = defaultLanguage,
                    restrictToProviderDomain = restrictDomain,
                    providers = providers,
                    plugins = plugins,
                    onSaveApiKey = { key -> scope.launch { settingsRepository.setTmdbApiKey(key) } },
                    onSaveCineProServerUrl = { url ->
                        scope.launch { settingsRepository.setCineProServerUrl(url) }
                    },
                    onSelectDefaultLanguage = { lang ->
                        scope.launch { settingsRepository.setDefaultLanguage(lang) }
                    },
                    onToggleRestrictDomain = { enabled ->
                        scope.launch { settingsRepository.setRestrictToProviderDomain(enabled) }
                    },
                    onUpsertProvider = { provider ->
                        scope.launch { settingsRepository.upsertProvider(provider) }
                    },
                    onDeleteProvider = { id ->
                        scope.launch { settingsRepository.deleteProvider(id) }
                    },
                    onMoveProvider = { id, dir ->
                        scope.launch { settingsRepository.moveProvider(id, dir) }
                    },
                    onResetProviders = {
                        scope.launch { settingsRepository.resetDefaultProviders() }
                    },
                    onUpsertPlugin = { plugin ->
                        scope.launch { settingsRepository.upsertPlugin(plugin) }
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

            composable(
                route = "browser/{encodedUrl}?title={title}&isAnime={isAnime}&lang={lang}&providerId={providerId}&direct={direct}",
                arguments = listOf(
                    navArgument("encodedUrl") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("isAnime") { type = NavType.BoolType; defaultValue = false },
                    navArgument("lang") { type = NavType.StringType; defaultValue = "en" },
                    navArgument("providerId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("direct") { type = NavType.BoolType; defaultValue = false }
                )
            ) { entry ->
                val encodedUrl = entry.arguments?.getString("encodedUrl").orEmpty()
                val title = entry.arguments?.getString("title").orEmpty()
                val isAnime = entry.arguments?.getBoolean("isAnime") ?: false
                val lang = entry.arguments?.getString("lang") ?: "en"
                val providerId = entry.arguments?.getString("providerId").orEmpty()
                val isDirect = entry.arguments?.getBoolean("direct") ?: false

                BrowserScreen(
                    initialUrl = Uri.decode(encodedUrl),
                    mediaTitle = Uri.decode(title),
                    isAnime = isAnime,
                    selectedLanguage = lang,
                    initialProviderId = providerId,
                    isDirectStream = isDirect,
                    providers = providers,
                    restrictToProviderDomain = restrictDomain,
                    isFullscreen = isFullscreen,
                    fullscreenHelper = fullscreenHelper,
                    onClose = { navController.popBackStack() }
                )
            }

            composable("resolver") {
                HiddenStreamResolver(
                    title = pendingTitle,
                    candidates = pendingCandidates,
                    onResolved = { streamUrl, referer, label ->
                        val encUrl = Uri.encode(streamUrl)
                        val encTitle = Uri.encode("$pendingTitle • $label")
                        val encRef = Uri.encode(referer)
                        navController.navigate("player/$encUrl?title=$encTitle&referer=$encRef") {
                            popUpTo("resolver") { inclusive = true }
                        }
                    },
                    onFailed = {
                        val fbUrl = pendingFallbackUrl
                        val fbProv = pendingFallbackProvider
                        if (!fbUrl.isNullOrBlank() && fbProv != null) {
                            val encodedUrl = Uri.encode(fbUrl)
                            val encodedTitle = Uri.encode(pendingTitle)
                            navController.navigate(
                                "browser/$encodedUrl?title=$encodedTitle&isAnime=$pendingIsAnime&lang=$pendingLanguage&providerId=${fbProv.id}&direct=false"
                            ) {
                                popUpTo("resolver") { inclusive = true }
                            }
                        } else {
                            navController.popBackStack()
                        }
                    },
                    onCancel = { navController.popBackStack() }
                )
            }

            composable(
                route = "player/{encodedUrl}?title={title}&referer={referer}",
                arguments = listOf(
                    navArgument("encodedUrl") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("referer") { type = NavType.StringType; defaultValue = "" }
                )
            ) { entry ->
                val encodedUrl = entry.arguments?.getString("encodedUrl").orEmpty()
                val title = entry.arguments?.getString("title").orEmpty()
                val referer = entry.arguments?.getString("referer").orEmpty()

                NativePlayerScreen(
                    streamUrl = Uri.decode(encodedUrl),
                    title = Uri.decode(title),
                    referer = Uri.decode(referer),
                    onBack = { navController.popBackStack() },
                    onOpenInWebFallback = pendingFallbackUrl?.let { fbUrl ->
                        {
                            val encodedFb = Uri.encode(fbUrl)
                            val encodedTitle = Uri.encode(pendingTitle)
                            val provId = pendingFallbackProvider?.id.orEmpty()
                            navController.navigate(
                                "browser/$encodedFb?title=$encodedTitle&isAnime=$pendingIsAnime&lang=$pendingLanguage&providerId=$provId&direct=false"
                            ) {
                                popUpTo("player/{encodedUrl}?title={title}&referer={referer}") {
                                    inclusive = true
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    selectedMedia?.let { item ->
        val isBookmarked = watchlist.any { it.id == item.id && it.mediaType == item.mediaType }
        MediaDetailSheet(
            item = item,
            isBookmarked = isBookmarked,
            defaultLanguage = defaultLanguage,
            cineProServerUrl = cineProServerUrl,
            providers = providers,
            plugins = plugins,
            onDismiss = { selectedMedia = null },
            onToggleWatchlist = { media ->
                scope.launch { settingsRepository.toggleWatchlist(media) }
            },
            onLaunchProvider = { provider, url, selectedLang ->
                selectedMedia = null
                val encodedUrl = Uri.encode(url)
                val encodedTitle = Uri.encode(item.title)
                navController.navigate(
                    "browser/$encodedUrl?title=$encodedTitle&isAnime=${item.isAnime}&lang=$selectedLang&providerId=${provider.id}&direct=false"
                )
            },
            onLaunchDirectStream = { streamUrl, label ->
                selectedMedia = null
                val encodedUrl = Uri.encode(streamUrl)
                val encodedTitle = Uri.encode("${item.title} • $label")
                navController.navigate(
                    "player/$encodedUrl?title=$encodedTitle&referer="
                )
            },
            onPlayWithAutoFetch = { candidates, fallbackProvider, fallbackUrl, selectedLang ->
                selectedMedia = null
                val direct = candidates.firstOrNull { it.isDirectStream }
                if (direct != null) {
                    val encUrl = Uri.encode(direct.url)
                    val encTitle = Uri.encode("${item.title} • ${direct.label}")
                    val encRef = Uri.encode(direct.referer)
                    navController.navigate("player/$encUrl?title=$encTitle&referer=$encRef")
                } else if (candidates.isNotEmpty()) {
                    pendingCandidates = candidates
                    pendingTitle = item.title
                    pendingIsAnime = item.isAnime
                    pendingFallbackProvider = fallbackProvider
                    pendingFallbackUrl = fallbackUrl
                    pendingLanguage = selectedLang
                    navController.navigate("resolver")
                } else if (!fallbackUrl.isNullOrBlank() && fallbackProvider != null) {
                    val encodedUrl = Uri.encode(fallbackUrl)
                    val encodedTitle = Uri.encode(item.title)
                    navController.navigate(
                        "browser/$encodedUrl?title=$encodedTitle&isAnime=${item.isAnime}&lang=$selectedLang&providerId=${fallbackProvider.id}&direct=false"
                    )
                }
            }
        )
    }
}
