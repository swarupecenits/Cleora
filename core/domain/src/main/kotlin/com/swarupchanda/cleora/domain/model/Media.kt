package com.swarupchanda.cleora.domain.model

/** Kind of item indexed from MediaStore. */
enum class MediaKind { IMAGE, VIDEO, AUDIO }

/** Most likely origin of a media item, derived from its folder and file name. */
enum class MediaSource { CAMERA, SCREENSHOT, SCREEN_RECORDING, DOWNLOAD, MESSAGING, OTHER }

enum class MessagingApp(val label: String) {
    WHATSAPP("WhatsApp"),
    WHATSAPP_BUSINESS("WhatsApp Business"),
    TELEGRAM("Telegram"),
    SIGNAL("Signal"),
    OTHER("Other messaging apps"),
}

/** Media sub-folder of a messaging app, e.g. "WhatsApp Images" or ".Statuses". */
enum class MessagingBucket {
    IMAGES,
    VIDEOS,
    GIFS,
    VOICE_NOTES,
    VIDEO_NOTES,
    AUDIO,
    DOCUMENTS,
    STICKERS,
    STATUSES,
    PROFILE_PHOTOS,
    OTHER,
}

/** How safe it usually is to remove a group of files. */
enum class CleanupSafety { SAFE, REVIEW }

data class MessagingInfo(
    val app: MessagingApp,
    val bucket: MessagingBucket,
    /** True for copies of media the user sent (WhatsApp "Sent" folders). */
    val isSent: Boolean = false,
    /** True when the file lives in a folder MediaStore does not index (dot-folders or .nomedia). */
    val isHidden: Boolean = false,
) {
    val safety: CleanupSafety
        get() = when (bucket) {
            MessagingBucket.STATUSES, MessagingBucket.PROFILE_PHOTOS -> CleanupSafety.SAFE
            else -> CleanupSafety.REVIEW
        }
}

/** A photo, video or audio file indexed from MediaStore. */
data class MediaItem(
    val id: Long,
    val uri: String,
    val kind: MediaKind,
    val displayName: String,
    /** MediaStore RELATIVE_PATH, for example "DCIM/Camera/". */
    val relativePath: String,
    val absolutePath: String?,
    val mimeType: String?,
    val sizeBytes: Long,
    val dateTakenMillis: Long?,
    val dateModifiedMillis: Long,
    val dateAddedMillis: Long,
    val width: Int,
    val height: Int,
    val durationMillis: Long,
    val source: MediaSource,
    val messaging: MessagingInfo?,
    val bucketName: String?,
    val isFavorite: Boolean,
    val sha256: String? = null,
    val perceptualHash: Long? = null,
) {
    /** Best guess of when the photo or video was captured. */
    val captureTimeMillis: Long
        get() = dateTakenMillis?.takeIf { it > 0 } ?: dateModifiedMillis.takeIf { it > 0 } ?: dateAddedMillis

    val pixelCount: Long get() = width.toLong() * height.toLong()

    /** Human readable folder, e.g. "DCIM/Camera". */
    val folder: String get() = relativePath.trimEnd('/')

    val key: String get() = ItemKey.media(id)
}
