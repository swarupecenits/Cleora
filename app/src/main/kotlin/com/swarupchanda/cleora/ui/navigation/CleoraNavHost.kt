package com.swarupchanda.cleora.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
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
    val showBottomBar = topLevels.any { top -> destination?.hierarchy?.any { it.hasRoute(top.routeClass) } == true }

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

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(tween(220)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(180)),
            ) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
                    topLevels.forEach { top ->
                        val selected = destination?.hierarchy?.any { it.hasRoute(top.routeClass) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { nav.openTab(top.route) },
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
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(bottom = if (showBottomBar) padding.calculateBottomPadding() else 0.dp),
        ) {
            NavHost(
                navController = nav,
                startDestination = if (showOnboarding) OnboardingRoute else HomeRoute,
                enterTransition = { slideInHorizontally(tween(280)) { it / 6 } + fadeIn(tween(280)) },
                exitTransition = { fadeOut(tween(180)) },
                popEnterTransition = { fadeIn(tween(220)) },
                popExitTransition = { slideOutHorizontally(tween(240)) { it / 6 } + fadeOut(tween(200)) },
            ) {
                composable<OnboardingRoute> {
                    OnboardingScreen(
                        onDone = {
                            onOnboardingDone()
                            nav.navigate(HomeRoute) { popUpTo<OnboardingRoute> { inclusive = true } }
                        },
                    )
                }
                composable<HomeRoute>(enterTransition = { fadeIn(tween(200)) }, exitTransition = { fadeOut(tween(150)) }) {
                    HomeScreen(
                        onOpenClean = openClean,
                        onOpenSwipe = { nav.openTab(SwipeRoute) },
                        onOpenFiles = { nav.openTab(FilesRoute) },
                        onOpenHistory = { nav.navigate(HistoryRoute) },
                    )
                }
                composable<CleanRoute>(enterTransition = { fadeIn(tween(200)) }, exitTransition = { fadeOut(tween(150)) }) {
                    CleanHubScreen(onOpen = openClean)
                }
                composable<SwipeRoute>(enterTransition = { fadeIn(tween(200)) }, exitTransition = { fadeOut(tween(150)) }) {
                    SwipeHomeScreen(
                        onOpenSession = { id -> nav.navigate(SwipeSessionRoute(id)) },
                        onReview = { id -> nav.navigate(SwipeReviewRoute(id)) },
                    )
                }
                composable<FilesRoute>(enterTransition = { fadeIn(tween(200)) }, exitTransition = { fadeOut(tween(150)) }) {
                    FilesScreen(
                        onOpenClean = openClean,
                        onBrowse = { path -> nav.navigate(FileBrowserRoute(path)) },
                        onOpenMedia = openMedia,
                    )
                }
                composable<SettingsRoute>(enterTransition = { fadeIn(tween(200)) }, exitTransition = { fadeOut(tween(150)) }) {
                    SettingsScreen(
                        onOpenExclusions = { nav.navigate(ExclusionsRoute) },
                        onOpenHistory = { nav.navigate(HistoryRoute) },
                        onOpenAbout = { nav.navigate(AboutRoute) },
                    )
                }
                composable<DuplicatesRoute> { DuplicatesScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) }
                composable<SimilarRoute> { SimilarScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) }
                composable<MediaListRoute> { back ->
                    val type = runCatching { MediaListType.valueOf(back.toRoute<MediaListRoute>().type) }.getOrDefault(MediaListType.LARGE_VIDEOS)
                    MediaListScreen(type = type, onBack = nav::popBackStack, onOpenMedia = openMedia)
                }
                composable<LargeFilesRoute> { LargeFilesScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) }
                composable<MessagingRoute> { MessagingScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) }
                composable<SmartCleanupRoute> { SmartCleanupScreen(onBack = nav::popBackStack, onOpenMedia = openMedia) }
                composable<SwipeSessionRoute> { back ->
                    val id = back.toRoute<SwipeSessionRoute>().sessionId
                    SwipeSessionScreen(
                        sessionId = id,
                        onBack = nav::popBackStack,
                        onReview = { sid -> nav.navigate(SwipeReviewRoute(sid)) },
                        onOpenMedia = openMedia,
                    )
                }
                composable<SwipeReviewRoute> { back ->
                    SwipeReviewScreen(sessionId = back.toRoute<SwipeReviewRoute>().sessionId, onBack = nav::popBackStack, onOpenMedia = openMedia)
                }
                composable<ViewerRoute> { back -> MediaViewerScreen(mediaId = back.toRoute<ViewerRoute>().mediaId, onBack = nav::popBackStack) }
                composable<FileBrowserRoute> { back ->
                    FileBrowserScreen(
                        path = back.toRoute<FileBrowserRoute>().path,
                        onBack = nav::popBackStack,
                        onOpenFolder = { path -> nav.navigate(FileBrowserRoute(path)) },
                    )
                }
                composable<ExclusionsRoute> { ExclusionsScreen(onBack = nav::popBackStack) }
                composable<HistoryRoute> { HistoryScreen(onBack = nav::popBackStack) }
                composable<AboutRoute> { AboutScreen(onBack = nav::popBackStack) }
            }
            if (showBottomBar) {
                // Tab content scrolls under the transparent status bar; this keeps the clock and icons readable.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)),
                )
            }
        }
    }
}
