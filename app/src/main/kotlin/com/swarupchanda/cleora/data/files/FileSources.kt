package com.swarupchanda.cleora.data.files

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.swarupchanda.cleora.domain.classify.MessagingPaths
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

/**
 * Files no walk may list or offer for cleaning: ".nomedia" keeps a folder (such as WhatsApp's Sent media) out of
 * the gallery, and ".trashed-" / ".pending-" files belong to MediaStore's trash and in-progress writes.
 */
internal fun isSystemMarker(name: String): Boolean =
    name.equals(".nomedia", ignoreCase = true) || name.startsWith(".trashed-") || name.startsWith(".pending-")

/** A regular file discovered by a walk. [relativePath] is relative to the storage root and includes the name. */
data class WalkedFile(
    val uri: String,
    val absolutePath: String?,
    val relativePath: String,
    val name: String,
    val size: Long,
    val modifiedMillis: Long,
    val mimeType: String?,
)

/** Walks shared storage with java.io (needs "All files access", or legacy storage on Android 10). */
@Singleton
class FileSystemSource @Inject constructor() {

    fun walk(
        root: File,
        includeHidden: Boolean,
        isActive: () -> Boolean,
        onDirectory: () -> Unit,
        onFile: (WalkedFile) -> Unit,
    ) {
        val rootPath = root.absolutePath.trimEnd('/')
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            if (!isActive()) return
            val dir = stack.removeLast()
            val relativeDir = dir.absolutePath.removePrefix(rootPath).replace(File.separatorChar, '/').trimStart('/')
            if (isRestricted(relativeDir)) continue
            onDirectory()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                val name = child.name
                if (child.isDirectory) {
                    val childRelative = if (relativeDir.isEmpty()) name else "$relativeDir/$name"
                    if (name.startsWith('.') && !includeHidden && !isMessagingFolder(childRelative)) continue
                    stack.addLast(child)
                } else if (child.isFile) {
                    if (isSystemMarker(name)) continue
                    if (name.startsWith('.') && !includeHidden && !isMessagingFolder(relativeDir)) continue
                    val size = child.length()
                    if (size <= 0) continue
                    onFile(
                        WalkedFile(
                            uri = Uri.fromFile(child).toString(),
                            absolutePath = child.absolutePath,
                            relativePath = if (relativeDir.isEmpty()) name else "$relativeDir/$name",
                            name = name,
                            size = size,
                            modifiedMillis = child.lastModified(),
                            mimeType = null,
                        ),
                    )
                }
            }
        }
    }

    private fun isRestricted(relativeDir: String): Boolean {
        val lower = relativeDir.lowercase()
        return lower == "android/data" || lower.startsWith("android/data/") ||
            lower == "android/obb" || lower.startsWith("android/obb/")
    }

    private fun isMessagingFolder(relativeDir: String): Boolean = MessagingPaths.detect("$relativeDir/x") != null
}

/** Walks a folder the user granted through the Storage Access Framework. */
@Singleton
class DocumentTreeSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val resolver get() = context.contentResolver

    fun walk(treeUri: Uri, isActive: () -> Boolean, onFile: (WalkedFile) -> Unit) {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val stack = ArrayDeque<String>()
        stack.addLast(rootId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        while (stack.isNotEmpty()) {
            if (!isActive()) return
            val parentId = stack.removeLast()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            try {
                resolver.query(childrenUri, projection, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: id.substringAfterLast('/')
                        val mime = c.getString(2)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            stack.addLast(id)
                            continue
                        }
                        val size = if (c.isNull(3)) 0L else c.getLong(3)
                        if (size <= 0) continue
                        if (isSystemMarker(name)) continue
                        onFile(
                            WalkedFile(
                                uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString(),
                                absolutePath = null,
                                relativePath = relativeFromDocumentId(id),
                                name = name,
                                size = size,
                                modifiedMillis = if (c.isNull(4)) 0L else c.getLong(4),
                                mimeType = mime,
                            ),
                        )
                    }
                }
            } catch (_: Exception) {
                // An unreadable sub-folder is skipped; the rest of the tree is still walked.
            }
        }
    }

    /** "primary:Android/media/x/y.jpg" -> "Android/media/x/y.jpg". */
    private fun relativeFromDocumentId(id: String): String = id.substringAfter(':', id)

    /**
     * Where a document of the system's external storage provider lives on disk, such as
     * "/storage/emulated/0/Android/media/x/y.jpg", or null for other providers.
     */
    fun storagePathOf(documentUri: String): String? {
        val uri = documentUri.toUri()
        if (uri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val volume = id.substringBefore(':', "")
        if (volume.isEmpty()) return null
        val root = if (volume == "primary") Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') else "/storage/$volume"
        return root + "/" + id.substringAfter(':')
    }

    /** Human readable label for a granted tree, e.g. "WhatsApp/Media". */
    fun labelOf(treeUri: Uri): String {
        val id = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return treeUri.toString()
        val path = relativeFromDocumentId(id).trimEnd('/')
        if (path.isEmpty()) return "Storage"
        val parts = path.split('/')
        return parts.takeLast(2).joinToString("/")
    }
}
