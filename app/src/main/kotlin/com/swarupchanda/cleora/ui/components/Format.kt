package com.swarupchanda.cleora.ui.components

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.StorageCategory
import com.swarupchanda.cleora.domain.util.ByteFormat
import com.swarupchanda.cleora.domain.util.DurationFormat
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

fun formatBytes(bytes: Long): String = ByteFormat.format(bytes)

fun formatDuration(millis: Long): String = DurationFormat.format(millis)

fun formatCount(count: Int): String = String.format(Locale.getDefault(), "%,d", count)

private val dateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
private val dateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault())

fun formatDate(millis: Long): String = if (millis <= 0) "" else dateFormatter.format(Instant.ofEpochMilli(millis))

fun formatDateTime(millis: Long): String = if (millis <= 0) "" else dateTimeFormatter.format(Instant.ofEpochMilli(millis))

/** "3 minutes ago", "Yesterday", ... */
@Composable
fun formatRelative(millis: Long, now: Long = System.currentTimeMillis()): String =
    if (now - millis in 0 until DateUtils.MINUTE_IN_MILLIS) {
        stringResource(R.string.time_just_now)
    } else {
        DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
    }

fun formatResolution(width: Int, height: Int): String = if (width > 0 && height > 0) "$width × $height" else ""

@Composable
fun StorageCategory.label(): String = stringResource(
    when (this) {
        StorageCategory.IMAGES -> R.string.category_images
        StorageCategory.VIDEOS -> R.string.category_videos
        StorageCategory.AUDIO -> R.string.category_audio
        StorageCategory.DOCUMENTS -> R.string.category_documents
        StorageCategory.APPS -> R.string.category_apps
        StorageCategory.DOWNLOADS -> R.string.category_downloads
        StorageCategory.OTHER -> R.string.category_other
        StorageCategory.SYSTEM -> R.string.category_system
    },
)

@get:DrawableRes
val StorageCategory.icon: Int
    get() = when (this) {
        StorageCategory.IMAGES -> R.drawable.ic_image
        StorageCategory.VIDEOS -> R.drawable.ic_movie
        StorageCategory.AUDIO -> R.drawable.ic_music_note
        StorageCategory.DOCUMENTS -> R.drawable.ic_description
        StorageCategory.APPS -> R.drawable.ic_apps
        StorageCategory.DOWNLOADS -> R.drawable.ic_download
        StorageCategory.OTHER -> R.drawable.ic_folder
        StorageCategory.SYSTEM -> R.drawable.ic_smartphone
    }

@Composable
fun StorageCategory.color(): Color {
    val c = CleoraThemeColors.current
    return when (this) {
        StorageCategory.IMAGES -> c.images
        StorageCategory.VIDEOS -> c.videos
        StorageCategory.AUDIO -> c.audio
        StorageCategory.DOCUMENTS -> c.documents
        StorageCategory.APPS -> c.apps
        StorageCategory.DOWNLOADS -> c.downloads
        StorageCategory.OTHER -> c.other
        StorageCategory.SYSTEM -> c.system
    }
}

@get:DrawableRes
val FileType.icon: Int
    get() = when (this) {
        FileType.IMAGE -> R.drawable.ic_image
        FileType.VIDEO -> R.drawable.ic_movie
        FileType.AUDIO -> R.drawable.ic_music_note
        FileType.DOCUMENT -> R.drawable.ic_description
        FileType.PDF -> R.drawable.ic_picture_as_pdf
        FileType.ARCHIVE -> R.drawable.ic_folder_zip
        FileType.APK -> R.drawable.ic_android
        FileType.OTHER -> R.drawable.ic_draft
    }

@Composable
fun FileType.color(): Color {
    val c = CleoraThemeColors.current
    return when (this) {
        FileType.IMAGE -> c.images
        FileType.VIDEO -> c.videos
        FileType.AUDIO -> c.audio
        FileType.DOCUMENT, FileType.PDF -> c.documents
        FileType.ARCHIVE -> c.downloads
        FileType.APK -> c.apps
        FileType.OTHER -> c.other
    }
}

@Composable
fun FileType.label(): String = stringResource(
    when (this) {
        FileType.IMAGE -> R.string.filetype_image
        FileType.VIDEO -> R.string.filetype_video
        FileType.AUDIO -> R.string.filetype_audio
        FileType.DOCUMENT -> R.string.filetype_document
        FileType.PDF -> R.string.filetype_pdf
        FileType.ARCHIVE -> R.string.filetype_archive
        FileType.APK -> R.string.filetype_apk
        FileType.OTHER -> R.string.filetype_other
    },
)
