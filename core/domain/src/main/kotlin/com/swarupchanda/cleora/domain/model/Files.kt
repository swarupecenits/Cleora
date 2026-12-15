package com.swarupchanda.cleora.domain.model

enum class FileType { IMAGE, VIDEO, AUDIO, DOCUMENT, PDF, ARCHIVE, APK, OTHER }

/** Where a file record came from. */
enum class FileOrigin {
    /** Indexed by MediaStore (photos, videos, audio). */
    MEDIA_STORE,

    /** Found by walking shared storage with "All files access". */
    FILE_SYSTEM,

    /** Found inside a folder the user granted through the Storage Access Framework. */
    DOCUMENT_TREE,
}

/** Any file CLEORA can show, size and (with consent) delete. */
data class FileItem(
    /** Stable unique key, see [ItemKey]. */
    val key: String,
    /** content:// or file:// URI used to open or delete the file. */
    val uri: String,
    val name: String,
    /** Lower-case extension without the dot, empty when there is none. */
    val extension: String,
    /** Absolute path when known. */
    val path: String?,
    /** Human readable parent folder, e.g. "Download/Telegram". */
    val location: String,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val type: FileType,
    val origin: FileOrigin,
    val mimeType: String? = null,
    val mediaId: Long? = null,
    val messaging: MessagingInfo? = null,
    /** SAF tree the document belongs to, for DOCUMENT_TREE files. */
    val treeUri: String? = null,
)

/** Stable string keys that identify media and file records across the app. */
object ItemKey {
    private const val MEDIA = "m:"
    private const val FILE = "f:"
    private const val DOCUMENT = "d:"

    fun media(id: Long): String = MEDIA + id
    fun file(absolutePath: String): String = FILE + absolutePath
    fun document(documentUri: String): String = DOCUMENT + documentUri

    fun mediaIdOrNull(key: String): Long? =
        if (key.startsWith(MEDIA)) key.substring(MEDIA.length).toLongOrNull() else null

    fun isMedia(key: String): Boolean = key.startsWith(MEDIA)
    fun isFile(key: String): Boolean = key.startsWith(FILE)
    fun isDocument(key: String): Boolean = key.startsWith(DOCUMENT)
}
