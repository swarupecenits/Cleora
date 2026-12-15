package com.swarupchanda.cleora.domain.classify

import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingInfo

data class Classification(val source: MediaSource, val messaging: MessagingInfo?)

/** Guesses where a media item came from using only its folder and file name. */
object MediaClassifier {
    private val SCREENSHOT_FOLDERS = setOf("screenshots", "screenshot")

    // Compared after removing spaces, '_' and '-': "Screen recordings", "ScreenRecorder", "Screen_Records", ...
    private val SCREEN_RECORDING_FOLDERS = setOf(
        "screenrecord", "screenrecords", "screenrecorder", "screenrecorders", "screenrecording", "screenrecordings",
    )
    private val SCREEN_RECORDING_NAMES = arrayOf("screen_recording", "screen recording", "screen-recording", "screenrecord")
    private val CAMERA_FOLDERS = setOf("camera", "100andro", "100media", "opencamera")

    // DCF camera folders: three digits followed by five characters, e.g. "100APPLE" or "101MSDCF".
    private val DCF_FOLDER = Regex("\\d{3}[A-Za-z0-9_]{5}")

    fun classify(relativePath: String?, absolutePath: String?, displayName: String, kind: MediaKind): Classification {
        val folder = folderOf(relativePath, absolutePath)
        val messaging = MessagingPaths.detect(if (folder.isEmpty()) displayName else "$folder/$displayName")
        if (messaging != null) return Classification(MediaSource.MESSAGING, messaging)

        val segments = if (folder.isEmpty()) emptyList() else folder.split('/').filter { it.isNotEmpty() }
        val name = displayName.lowercase()
        val source = when {
            kind == MediaKind.IMAGE && isScreenshot(segments, name) -> MediaSource.SCREENSHOT
            kind == MediaKind.VIDEO && isScreenRecording(segments, name) -> MediaSource.SCREEN_RECORDING
            kind != MediaKind.AUDIO && isCamera(segments) -> MediaSource.CAMERA
            segments.isNotEmpty() && StoragePaths.isDownloadSegment(segments[0]) -> MediaSource.DOWNLOAD
            else -> MediaSource.OTHER
        }
        return Classification(source, null)
    }

    /** Folder relative to the volume root without leading or trailing slashes. */
    private fun folderOf(relativePath: String?, absolutePath: String?): String {
        if (!relativePath.isNullOrBlank()) return StoragePaths.normalize(relativePath).trim('/')
        if (absolutePath.isNullOrBlank()) return ""
        val path = StoragePaths.normalize(absolutePath)
        val slash = path.lastIndexOf('/')
        return if (slash < 0) "" else path.substring(0, slash).trim('/')
    }

    private fun isScreenshot(segments: List<String>, name: String): Boolean =
        name.startsWith("screenshot_") || name.startsWith("screenshot ") ||
            segments.any { it.lowercase() in SCREENSHOT_FOLDERS }

    private fun isScreenRecording(segments: List<String>, name: String): Boolean {
        if (SCREEN_RECORDING_NAMES.any { name.startsWith(it) }) return true
        var inRecordingFolder = false
        for (segment in segments) {
            val compact = segment.lowercase().filterNot { it == ' ' || it == '_' || it == '-' }
            if (compact in SCREEN_RECORDING_FOLDERS || compact in SCREENSHOT_FOLDERS) {
                inRecordingFolder = true
                break
            }
        }
        if (inRecordingFolder) return true
        // Pixel-style "screen-20240101-101010.mp4" saved straight into Movies/ or DCIM/.
        val first = segments.firstOrNull() ?: return false
        return name.startsWith("screen-") && (first.equals("Movies", true) || first.equals("DCIM", true))
    }

    private fun isCamera(segments: List<String>): Boolean {
        if (segments.isEmpty() || !segments[0].equals("DCIM", ignoreCase = true)) return false
        if (segments.size == 1) return true
        val folder = segments[1]
        val lower = folder.lowercase()
        return lower in CAMERA_FOLDERS || lower.contains("cam") || DCF_FOLDER.matches(folder)
    }
}
