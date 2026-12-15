package com.swarupchanda.cleora.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import com.swarupchanda.cleora.data.permission.AccessRepository

/**
 * Requests photo/video/audio access. When Android stops showing the dialog (the user denied it twice),
 * the next request opens the app's settings page instead.
 */
class MediaPermissionRequester internal constructor(
    private val launch: () -> Unit,
    private val openSettings: () -> Unit,
    private val shouldOpenSettings: () -> Boolean,
) {
    fun request() = if (shouldOpenSettings()) openSettings() else launch()
}

@Composable
fun rememberMediaPermissionRequester(onResult: () -> Unit): MediaPermissionRequester {
    val context = LocalContext.current
    var denials by rememberSaveable { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.none { it }) denials++
        onResult()
    }
    return remember(launcher, denials) {
        MediaPermissionRequester(
            launch = { launcher.launch(AccessRepository.mediaPermissions()) },
            openSettings = { context.startActivity(AccessRepository.appDetailsIntent(context)) },
            shouldOpenSettings = {
                val activity = context.findActivity()
                denials >= 2 && activity != null &&
                    AccessRepository.mediaPermissions().none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
            },
        )
    }
}

fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
