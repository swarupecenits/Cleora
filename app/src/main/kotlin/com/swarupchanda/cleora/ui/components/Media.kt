package com.swarupchanda.cleora.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.ui.image.ThumbRequest
import com.swarupchanda.cleora.ui.theme.Spacing
import java.io.File

@Composable
fun Thumbnail(
    uri: String,
    isVideo: Boolean,
    version: Long,
    modifier: Modifier = Modifier,
    sizePx: Int = 320,
    contentScale: ContentScale = ContentScale.Crop,
) {
    AsyncImage(
        model = ThumbRequest(uri, isVideo, version, sizePx),
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

@Composable
fun MediaThumbnail(item: MediaItem, modifier: Modifier = Modifier, sizePx: Int = 320) {
    Thumbnail(item.uri, item.kind == MediaKind.VIDEO, item.dateModifiedMillis, modifier, sizePx)
}

/** Thumbnail for images/videos, a tinted type icon for everything else. */
@Composable
fun FileThumbnail(item: FileItem, modifier: Modifier = Modifier, size: Dp = 52.dp) {
    if (item.type == FileType.IMAGE || item.type == FileType.VIDEO) {
        Thumbnail(
            uri = item.uri,
            isVideo = item.type == FileType.VIDEO,
            version = item.modifiedMillis,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp)),
            sizePx = 192,
        )
    } else {
        IconBadge(icon = item.type.icon, tint = item.type.color(), modifier = modifier, size = size)
    }
}

/** Round selection indicator shown on tiles and rows. */
@Composable
fun SelectionCheck(selected: Boolean, modifier: Modifier = Modifier, onDark: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (selected) scheme.primary else if (onDark) Color(0x52000000) else Color.Transparent)
            .border(BorderStroke(2.dp, if (selected) scheme.primary else if (onDark) Color.White else scheme.outline), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
        }
    }
}

/**
 * Square media tile. Tapping the picture opens a preview; tapping the circle (or long-pressing) toggles selection.
 */
@Composable
fun MediaTile(
    item: MediaItem,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = formatBytes(item.sizeBytes),
    badge: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.primary,
    selectable: Boolean = true,
) {
    val selectedDescription = stringResource(if (selected) R.string.a11y_selected else R.string.a11y_not_selected)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .then(if (selected) Modifier.border(BorderStroke(3.dp, MaterialTheme.colorScheme.primary), RoundedCornerShape(14.dp)) else Modifier)
            .combinedClickable(onClick = onOpen, onLongClick = if (selectable) onToggle else null)
            .semantics {
                contentDescription = item.displayName
                if (selectable) {
                    this.selected = selected
                    stateDescription = selectedDescription
                }
            },
    ) {
        MediaThumbnail(item, Modifier.fillMaxSize())
        if (selected) Box(Modifier.fillMaxSize().background(Color(0x33000000)))
        if (item.kind == MediaKind.VIDEO && item.durationMillis > 0) {
            Pill(
                text = formatDuration(item.durationMillis),
                icon = R.drawable.ic_play_arrow,
                container = Color(0x99000000),
                content = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
        }
        if (selectable) {
            // A full 48dp target that also takes long-presses, so a press on the circle toggles exactly once.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clip(CircleShape)
                    .combinedClickable(role = Role.Checkbox, onClick = onToggle, onLongClick = onToggle),
                contentAlignment = Alignment.Center,
            ) { SelectionCheck(selected = selected) }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (badge != null) Pill(text = badge, container = badgeColor, content = Color.White)
            if (label != null) Pill(text = label, container = Color(0x99000000), content = Color.White)
        }
    }
}

/** List row for a file with thumbnail or type icon, details, size and selection. */
@Composable
fun FileRow(
    item: FileItem,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = listOf(item.location, formatDate(item.modifiedMillis)).filter { it.isNotBlank() }.joinToString(" · "),
    selectable: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onOpen, onLongClick = if (selectable) onToggle else null)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumbnail(item)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        Text(formatBytes(item.sizeBytes), style = MaterialTheme.typography.labelLarge)
        if (selectable) {
            Spacer(Modifier.width(Spacing.xs))
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .combinedClickable(role = Role.Checkbox, onClick = onToggle, onLongClick = onToggle),
                contentAlignment = Alignment.Center,
            ) { SelectionCheck(selected, onDark = false) }
        }
    }
}

/** Floating bar summarising the selection with clear/select-all and delete actions. */
@Composable
fun SelectionBar(
    count: Int,
    bytes: Long,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
    onSelectAll: (() -> Unit)? = null,
    deleteLabel: String = stringResource(R.string.action_delete),
) {
    CleoraCard(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
            .fillMaxWidth(),
        padding = PaddingValues(start = Spacing.xl, end = Spacing.md, top = Spacing.md, bottom = Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    pluralStringResource(R.plurals.selected_count, count, formatCount(count)),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(formatBytes(bytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onSelectAll != null) TextButton(onClick = onSelectAll) { Text(stringResource(R.string.action_select_all)) }
            if (onClear != null && count > 0) TextButton(onClick = onClear) { Text(stringResource(R.string.action_clear)) }
            DangerButton(text = deleteLabel, onClick = onDelete, enabled = count > 0)
        }
    }
}

/** Opens a file or media item in another app (viewer, player, PDF reader...). */
fun Context.openExternally(uri: String, mimeType: String?) {
    val parsed = uri.toUri()
    val shareable = if (parsed.scheme == "file") {
        val file = File(parsed.path ?: return)
        FileProvider.getUriForFile(this, "$packageName.files", file)
    } else {
        parsed
    }
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(shareable, mimeType ?: contentResolver.getType(shareable) ?: "*/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, getString(R.string.error_no_app_to_open), Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(this, getString(R.string.error_no_app_to_open), Toast.LENGTH_SHORT).show()
    }
}
