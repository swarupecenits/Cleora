package com.swarupchanda.cleora.ui.navigation

import kotlinx.serialization.Serializable

// Top-level tabs
@Serializable data object HomeRoute
@Serializable data object CleanRoute
@Serializable data object SwipeRoute
@Serializable data object FilesRoute
@Serializable data object SettingsRoute

// Onboarding
@Serializable data object OnboardingRoute

// Clean categories
@Serializable data object DuplicatesRoute
@Serializable data object SimilarRoute

/** [type] is the name of a [com.swarupchanda.cleora.feature.clean.media.MediaListType]. */
@Serializable data class MediaListRoute(val type: String)
@Serializable data object LargeFilesRoute
@Serializable data object MessagingRoute
@Serializable data object SmartCleanupRoute

// SwipeClean
@Serializable data class SwipeSessionRoute(val sessionId: Long)
@Serializable data class SwipeReviewRoute(val sessionId: Long)

// Shared
@Serializable data class ViewerRoute(val mediaId: Long)
@Serializable data class FileBrowserRoute(val path: String? = null)

// Settings
@Serializable data object ExclusionsRoute
@Serializable data object HistoryRoute
@Serializable data object AboutRoute
