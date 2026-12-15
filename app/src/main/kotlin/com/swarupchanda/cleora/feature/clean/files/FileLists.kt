package com.swarupchanda.cleora.feature.clean.files

import android.content.Context
import android.provider.DocumentsContract
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileOrigin
import com.swarupchanda.cleora.ui.components.openExternally
import com.swarupchanda.cleora.ui.theme.Spacing
import kotlinx.coroutines.CancellationException

/** Authority of Android's shared-storage documents provider (the one behind the system folder picker). */
internal const val EXTERNAL_STORAGE_DOCUMENTS = "com.android.externalstorage.documents"

private val EMULATED_ROOT = Regex("^/storage/emulated/\\d+/")
private const val SELF_PRIMARY = "/storage/self/primary/"
private const val STORAGE = "/storage/"

/**
 * The same file can be listed twice: from MediaStore and from a granted folder (or from a file walk that ran while
 * MediaStore was unreadable). Keeps the MediaStore copy, which can go to the system trash and opens in the viewer,
 * and drops the other records of the same file. Order is preserved.
 */
internal fun List<FileItem>.withoutMirrors(): List<FileItem> {
    if (size < 2) return this
    val seen = HashSet<String>(size * 2)
    for (item in this) if (item.origin == FileOrigin.MEDIA_STORE) storageKeyOf(item)?.let(seen::add)
    val result = ArrayList<FileItem>(size)
    for (item in this) {
        if (item.origin == FileOrigin.MEDIA_STORE) {
            result += item
            continue
        }
        val key = storageKeyOf(item)
        if (key == null || seen.add(key)) result += item
    }
    return if (result.size == size) this else result
}

/** "primary:dcim/camera/x.jpg" style identity of a file on shared storage, or null when it can't be resolved. */
internal fun storageKeyOf(item: FileItem): String? {
    val key = when (item.origin) {
        FileOrigin.DOCUMENT_TREE -> documentIdOf(item.uri)?.let { id ->
            if (id.startsWith("raw:")) volumeKeyOf(id.removePrefix("raw:")) else id
        }
        FileOrigin.FILE_SYSTEM -> item.path?.let(::volumeKeyOf)
        FileOrigin.MEDIA_STORE -> item.path?.let(::volumeKeyOf)
            ?: ("primary:" + if (item.location.isEmpty()) item.name else "${item.location}/${item.name}")
    }
    return key?.lowercase()
}

private fun documentIdOf(uri: String): String? =
    runCatching { DocumentsContract.getDocumentId(uri.toUri()) }.getOrNull()

/** "/storage/emulated/0/DCIM/x.jpg" -> "primary:DCIM/x.jpg", "/storage/1A2B-3C4D/x.mp4" -> "1A2B-3C4D:x.mp4". */
private fun volumeKeyOf(absolutePath: String): String? {
    val path = absolutePath.replace('\\', '/')
    EMULATED_ROOT.find(path)?.let { return "primary:" + path.substring(it.range.last + 1) }
    if (path.startsWith(SELF_PRIMARY)) return "primary:" + path.substring(SELF_PRIMARY.length)
    if (path.startsWith(STORAGE)) {
        val rest = path.substring(STORAGE.length)
        val slash = rest.indexOf('/')
        if (slash > 0) return rest.substring(0, slash) + ":" + rest.substring(slash + 1)
    }
    return null
}

/**
 * Folder path of a granted tree relative to its volume, e.g. "Android/media/com.whatsapp/WhatsApp/Media";
 * "" for a whole volume, null when the URI isn't a shared-storage tree.
 */
internal fun treePathOf(treeUri: String): String? {
    val uri = treeUri.toUri()
    if (uri.authority != EXTERNAL_STORAGE_DOCUMENTS) return null
    val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    return id.substringAfter(':', "").trim('/')
}

/** Media opens in CLEORA's viewer, anything else in another app. */
internal fun Context.openFileItem(item: FileItem, onOpenMedia: (Long) -> Unit) {
    val mediaId = item.mediaId
    if (mediaId != null) onOpenMedia(mediaId) else openExternally(item.uri, item.mimeType)
}

/** Runs a folder-grant operation, reporting failure instead of crashing; cancellation still propagates. */
internal suspend fun succeeded(block: suspend () -> Unit): Boolean = try {
    block()
    true
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}

/** Last two folders of a long location: "WhatsApp Images/Sent". */
internal fun shortLocation(location: String): String =
    location.split('/').filter { it.isNotEmpty() }.takeLast(2).joinToString("/")

/** A folder CLEORA was given access to, with a Remove action. */
@Composable
internal fun GrantedFolderRow(
    label: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int = R.drawable.ic_folder,
) {
    val removeDescription = stringResource(R.string.clean_files_remove_folder_a11y, label)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(Spacing.md))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onRemove,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.semantics { contentDescription = removeDescription },
        ) {
            Text(stringResource(R.string.action_remove))
        }
    }
}
