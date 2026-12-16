package com.swarupchanda.cleora

import android.os.Bundle
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.ui.navigation.CleoraNavHost
import com.swarupchanda.cleora.ui.theme.CleoraTheme
import dagger.hilt.android.AndroidEntryPoint

private const val SPLASH_EXIT_MS = 260L

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { viewModel.uiState.value == null }
        splash.setOnExitAnimationListener { provider ->
            // Hand over to the first frame with a short fade instead of a hard cut.
            val exit = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
            runCatching { provider.iconView }.getOrNull()
                ?.animate()?.scaleX(0.9f)?.scaleY(0.9f)?.setDuration(SPLASH_EXIT_MS)?.setInterpolator(exit)?.start()
            provider.view.animate()
                .alpha(0f)
                .setDuration(SPLASH_EXIT_MS)
                .setInterpolator(exit)
                .withEndAction { provider.remove() }
                .start()
        }
        enableEdgeToEdge()
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) viewModel.onResume()
            },
        )
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val ui = state ?: return@setContent
            CleoraTheme(themeMode = ui.themeMode, dynamicColor = ui.dynamicColor) {
                CleoraNavHost(showOnboarding = !ui.onboardingCompleted, onOnboardingDone = viewModel::completeOnboarding)
            }
        }
    }
}
