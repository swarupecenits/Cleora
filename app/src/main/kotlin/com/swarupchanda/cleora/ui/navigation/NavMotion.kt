package com.swarupchanda.cleora.ui.navigation

import androidx.activity.BackEventCompat
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Motion

/*
 * Screen-to-screen motion.
 * - Push and pop: the new screen slides over the current one, which drifts a quarter width behind it.
 *   Both screens stay opaque, so nothing ghosts or flashes through mid-transition.
 * - Tab to tab: Material fade-through.
 * - Media viewer: zooms in over the screen it was opened from and back out again.
 * - Predictive back: the screen shrinks toward the gesture edge and only fades once the gesture is committed.
 */
internal object NavMotion {
    const val PUSH = 380
    const val POP = 320
    const val ZOOM_IN = 340
    const val ZOOM_OUT = 280
    const val PREDICTIVE = 420
    const val FADE_THROUGH_OUT = 90
    const val FADE_THROUGH_IN = 210
    val ScreenCorner = 28.dp
}

private typealias NavScope = AnimatedContentTransitionScope<NavBackStackEntry>

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

private fun NavDestination.isViewer() = hasRoute(ViewerRoute::class)
private fun NavDestination.isOnboarding() = hasRoute(OnboardingRoute::class)
private fun NavScope.isTabSwitch() = initialState.destination.isTopLevel() && targetState.destination.isTopLevel()

private fun fadeThroughIn(): EnterTransition =
    fadeIn(tween(NavMotion.FADE_THROUGH_IN, delayMillis = NavMotion.FADE_THROUGH_OUT, easing = EmphasizedDecelerate)) +
        scaleIn(tween(NavMotion.FADE_THROUGH_IN, delayMillis = NavMotion.FADE_THROUGH_OUT, easing = EmphasizedDecelerate), initialScale = 0.96f)

private fun fadeThroughOut(): ExitTransition = fadeOut(tween(NavMotion.FADE_THROUGH_OUT, easing = EmphasizedAccelerate))

internal fun NavScope.navEnter(): EnterTransition = when {
    isTabSwitch() || initialState.destination.isOnboarding() -> fadeThroughIn()
    targetState.destination.isViewer() ->
        fadeIn(tween(220, easing = EmphasizedDecelerate)) + scaleIn(tween(NavMotion.ZOOM_IN, easing = Motion.Emphasized), initialScale = 0.9f)
    else -> slideInHorizontally(tween(NavMotion.PUSH, easing = Motion.Emphasized)) { it }
}

internal fun NavScope.navExit(): ExitTransition = when {
    isTabSwitch() || initialState.destination.isOnboarding() -> fadeThroughOut()
    // Stays in place (receding slightly) until the viewer has fully faded in on top of it.
    targetState.destination.isViewer() -> scaleOut(tween(NavMotion.ZOOM_IN, easing = Motion.Emphasized), targetScale = 0.96f)
    else -> slideOutHorizontally(tween(NavMotion.PUSH, easing = Motion.Emphasized)) { -it / 4 }
}

internal fun NavScope.navPopEnter(): EnterTransition = when {
    isTabSwitch() -> fadeThroughIn()
    initialState.destination.isViewer() -> scaleIn(tween(NavMotion.ZOOM_OUT, easing = Motion.Emphasized), initialScale = 0.96f)
    else -> slideInHorizontally(tween(NavMotion.POP, easing = Motion.Emphasized)) { -it / 4 }
}

internal fun NavScope.navPopExit(): ExitTransition = when {
    isTabSwitch() -> fadeThroughOut()
    initialState.destination.isViewer() ->
        fadeOut(tween(200, easing = EmphasizedAccelerate)) + scaleOut(tween(NavMotion.ZOOM_OUT, easing = Motion.Emphasized), targetScale = 0.9f)
    else -> slideOutHorizontally(tween(NavMotion.POP, easing = Motion.Emphasized)) { it }
}

/*
 * Predictive back seeks these with the gesture, so they are linear: the screen tracks the finger 1:1. A back
 * button or key press has no gesture to follow (EDGE_NONE) and plays the regular pop instead.
 */

internal fun NavScope.navPredictivePopEnter(edge: Int): EnterTransition = when {
    edge == BackEventCompat.EDGE_NONE -> navPopEnter()
    initialState.destination.isViewer() -> scaleIn(tween(NavMotion.PREDICTIVE, easing = LinearEasing), initialScale = 0.96f)
    else -> slideInHorizontally(tween(NavMotion.PREDICTIVE, easing = LinearEasing)) { if (edge == BackEventCompat.EDGE_RIGHT) it / 10 else -it / 10 }
}

internal fun NavScope.navPredictivePopExit(edge: Int): ExitTransition {
    if (edge == BackEventCompat.EDGE_NONE) return navPopExit()
    val pivotX = if (edge == BackEventCompat.EDGE_RIGHT) 0.1f else 0.9f
    return scaleOut(
        tween(NavMotion.PREDICTIVE, easing = LinearEasing),
        targetScale = 0.84f,
        transformOrigin = TransformOrigin(pivotX, 0.5f),
    ) + fadeOut(tween(NavMotion.PREDICTIVE / 2, delayMillis = NavMotion.PREDICTIVE / 2, easing = LinearEasing))
}

/**
 * Wraps a pushed screen: rounds its corners while it moves (so it reads as a card sliding over the previous
 * screen) and casts a soft shadow from its leading edge onto whatever it covers. The shadow is drawn outside
 * the screen's bounds, so it is only ever visible while the screen is displaced. Screens that zoom instead of
 * slide pass [edgeShadow] = false.
 */
@Composable
internal fun AnimatedContentScope.ScreenFrame(edgeShadow: Boolean = true, content: @Composable () -> Unit) {
    val corner = transition.animateDp(
        transitionSpec = { tween(if (targetState == EnterExitState.Visible) NavMotion.PUSH else NavMotion.POP, easing = Motion.Emphasized) },
        label = "screenCorner",
    ) { state -> if (state == EnterExitState.Visible) 0.dp else NavMotion.ScreenCorner }
    val shadowAlpha = if (CleoraThemeColors.current.isDark) 0.42f else 0.16f
    Box(
        Modifier
            .fillMaxSize()
            .then(if (edgeShadow) Modifier.drawBehind { drawEdgeShadow(shadowAlpha) } else Modifier)
            .graphicsLayer {
                val radius = corner.value
                clip = radius > 0.dp
                shape = RoundedCornerShape(radius)
            },
    ) {
        content()
    }
}

private fun DrawScope.drawEdgeShadow(alpha: Float) {
    val reach = size.width * 0.42f
    // Extends under the screen by one corner radius so the rounded corners never show a gap.
    val under = NavMotion.ScreenCorner.toPx()
    drawRect(
        brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.65f to Color.Black.copy(alpha = alpha * 0.25f),
            reach / (reach + under) to Color.Black.copy(alpha = alpha),
            1f to Color.Black.copy(alpha = alpha),
            startX = -reach,
            endX = under,
        ),
        topLeft = Offset(-reach, 0f),
        size = Size(reach + under, size.height),
    )
}

/** Wraps a top-level screen: opaque backdrop plus a scrim that keeps the status bar readable over scrolled content. */
@Composable
internal fun TabFrame(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        content()
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)),
        )
    }
}
