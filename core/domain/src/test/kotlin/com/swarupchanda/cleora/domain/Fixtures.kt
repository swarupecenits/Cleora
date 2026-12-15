package com.swarupchanda.cleora.domain

import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileOrigin
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingInfo

const val DAY: Long = 86_400_000L
const val NOW: Long = 1_800_000_000_000L

fun media(
    id: Long,
    kind: MediaKind = MediaKind.IMAGE,
    source: MediaSource = MediaSource.CAMERA,
    relativePath: String = "DCIM/Camera/",
    sizeBytes: Long = 1_000_000,
    captureMillis: Long = NOW - DAY,
    dateAddedMillis: Long = captureMillis,
    dateModifiedMillis: Long = captureMillis,
    width: Int = 4000,
    height: Int = 3000,
    messaging: MessagingInfo? = null,
    favorite: Boolean = false,
    sha256: String? = null,
    perceptualHash: Long? = null,
): MediaItem = MediaItem(
    id = id,
    uri = "content://media/external/images/media/$id",
    kind = kind,
    displayName = "IMG_$id.jpg",
    relativePath = relativePath,
    absolutePath = "/storage/emulated/0/${relativePath}IMG_$id.jpg",
    mimeType = if (kind == MediaKind.VIDEO) "video/mp4" else "image/jpeg",
    sizeBytes = sizeBytes,
    dateTakenMillis = captureMillis,
    dateModifiedMillis = dateModifiedMillis,
    dateAddedMillis = dateAddedMillis,
    width = width,
    height = height,
    durationMillis = 0,
    source = source,
    messaging = messaging,
    bucketName = relativePath.trimEnd('/').substringAfterLast('/'),
    isFavorite = favorite,
    sha256 = sha256,
    perceptualHash = perceptualHash,
)

fun file(
    path: String,
    sizeBytes: Long = 1_000_000,
    modifiedMillis: Long = NOW - DAY,
    type: FileType = FileType.DOCUMENT,
    mediaId: Long? = null,
    messaging: MessagingInfo? = null,
    key: String = ItemKey.file(path),
): FileItem = FileItem(
    key = key,
    uri = "file://$path",
    name = path.substringAfterLast('/'),
    extension = path.substringAfterLast('.', ""),
    path = path,
    location = path.removePrefix("/storage/emulated/0/").substringBeforeLast('/', ""),
    sizeBytes = sizeBytes,
    modifiedMillis = modifiedMillis,
    type = type,
    origin = FileOrigin.FILE_SYSTEM,
    mediaId = mediaId,
    messaging = messaging,
)
