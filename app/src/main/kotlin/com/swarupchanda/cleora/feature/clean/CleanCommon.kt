package com.swarupchanda.cleora.feature.clean

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.StatBlock
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular

/** Banner for missing or limited (Android 14 "selected photos") media access; nothing when access is full. */
@Composable
internal fun MediaAccessBanner(access: AccessState, onRequest: () -> Unit, modifier: Modifier = Modifier) {
    when {
        !access.hasAnyVisualMedia -> InfoBanner(
            title = stringResource(R.string.clean_hub_permission_title),
            text = stringResource(R.string.clean_hub_permission_body),
            icon = R.drawable.ic_lock,
            tone = BannerTone.WARNING,
            actionLabel = stringResource(R.string.action_allow),
            onAction = onRequest,
            modifier = modifier,
        )
        access.visualPartial -> InfoBanner(
            title = stringResource(R.string.clean_hub_partial_title),
            text = stringResource(R.string.clean_hub_partial_body),
            icon = R.drawable.ic_lock,
            actionLabel = stringResource(R.string.clean_hub_partial_action),
            onAction = onRequest,
            modifier = modifier,
        )
    }
}

/** Summary card: a big tabular byte count with its caption, then a row of smaller stats and an optional note. */
@Composable
internal fun SavingsHeader(
    bytes: Long,
    caption: String,
    stats: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    note: String? = null,
) {
    CleoraCard(modifier.fillMaxWidth()) {
        Text(formatBytes(bytes), style = MaterialTheme.typography.displaySmall.tabular(), color = accent, maxLines = 1)
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (stats.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxl)) {
                stats.forEach { (value, label) -> StatBlock(value = value, label = label) }
            }
        }
        if (note != null) {
            Spacer(Modifier.height(Spacing.lg))
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Non-lazy grid for the few items of one group inside a lazy list, laid out row by row in [columns] columns.
 * Compute [columns] once per screen with [gridColumns] rather than measuring inside every list item.
 */
@Composable
internal fun <T> GroupGrid(
    items: List<T>,
    columns: Int,
    modifier: Modifier = Modifier,
    spacing: Dp = 6.dp,
    cell: @Composable (T) -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing + Spacing.xs)) {
        items.chunked(columns.coerceAtLeast(1)).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                row.forEach { item ->
                    Column(Modifier.weight(1f)) { cell(item) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** How many cells of at least [minCellWidth] fit in [width] with [spacing] between them. */
internal fun gridColumns(width: Dp, minCellWidth: Dp, spacing: Dp = 6.dp, minColumns: Int = 2, maxColumns: Int = 6): Int =
    ((width + spacing) / (minCellWidth + spacing)).toInt().coerceIn(minColumns, maxColumns)

/** Padding that keeps the last list items clear of the floating selection bar. */
private val FloatingBarClearance = 128.dp

/** Bottom padding for list content on full-screen detail screens. */
internal fun listBottomPadding(selectionVisible: Boolean, extra: Dp = 0.dp): Dp =
    (if (selectionVisible) FloatingBarClearance else Spacing.xxl) + extra

