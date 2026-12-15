package com.swarupchanda.cleora.feature.clean.duplicates

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.domain.model.DuplicateGroup
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.feature.clean.GroupGrid
import com.swarupchanda.cleora.feature.clean.MediaAccessBanner
import com.swarupchanda.cleora.feature.clean.SavingsHeader
import com.swarupchanda.cleora.feature.clean.gridColumns
import com.swarupchanda.cleora.feature.clean.listBottomPadding
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.ChoiceChips
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.DangerButton
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.MediaTile
import com.swarupchanda.cleora.ui.components.SelectionBar
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import kotlinx.coroutines.launch

private const val DELETE_SOURCE = "duplicates"

/** Exact duplicates (same SHA-256), grouped, with one copy suggested to keep in every group. */
@Composable
fun DuplicatesScreen(
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: DuplicatesViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val content by viewModel.content.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val access by viewModel.access.collectAsStateWithLifecycle()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::refreshAccess)
    // Number of fully selected groups awaiting the extra confirmation; 0 when no dialog is shown.
    var wipeToConfirm by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(deletion) {
        deletion.completed.collect { outcome -> viewModel.onDeleted(outcome.removed.mapNotNull { it.mediaId }) }
    }

    val requestDelete: () -> Unit = {
        val wiped = viewModel.wipedGroupCount()
        if (wiped > 0) {
            wipeToConfirm = wiped
        } else {
            deletion.request(viewModel.selectedTargets(), DELETE_SOURCE)
        }
    }

    DetailScaffold(
        title = stringResource(R.string.clean_dup_title),
        subtitle = stringResource(R.string.clean_dup_subtitle),
        onBack = onBack,
        actions = {
            if (!content?.groups.isNullOrEmpty()) {
                CleoraIconButton(R.drawable.ic_select_all, stringResource(R.string.clean_dup_select_all), viewModel::selectAllDuplicates)
                if (selection.count > 0) {
                    CleoraIconButton(R.drawable.ic_deselect, stringResource(R.string.clean_dup_clear), viewModel::clear)
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            val current = content
            when {
                current == null -> LoadingState(stringResource(R.string.clean_dup_loading), Modifier.padding(top = Spacing.xxxl))
                current.groups.isEmpty() -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.screen, vertical = Spacing.md),
                ) {
                    MediaAccessBanner(access, permission::request)
                    EmptyState(
                        icon = R.drawable.ic_content_copy,
                        title = stringResource(R.string.clean_dup_empty_title),
                        message = stringResource(R.string.clean_dup_empty_body),
                        modifier = Modifier.padding(top = Spacing.xxl),
                    )
                }
                else -> DuplicateList(
                    content = current,
                    sort = sort,
                    selected = selected,
                    access = access,
                    onRequestAccess = permission::request,
                    bottomPadding = padding.calculateBottomPadding() +
                        listBottomPadding(selection.count > 0, extra = if (selection.wipedGroups > 0) 104.dp else 0.dp),
                    onSort = viewModel::setSort,
                    onToggle = viewModel::toggle,
                    onOpen = onOpenMedia,
                    onKeepOne = viewModel::keepOne,
                )
            }

            Column(Modifier.align(Alignment.BottomCenter)) {
                AnimatedVisibility(
                    visible = selection.wipedGroups > 0 && selection.count > 0,
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(150)),
                ) {
                    InfoBanner(
                        title = stringResource(R.string.clean_dup_warning_title),
                        text = selection.wipedGroups.coerceAtLeast(1).let { pluralStringResource(R.plurals.clean_dup_warning, it, formatCount(it)) },
                        icon = R.drawable.ic_warning,
                        tone = BannerTone.DANGER,
                        actionLabel = stringResource(R.string.clean_dup_warning_fix),
                        onAction = viewModel::keepOneOfEachWiped,
                        modifier = Modifier.padding(horizontal = Spacing.lg),
                    )
                }
                AnimatedVisibility(
                    visible = selection.count > 0,
                    enter = slideInVertically(tween(220)) { it } + fadeIn(tween(220)),
                    exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(180)),
                ) {
                    SelectionBar(
                        count = selection.count,
                        bytes = selection.bytes,
                        onDelete = requestDelete,
                        onClear = viewModel::clear,
                    )
                }
            }
        }
    }

    if (wipeToConfirm > 0) {
        WipeConfirmDialog(
            groups = wipeToConfirm,
            onKeepOne = {
                wipeToConfirm = 0
                viewModel.keepOneOfEachWiped()
            },
            onDeleteAnyway = {
                wipeToConfirm = 0
                deletion.request(viewModel.selectedTargets(), DELETE_SOURCE)
            },
            onDismiss = { wipeToConfirm = 0 },
        )
    }
    DeletionHost(deletion)
}

