package com.swarupchanda.cleora.feature.swipe

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.model.SwipeFilter
import com.swarupchanda.cleora.domain.model.ThemeMode
import com.swarupchanda.cleora.ui.components.findActivity
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.theme.CleoraTheme

/** Videos are reviewed in their own sessions; every other filter reviews photos. */
internal val SwipeFilter.isVideo: Boolean get() = this == SwipeFilter.VIDEOS

@get:DrawableRes
internal val SwipeFilter.icon: Int
    get() = when (this) {
        SwipeFilter.ALL -> R.drawable.ic_photo_library
        SwipeFilter.OLDEST -> R.drawable.ic_history
        SwipeFilter.NEWEST -> R.drawable.ic_schedule
        SwipeFilter.LARGEST -> R.drawable.ic_arrow_downward
        SwipeFilter.SMALLEST -> R.drawable.ic_arrow_upward
        SwipeFilter.SCREENSHOTS -> R.drawable.ic_screenshot_monitor
        SwipeFilter.CAMERA -> R.drawable.ic_photo_camera
        SwipeFilter.DOWNLOADS -> R.drawable.ic_download
        SwipeFilter.WHATSAPP -> R.drawable.ic_chat
        SwipeFilter.VIDEOS -> R.drawable.ic_videocam
    }

@Composable
internal fun SwipeFilter.label(): String = stringResource(
    when (this) {
        SwipeFilter.ALL -> R.string.swipe_filter_all
        SwipeFilter.OLDEST -> R.string.swipe_filter_oldest
        SwipeFilter.NEWEST -> R.string.swipe_filter_newest
        SwipeFilter.LARGEST -> R.string.swipe_filter_largest
        SwipeFilter.SMALLEST -> R.string.swipe_filter_smallest
        SwipeFilter.SCREENSHOTS -> R.string.swipe_filter_screenshots
        SwipeFilter.CAMERA -> R.string.swipe_filter_camera
        SwipeFilter.DOWNLOADS -> R.string.swipe_filter_downloads
        SwipeFilter.WHATSAPP -> R.string.swipe_filter_whatsapp
        SwipeFilter.VIDEOS -> R.string.swipe_filter_videos
    },
)

/** "1,250 photos" or "84 videos". */
@Composable
internal fun mediaCountText(count: Int, videos: Boolean): String =
    pluralStringResource(if (videos) R.plurals.swipe_video_count else R.plurals.photo_count, count, formatCount(count))

/**
 * CLEORA's dark palette with light system-bar icons, for the immersive review screen. The previous system-bar
 * appearance is restored when the screen leaves the composition.
 */
@Composable
internal fun ImmersiveDarkTheme(dynamicColor: Boolean, content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view) {
            val window = view.context.findActivity()?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            val lightStatusBars = controller?.isAppearanceLightStatusBars
            val lightNavigationBars = controller?.isAppearanceLightNavigationBars
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
            onDispose {
                if (controller != null && lightStatusBars != null && lightNavigationBars != null) {
                    controller.isAppearanceLightStatusBars = lightStatusBars
                    controller.isAppearanceLightNavigationBars = lightNavigationBars
                }
            }
        }
    }
    CleoraTheme(themeMode = ThemeMode.DARK, dynamicColor = dynamicColor, content = content)
}
