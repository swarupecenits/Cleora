package com.swarupchanda.cleora.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.feature.clean.CleanDestination
import com.swarupchanda.cleora.feature.clean.CleanHubScreen
import com.swarupchanda.cleora.feature.clean.duplicates.DuplicatesScreen
import com.swarupchanda.cleora.feature.clean.files.LargeFilesScreen
import com.swarupchanda.cleora.feature.clean.media.MediaListScreen
import com.swarupchanda.cleora.feature.clean.media.MediaListType
import com.swarupchanda.cleora.feature.clean.messaging.MessagingScreen
import com.swarupchanda.cleora.feature.clean.similar.SimilarScreen
import com.swarupchanda.cleora.feature.clean.smart.SmartCleanupScreen
import com.swarupchanda.cleora.feature.files.FileBrowserScreen
import com.swarupchanda.cleora.feature.files.FilesScreen
import com.swarupchanda.cleora.feature.home.HomeScreen
import com.swarupchanda.cleora.feature.onboarding.OnboardingScreen
import com.swarupchanda.cleora.feature.settings.AboutScreen
import com.swarupchanda.cleora.feature.settings.ExclusionsScreen
import com.swarupchanda.cleora.feature.settings.HistoryScreen
import com.swarupchanda.cleora.feature.settings.SettingsScreen
import com.swarupchanda.cleora.feature.swipe.SwipeHomeScreen
import com.swarupchanda.cleora.feature.swipe.SwipeReviewScreen
import com.swarupchanda.cleora.feature.swipe.SwipeSessionScreen
import com.swarupchanda.cleora.feature.viewer.MediaViewerScreen
import com.swarupchanda.cleora.ui.components.LocalTabBarInset
import com.swarupchanda.cleora.ui.theme.Motion
import kotlin.reflect.KClass

private data class TopLevel(
    val route: Any,
    val routeClass: KClass<*>,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
)

private val topLevels = listOf(
    TopLevel(HomeRoute, HomeRoute::class, R.string.nav_home, R.drawable.ic_home, R.drawable.ic_home_fill),
    TopLevel(CleanRoute, CleanRoute::class, R.string.nav_clean, R.drawable.ic_cleaning_services, R.drawable.ic_cleaning_services_fill),
    TopLevel(SwipeRoute, SwipeRoute::class, R.string.nav_swipe, R.drawable.ic_swipe, R.drawable.ic_swipe_fill),
    TopLevel(FilesRoute, FilesRoute::class, R.string.nav_files, R.drawable.ic_folder, R.drawable.ic_folder_fill),
    TopLevel(SettingsRoute, SettingsRoute::class, R.string.nav_settings, R.drawable.ic_settings, R.drawable.ic_settings_fill),
)

/** True for the destinations reachable from the bottom bar. */
internal fun NavDestination.isTopLevel(): Boolean = topLevels.any { hasRoute(it.routeClass) }

/** Material 3 navigation bar height, excluding the system navigation inset. */
private val TabBarHeight = 80.dp