@Composable
private fun DuplicateList(
    content: DuplicatesContent,
    sort: DuplicateSort,
    selected: Set<Long>,
    access: AccessState,
    onRequestAccess: () -> Unit,
    bottomPadding: Dp,
    onSort: (DuplicateSort) -> Unit,
    onToggle: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    onKeepOne: (DuplicateGroup) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Screen padding and the card's inner padding on both sides.
        val columns = gridColumns(maxWidth - (Spacing.screen + Spacing.lg) * 2, minCellWidth = 92.dp, maxColumns = 5)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = Spacing.sm, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            if (!access.hasAnyVisualMedia || access.visualPartial) {
                item(key = "access", contentType = "banner") {
                    MediaAccessBanner(access, onRequestAccess, Modifier.padding(horizontal = Spacing.screen))
                }
            }
            item(key = "summary", contentType = "summary") {
                SavingsHeader(
                    bytes = content.reclaimableBytes,
                    caption = stringResource(R.string.clean_dup_savings_caption),
                    stats = listOf(
                        formatCount(content.groups.size) to stringResource(R.string.clean_dup_stat_groups),
                        formatCount(content.duplicateCopies) to stringResource(R.string.clean_dup_stat_copies),
                    ),
                    modifier = Modifier.padding(horizontal = Spacing.screen),
                )
            }
            item(key = "sort", contentType = "chips") {
                ChoiceChips(
                    options = DuplicateSort.entries,
                    selected = sort,
                    label = { it.label() },
                    onSelect = { option ->
                        if (option != sort) {
                            onSort(option)
                            scope.launch { listState.scrollToItem(0) }
                        }
                    },
                )
            }
            items(content.groups, key = { it.hash }, contentType = { "group" }) { group ->
                DuplicateGroupCard(
                    group = group,
                    columns = columns,
                    selected = selected,
                    onToggle = onToggle,
                    onOpen = onOpen,
                    onKeepOne = { onKeepOne(group) },
                    modifier = Modifier
                        .padding(horizontal = Spacing.screen)
                        .animateItem(),
                )
            }
        }
    }
}

@Composable
private fun DuplicateSort.label(): String = stringResource(
    when (this) {
        DuplicateSort.MOST_SPACE -> R.string.clean_dup_sort_space
        DuplicateSort.MOST_COPIES -> R.string.clean_dup_sort_copies
        DuplicateSort.NEWEST -> R.string.clean_dup_sort_newest
    },
)

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    columns: Int,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    onKeepOne: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CleoraThemeColors.current
    CleoraCard(modifier.fillMaxWidth(), padding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg, bottom = Spacing.xs)) {
        Text(
            pluralStringResource(R.plurals.clean_dup_group_title, group.copyCount, formatCount(group.copyCount), formatBytes(group.sizePerCopy)),
            style = MaterialTheme.typography.titleSmall.tabular(),
        )
        Text(
            stringResource(R.string.clean_dup_group_reclaim, formatBytes(group.reclaimableBytes)),
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = colors.success,
        )
        Spacer(Modifier.height(Spacing.md))
        GroupGrid(group.items, columns = columns) { item ->
            DuplicateTile(
                item = item,
                isKeeper = item.id == group.keeperId,
                selected = item.id in selected,
                onToggle = { onToggle(item.id) },
                onOpen = { onOpen(item.id) },
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onKeepOne) {
                Icon(painterResource(R.drawable.ic_done_all), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.clean_dup_keep_one), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun DuplicateTile(item: MediaItem, isKeeper: Boolean, selected: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    MediaTile(
        item = item,
        selected = selected,
        onToggle = onToggle,
        onOpen = onOpen,
        label = null,
        badge = if (isKeeper) stringResource(R.string.clean_dup_keep_badge) else null,
        badgeColor = CleoraThemeColors.current.keep,
    )
    Spacer(Modifier.height(Spacing.xs))
    Text(
        item.displayName,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis,
    )
    Text(
        listOf(formatBytes(item.sizeBytes), item.folder.ifEmpty { "/" }).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun WipeConfirmDialog(groups: Int, onKeepOne: () -> Unit, onDeleteAnyway: () -> Unit, onDismiss: () -> Unit) {
    val colors = CleoraThemeColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconBadge(R.drawable.ic_warning, colors.danger, size = 52.dp, iconSize = 26.dp) },
        title = { Text(stringResource(R.string.clean_dup_confirm_title)) },
        text = {
            Text(
                pluralStringResource(R.plurals.clean_dup_confirm_body, groups, formatCount(groups)),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            DangerButton(text = stringResource(R.string.clean_dup_confirm_anyway), onClick = onDeleteAnyway, icon = null)
        },
        dismissButton = {
            TextButton(onClick = onKeepOne) { Text(stringResource(R.string.clean_dup_confirm_keep)) }
        },
    )
}
