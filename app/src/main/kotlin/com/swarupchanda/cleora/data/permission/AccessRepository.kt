package com.swarupchanda.cleora.data.permission

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class MediaAccess {
    FULL,

    /** Android 14+: the user shared only some photos and videos. */
    PARTIAL,
    NONE,
}

data class AccessState(
    val images: MediaAccess,
    val videos: MediaAccess,
    val audio: MediaAccess,
    /** True with "All files access" (Android 11+) or legacy storage on Android 10. */
    val allFiles: Boolean,
    /** True when the user granted Usage access, which lets CLEORA measure app sizes. */
    val usageAccess: Boolean,
    /** Persisted folder grants from the Storage Access Framework. */
    val grantedTrees: List<Uri>,
) {
    val hasAnyVisualMedia: Boolean get() = images != MediaAccess.NONE || videos != MediaAccess.NONE
    val visualPartial: Boolean get() = images == MediaAccess.PARTIAL || videos == MediaAccess.PARTIAL
    val canReadFiles: Boolean get() = allFiles || grantedTrees.isNotEmpty()

    companion object {
        val NONE = AccessState(MediaAccess.NONE, MediaAccess.NONE, MediaAccess.NONE, false, false, emptyList())
    }
}

/** Current permissions and optional accesses. Call [refresh] when the app resumes. */
@Singleton
class AccessRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val _state = MutableStateFlow(compute())
    val state: StateFlow<AccessState> = _state.asStateFlow()

    fun refresh(): AccessState = compute().also { _state.value = it }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun compute(): AccessState {
        val images: MediaAccess
        val videos: MediaAccess
        val audio: MediaAccess
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val partial = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            images = visualAccess(granted(Manifest.permission.READ_MEDIA_IMAGES), partial)
            videos = visualAccess(granted(Manifest.permission.READ_MEDIA_VIDEO), partial)
            audio = if (granted(Manifest.permission.READ_MEDIA_AUDIO)) MediaAccess.FULL else MediaAccess.NONE
        } else {
            val legacy = if (granted(Manifest.permission.READ_EXTERNAL_STORAGE)) MediaAccess.FULL else MediaAccess.NONE
            images = legacy
            videos = legacy
            audio = legacy
        }
        val allFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            @Suppress("DEPRECATION")
            granted(Manifest.permission.READ_EXTERNAL_STORAGE) && Environment.isExternalStorageLegacy()
        }
        val trees = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri }
        return AccessState(
            images = images,
            videos = videos,
            audio = audio,
            allFiles = allFiles,
            usageAccess = hasUsageAccess(),
            grantedTrees = trees,
        )
    }

    private fun visualAccess(full: Boolean, partial: Boolean): MediaAccess = when {
        full -> MediaAccess.FULL
        partial -> MediaAccess.PARTIAL
        else -> MediaAccess.NONE
    }

    private fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        // Still the supported way for an app to check its own usage-access grant.
        @Suppress("DEPRECATION")
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            granted(Manifest.permission.PACKAGE_USAGE_STATS)
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    companion object {
        /** Runtime permissions for photos, videos and audio on this Android version. */
        fun mediaPermissions(): Array<String> = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        /** Opens the system screen where the user can grant "All files access" to CLEORA. */
        fun allFilesAccessIntent(context: Context): Intent? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:${context.packageName}".toUri())
            } else {
                null
            }

        fun usageAccessIntent(context: Context): Intent =
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, "package:${context.packageName}".toUri())

        fun appDetailsIntent(context: Context): Intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    }
}