fun NavHostController.openTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun CleoraNavHost(showOnboarding: Boolean, onOnboardingDone: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination

    val openMedia: (Long) -> Unit = { id -> nav.navigate(ViewerRoute(id)) }
    val openClean: (CleanDestination) -> Unit = { d ->
        nav.navigate(
            when (d) {
                CleanDestination.DUPLICATES -> DuplicatesRoute
                CleanDestination.SIMILAR -> SimilarRoute
                CleanDestination.LARGE_VIDEOS -> MediaListRoute(MediaListType.LARGE_VIDEOS.name)
                CleanDestination.SCREENSHOTS -> MediaListRoute(MediaListType.SCREENSHOTS.name)
                CleanDestination.LARGE_IMAGES -> MediaListRoute(MediaListType.LARGE_IMAGES.name)
                CleanDestination.LARGE_FILES -> LargeFilesRoute
                CleanDestination.MESSAGING -> MessagingRoute
                CleanDestination.SMART_CLEANUP -> SmartCleanupRoute
            },
        )
    }

    val systemBottom = WindowInsets.systemBars.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
    var measuredTabBar by remember { mutableStateOf(0.dp) }
    val tabBarInset = if (measuredTabBar > 0.dp) measuredTabBar else TabBarHeight + systemBottom

    // The bar floats over the screens instead of shrinking them, so no screen is resized mid-transition.
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        CompositionLocalProvider(LocalTabBarInset provides tabBarInset) {
            NavHost(
                navController = nav,
                startDestination = if (showOnboarding) OnboardingRoute else HomeRoute,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { navEnter() },
                exitTransition = { navExit() },
                popEnterTransition = { navPopEnter() },
                popExitTransition = { navPopExit() },
                predictivePopEnterTransition = { edge -> navPredictivePopEnter(edge) },
                predictivePopExitTransition = { edge -> navPredictivePopExit(edge) },
            ) {
                composable<OnboardingRoute> {
                    OnboardingScreen(
                        onDone = {
                            onOnboardingDone()
                            nav.navigate(HomeRoute) { popUpTo<OnboardingRoute> { inclusive = true } }
                        },
                    )
                }
                composable<HomeRoute> {
                    TabFrame {
                        HomeScreen(
                            onOpenClean = openClean,
                            onOpenSwipe = { nav.openTab(SwipeRoute) },
                            onOpenFiles = { nav.openTab(FilesRoute) },
                            onOpenHistory = { nav.navigate(HistoryRoute) },
                        )
                    }
                }
                composable<CleanRoute> { TabFrame { CleanHubScreen(onOpen = openClean) } }
                composable<SwipeRoute> {
                    TabFrame {
                        SwipeHomeScreen(
                            onOpenSession = { id -> nav.navigate(SwipeSessionRoute(id)) },
                            onReview = { id -> nav.navigate(SwipeReviewRoute(id)) },
                        )
                    }
                }
                composable<FilesRoute> {
                    TabFrame {
                        FilesScreen(
                            onOpenClean = openClean,
                            onBrowse = { path -> nav.navigate(FileBrowserRoute(path)) },
                            onOpenMedia = openMedia,
                        )
                    }
                }
                composable<SettingsRoute> {
                    TabFrame {
                        SettingsScreen(
                            onOpenExclusions = { nav.navigate(ExclusionsRoute) },
                            onOpenHistory = { nav.navigate(HistoryRoute) },
                            onOpenAbout = { nav.navigate(AboutRoute) },
                        )
                    }
                }
                composable<DuplicatesRoute> { ScreenFrame { DuplicatesScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) } }
                composable<SimilarRoute> { ScreenFrame { SimilarScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) } }
                composable<MediaListRoute> { back ->
                    val type = runCatching { MediaListType.valueOf(back.toRoute<MediaListRoute>().type) }.getOrDefault(MediaListType.LARGE_VIDEOS)
                    ScreenFrame { MediaListScreen(type = type, onBack = nav::popBackStack, onOpenMedia = openMedia) }
                }
                composable<LargeFilesRoute> { ScreenFrame { LargeFilesScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) } }
                composable<MessagingRoute> { ScreenFrame { MessagingScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) } }
                composable<SmartCleanupRoute> { ScreenFrame { SmartCleanupScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) } }
                composable<SwipeSessionRoute> { back ->
                    val id = back.toRoute<SwipeSessionRoute>().sessionId
                    ScreenFrame {
                        SwipeSessionScreen(
                            sessionId = id,
                            onBack = nav::popBackStack,
                            onReview = { sid -> nav.navigate(SwipeReviewRoute(sid)) },
                            onOpenMedia = openMedia,
                        )
                    }
                }
                composable<SwipeReviewRoute> { back ->
                    val id = back.toRoute<SwipeReviewRoute>().sessionId
                    ScreenFrame { SwipeReviewScreen(sessionId = id, onBack = nav::popBackStack, onOpenMedia = openMedia) }
                }
                composable<ViewerRoute> { back ->
                    val id = back.toRoute<ViewerRoute>().mediaId
                    ScreenFrame(edgeShadow = false) { MediaViewerScreen(mediaId = id, onBack = nav::popBackStack) }
                }
                composable<FileBrowserRoute> { back ->
                    val path = back.toRoute<FileBrowserRoute>().path
                    ScreenFrame {
                        FileBrowserScreen(
                            path = path,
                            onBack = nav::popBackStack,
                            onOpenFolder = { next -> nav.navigate(FileBrowserRoute(next)) },
                        )
                    }
                }
                composable<ExclusionsRoute> { ScreenFrame { ExclusionsScreen(onBack = nav::popBackStack) } }
                composable<HistoryRoute> { ScreenFrame { HistoryScreen(onBack = nav::popBackStack) } }
                composable<AboutRoute> { ScreenFrame { AboutScreen(onBack = nav::popBackStack) } }
            }
        }
        CleoraTabBar(
            visible = destination?.isTopLevel(),
            initiallyVisible = !showOnboarding,
            destination = destination,
            onSelect = nav::openTab,
            onMeasured = { measuredTabBar = it },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** Last top-level route shown, kept so the bar keeps its highlight while it slides away under a pushed screen. */
private class LastTab(var routeClass: KClass<*>)

@Composable
private fun CleoraTabBar(
    visible: Boolean?,
    initiallyVisible: Boolean,
    destination: NavDestination?,
    onSelect: (Any) -> Unit,
    onMeasured: (Dp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = remember { Animatable(if (initiallyVisible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (visible == null) return@LaunchedEffect
        // Paced with the screen transition: hides with the push, returns with the pop.
        shown.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(if (visible) NavMotion.POP else NavMotion.PUSH, easing = Motion.Emphasized),
        )
    }
    val lastTab = remember { LastTab(HomeRoute::class) }
    topLevels.firstOrNull { destination?.hasRoute(it.routeClass) == true }?.let { lastTab.routeClass = it.routeClass }
    val onScreen by remember { derivedStateOf { shown.value > 0f } }
    if (visible != true && !onScreen) return

    val density = LocalDensity.current
    Column(
        modifier
            .fillMaxWidth()
            .onSizeChanged { with(density) { onMeasured(it.height.toDp()) } }
            .graphicsLayer { translationY = size.height * (1f - shown.value) },
    ) {
        HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
            topLevels.forEach { top ->
                val selected = top.routeClass == lastTab.routeClass
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(top.route) },
                    icon = {
                        Icon(
                            painterResource(if (selected) top.selectedIcon else top.icon),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    label = { Text(stringResource(top.label), style = MaterialTheme.typography.labelMedium) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                )
            }
        }
    }
}
