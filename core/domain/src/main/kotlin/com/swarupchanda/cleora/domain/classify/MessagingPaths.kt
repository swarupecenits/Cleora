package com.swarupchanda.cleora.domain.classify

import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.MessagingBucket
import com.swarupchanda.cleora.domain.model.MessagingInfo

/** A messaging media folder the user can grant through the Storage Access Framework. */
data class MessagingRoot(val app: MessagingApp, val relativePath: String)

object MessagingPaths {
    /** Media roots of the supported messaging apps, modern scoped-storage locations first. */
    val grantableRoots: List<MessagingRoot> = listOf(
        MessagingRoot(MessagingApp.WHATSAPP, "Android/media/com.whatsapp/WhatsApp/Media"),
        MessagingRoot(MessagingApp.WHATSAPP_BUSINESS, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media"),
        MessagingRoot(MessagingApp.TELEGRAM, "Android/media/org.telegram.messenger/Telegram"),
        MessagingRoot(MessagingApp.WHATSAPP, "WhatsApp/Media"),
        MessagingRoot(MessagingApp.WHATSAPP_BUSINESS, "WhatsApp Business/Media"),
        MessagingRoot(MessagingApp.TELEGRAM, "Telegram"),
    )

    // Bucket folder names after the app prefix ("WhatsApp Business ", "WhatsApp ", "Telegram ") is removed.
    private val BUCKETS: Map<String, MessagingBucket> = mapOf(
        "images" to MessagingBucket.IMAGES,
        "video" to MessagingBucket.VIDEOS,
        "videos" to MessagingBucket.VIDEOS,
        "animated gifs" to MessagingBucket.GIFS,
        "voice notes" to MessagingBucket.VOICE_NOTES,
        "video notes" to MessagingBucket.VIDEO_NOTES,
        "audio" to MessagingBucket.AUDIO,
        "documents" to MessagingBucket.DOCUMENTS,
        "stickers" to MessagingBucket.STICKERS,
        "sticker" to MessagingBucket.STICKERS,
        "backup excluded stickers" to MessagingBucket.STICKERS,
        "profile photos" to MessagingBucket.PROFILE_PHOTOS,
    )
    private val BUCKET_PREFIXES = arrayOf("whatsapp business ", "whatsapp ", "telegram ")
    private val TELEGRAM_BUCKETS = setOf(
        "telegram images", "telegram video", "telegram documents", "telegram audio",
        "telegram stickers", "telegram sticker",
    )
    private val TELEGRAM_PACKAGES = setOf("org.telegram.messenger", "org.telegram.messenger.web")

    // Standard folders Signal exports attachments to ("Pictures/Signal", "Movies/Signal", ...).
    private val SIGNAL_PARENTS = mapOf(
        "pictures" to MessagingBucket.IMAGES,
        "dcim" to MessagingBucket.IMAGES,
        "movies" to MessagingBucket.VIDEOS,
        "music" to MessagingBucket.AUDIO,
        "documents" to MessagingBucket.DOCUMENTS,
    )
    private val HIDDEN_BUCKETS = setOf(MessagingBucket.STATUSES, MessagingBucket.STICKERS, MessagingBucket.VOICE_NOTES)

    /**
     * Detects messaging-app media from a relative path, an absolute path or a SAF document id. A path
     * ending with '/' is a folder; otherwise the last segment is treated as the file name.
     */
    fun detect(path: String): MessagingInfo? {
        val normalized = StoragePaths.normalize(path)
        if (normalized.isEmpty()) return null
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        val folderCount = if (normalized.endsWith('/')) segments.size else segments.size - 1
        for (i in segments.indices) {
            val segment = segments[i]
            val next = segments.getOrNull(i + 1)
            when {
                segment.equals("WhatsApp", ignoreCase = true) && next.equals("Media", ignoreCase = true) ->
                    return folderInfo(MessagingApp.WHATSAPP, segments, i + 2, folderCount)
                segment.equals("WhatsApp Business", ignoreCase = true) && next.equals("Media", ignoreCase = true) ->
                    return folderInfo(MessagingApp.WHATSAPP_BUSINESS, segments, i + 2, folderCount)
                segment.equals("Telegram", ignoreCase = true) && isTelegramRoot(segments, i) ->
                    return folderInfo(MessagingApp.TELEGRAM, segments, i + 1, folderCount)
                segment.equals("Signal", ignoreCase = true) && i < folderCount && isSignalRoot(segments, i) ->
                    return signalInfo(segments, i, folderCount)
            }
        }
        return null
    }

    private fun isTelegramRoot(segments: List<String>, index: Int): Boolean =
        index == 0 ||
            segments[index - 1].lowercase() in TELEGRAM_PACKAGES ||
            segments.getOrNull(index + 1)?.lowercase() in TELEGRAM_BUCKETS

    private fun isSignalRoot(segments: List<String>, index: Int): Boolean =
        index == 0 || (index == 1 && segments[0].lowercase() in SIGNAL_PARENTS)

    private fun folderInfo(app: MessagingApp, segments: List<String>, bucketIndex: Int, folderCount: Int): MessagingInfo {
        val bucket = segments.getOrNull(bucketIndex)?.let(::bucketOf) ?: MessagingBucket.OTHER
        val child = segments.getOrNull(bucketIndex + 1)
        val isSent = bucket != MessagingBucket.OTHER && child.equals("Sent", ignoreCase = true)
        val isPrivate = bucket != MessagingBucket.OTHER && child.equals("Private", ignoreCase = true)
        val isHidden = isSent || isPrivate || bucket in HIDDEN_BUCKETS || hasDotFolder(segments, folderCount)
        return MessagingInfo(app, bucket, isSent = isSent, isHidden = isHidden)
    }

    private fun signalInfo(segments: List<String>, index: Int, folderCount: Int): MessagingInfo {
        val fromFile = if (folderCount < segments.size) bucketOfFile(segments.last()) else null
        val fromParent = if (index == 1) SIGNAL_PARENTS[segments[0].lowercase()] else null
        val bucket = fromFile ?: fromParent ?: MessagingBucket.OTHER
        return MessagingInfo(MessagingApp.SIGNAL, bucket, isHidden = hasDotFolder(segments, folderCount))
    }

    private fun bucketOf(folder: String): MessagingBucket? {
        val name = folder.lowercase()
        if (name == ".statuses") return MessagingBucket.STATUSES
        for (prefix in BUCKET_PREFIXES) {
            if (name.startsWith(prefix)) return BUCKETS[name.substring(prefix.length)]
        }
        return null
    }

    private fun bucketOfFile(fileName: String): MessagingBucket? = when (FileTypeClassifier.classify(fileName)) {
        FileType.IMAGE -> MessagingBucket.IMAGES
        FileType.VIDEO -> MessagingBucket.VIDEOS
        FileType.AUDIO -> MessagingBucket.AUDIO
        FileType.DOCUMENT, FileType.PDF -> MessagingBucket.DOCUMENTS
        else -> null
    }

    private fun hasDotFolder(segments: List<String>, folderCount: Int): Boolean {
        for (i in 0 until folderCount) if (segments[i].startsWith('.')) return true
        return false
    }
}
