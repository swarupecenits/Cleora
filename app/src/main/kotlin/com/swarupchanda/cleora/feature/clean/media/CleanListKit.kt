package com.swarupchanda.cleora.feature.clean.media

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.util.ByteFormat
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.Pill
import com.swarupchanda.cleora.ui.components.SelectionBar
import com.swarupchanda.cleora.ui.components.SelectionCheck
import com.swarupchanda.cleora.ui.theme.Motion
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular

/*
 * Building blocks shared by the media, large-file and messaging lists: summary header, selection controls,
 * sort menu, selectable tiles and the floating selection bar.
 */

/** Space to keep below scrolling content so the floating selection bar never covers the last items. */
internal val SelectionBarSpace = 112.dp

/** Dark scrim behind labels drawn on top of images. */
internal val ImageScrim = Color(0x99000000)

/** Lets a full-width item inside horizontally padded lazy content reach the screen edges (scrolling chip rows). */
internal fun Modifier.bleedHorizontally(amount: Dp): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val extra = amount.roundToPx()
        val width = constraints.maxWidth + extra * 2
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
    }
}

/** Header card with the total size as a big number and a caption such as "23 videos above 100 MB". */
@Composable
internal fun CleanSummaryCard(
    bytes: Long,
    caption: String,
    modifier: Modifier = Modifier,
    updating: Boolean = false,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val (number, unit) = remember(bytes) { ByteFormat.split(bytes) }
    CleoraCard(modifier.fillMaxWidth()) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Row {
                Text(
                    number,
                    style = MaterialTheme.typography.displaySmall.tabular(),
                    modifier = Modifier.alignByBaseline(),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    unit,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Text(caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (updating) {
            Spacer(Modifier.height(Spacing.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    stringResource(R.string.clean_media_updating),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        extra()
    }
}

/** Round tri-state indicator matching [SelectionCheck]. */
@Composable
internal fun TriStateCheck(state: ToggleableState, modifier: Modifier = Modifier) {
    if (state == ToggleableState.Indeterminate) {
        Box(
            modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(width = 12.dp, height = 2.5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onPrimary),
            )
        }
    } else {
        SelectionCheck(selected = state == ToggleableState.On, modifier = modifier, onDark = false)
    }
}

internal fun selectionState(selected: Int, total: Int): ToggleableState = when {
    selected <= 0 || total <= 0 -> ToggleableState.Off
    selected >= total -> ToggleableState.On
    else -> ToggleableState.Indeterminate
}

/** "Select all / Deselect all" toggle with optional trailing controls (usually the sort menu). */
@Composable
internal fun SelectionControls(
    selected: Int,
    total: Int,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val state = selectionState(selected, total)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .triStateToggleable(
                    state = state,
                    enabled = total > 0,
                    role = Role.Checkbox,
                    onClick = { if (state == ToggleableState.On) onClear() else onSelectAll() },
                )
                .heightIn(min = 48.dp)
                .padding(horizontal = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TriStateCheck(state)
            Spacer(Modifier.width(Spacing.md))
            Text(
                stringResource(if (state == ToggleableState.On) R.string.clean_media_deselect_all else R.string.action_select_all),
                style = MaterialTheme.typography.labelLarge,
                color = if (total > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** Compact "Sort: Largest" button that opens a menu of [options]. */
@Composable
internal fun <T> SortMenu(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val current = label(selected)
    val description = stringResource(R.string.clean_media_sort_by, current)
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = description },
        ) {
            Icon(painterResource(R.drawable.ic_sort), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.xs))
            Text(current, style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(16.dp),
        ) {
            options.forEach { option ->
                val isCurrent = option == selected
                DropdownMenuItem(
                    text = { Text(label(option), style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        expanded = false
                        if (!isCurrent) onSelect(option)
                    },
                    trailingIcon = if (isCurrent) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                    } else {
                        null
                    },
                    modifier = Modifier.semantics { this.selected = isCurrent },
                )
            }
        }
    }
}

/** 48dp round checkbox used at the end of list rows. */
@Composable
internal fun SelectCheckButton(
    selected: Boolean,
    onToggle: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        SelectionCheck(selected, onDark = false)
    }
}

/**
 * Square tile with the same look as the shared media tile: tapping opens a preview, tapping the circle (or a
 * long press) toggles the selection. Labels are drawn as pills: [topLabel] top-left, [bottomLabels] stacked
 * bottom-left so long values never collide with the selection circle.
 */
@Composable
internal fun SelectableTile(
    name: String,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    topLabel: String? = null,
    @DrawableRes topIcon: Int? = null,
    bottomLabels: List<String> = emptyList(),
    background: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val stateText = stringResource(if (selected) R.string.a11y_selected else R.string.a11y_not_selected)
    val openLabel = stringResource(R.string.clean_media_preview)
    val toggleLabel = stringResource(if (selected) R.string.clean_media_deselect else R.string.clean_media_select)
    val checkDescription = stringResource(R.string.clean_media_select_item, name)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .then(if (selected) Modifier.border(BorderStroke(3.dp, MaterialTheme.colorScheme.primary), shape) else Modifier)
            .combinedClickable(
                onClickLabel = openLabel,
                onLongClickLabel = toggleLabel,
                onLongClick = onToggle,
                onClick = onOpen,
            )
            .semantics {
                contentDescription = name
                this.selected = selected
                stateDescription = stateText
            },
    ) {
        background()
        if (selected) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x33000000)),
            )
        }
        if (topLabel != null) {
            Pill(
                text = topLabel,
                icon = topIcon,
                container = ImageScrim,
                content = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(44.dp)
                .clip(RoundedCornerShape(bottomStart = 22.dp))
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { contentDescription = checkDescription },
        ) {
            SelectionCheck(
                selected = selected,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
            )
        }
        if (bottomLabels.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                bottomLabels.forEach { label -> Pill(text = label, container = ImageScrim, content = Color.White) }
            }
        }
    }
}

private class LastSelection {
    var count = 0
    var bytes = 0L
}

/** Floating [SelectionBar] that slides in while something is selected. */
@Composable
internal fun BoxScope.FloatingSelectionBar(
    count: Int,
    bytes: Long,
    onDelete: () -> Unit,
    onClear: () -> Unit,
) {
    // Keeps the last numbers on screen while the bar animates out, instead of flashing "0 selected".
    val last = remember { LastSelection() }
    if (count > 0) {
        last.count = count
        last.bytes = bytes
    }
    AnimatedVisibility(
        visible = count > 0,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically(tween(Motion.MEDIUM, easing = Motion.Emphasized)) { it } + fadeIn(tween(Motion.SHORT)),
        exit = slideOutVertically(tween(Motion.SHORT)) { it } + fadeOut(tween(Motion.SHORT)),
    ) {
        SelectionBar(count = last.count, bytes = last.bytes, onDelete = onDelete, onClear = onClear)
    }
}
