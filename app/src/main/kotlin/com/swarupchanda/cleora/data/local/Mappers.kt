package com.swarupchanda.cleora.data.local

import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileOrigin
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.MessagingBucket
import com.swarupchanda.cleora.domain.model.MessagingInfo
import com.swarupchanda.cleora.domain.model.StorageCategory
import com.swarupchanda.cleora.domain.model.StorageSnapshot

private inline fun <reified E : Enum<E>> enumAt(index: Int?, fallback: E): E =
    if (index == null) fallback else enumValues<E>().getOrElse(index) { fallback }

fun messagingInfoOf(app: Int?, bucket: Int?, sent: Boolean, hidden: Boolean): MessagingInfo? =
    if (app == null) {
        null
    } else {
        MessagingInfo(
            app = enumAt(app, MessagingApp.OTHER),
            bucket = enumAt(bucket, MessagingBucket.OTHER),
            isSent = sent,
            isHidden = hidden,
        )
    }

fun MediaEntity.toDomain(): MediaItem = MediaItem(
    id = id,
    uri = uri,
    kind = enumAt(kind, MediaKind.IMAGE),
    displayName = displayName,
    relativePath = relativePath,
    absolutePath = absolutePath,
    mimeType = mimeType,
    sizeBytes = size,
    dateTakenMillis = dateTaken,
    dateModifiedMillis = dateModified,
    dateAddedMillis = dateAdded,
    width = width,
    height = height,
    durationMillis = duration,
    source = enumAt(source, MediaSource.OTHER),
    messaging = messagingInfoOf(messagingApp, messagingBucket, messagingSent, messagingHidden),
    bucketName = bucketName,
    isFavorite = isFavorite,
    sha256 = sha256,
    perceptualHash = phash,
)

fun FileEntity.toDomain(): FileItem = FileItem(
    key = key,
    uri = uri,
    name = name,
    extension = extension,
    path = path,
    location = location,
    sizeBytes = size,
    modifiedMillis = modified,
    type = enumAt(type, FileType.OTHER),
    origin = enumAt(origin, FileOrigin.FILE_SYSTEM),
    mimeType = mimeType,
    messaging = messagingInfoOf(messagingApp, messagingBucket, messagingSent, messagingHidden),
    treeUri = treeUri,
)

/** A media item presented as a file, for lists that mix media and other files. */
fun MediaItem.asFileItem(): FileItem {
    val ext = displayName.substringAfterLast('.', "").lowercase()
    return FileItem(
        key = ItemKey.media(id),
        uri = uri,
        name = displayName,
        extension = ext,
        path = absolutePath,
        location = folder,
        sizeBytes = sizeBytes,
        modifiedMillis = dateModifiedMillis,
        type = when (kind) {
            MediaKind.IMAGE -> FileType.IMAGE
            MediaKind.VIDEO -> FileType.VIDEO
            MediaKind.AUDIO -> FileType.AUDIO
        },
        origin = FileOrigin.MEDIA_STORE,
        mimeType = mimeType,
        mediaId = id,
        messaging = messaging,
    )
}

fun SnapshotEntity.toDomain(): StorageSnapshot = StorageSnapshot(
    timestampMillis = timestamp,
    totalBytes = total,
    usedBytes = used,
    categories = mapOf(
        StorageCategory.IMAGES to images,
        StorageCategory.VIDEOS to videos,
        StorageCategory.AUDIO to audio,
        StorageCategory.DOCUMENTS to documents,
        StorageCategory.APPS to apps,
        StorageCategory.DOWNLOADS to downloads,
        StorageCategory.OTHER to other,
    ),
)
