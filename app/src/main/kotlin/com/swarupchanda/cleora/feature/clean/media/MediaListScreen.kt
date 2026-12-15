package com.swarupchanda.cleora.feature.clean.media

import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.permission.MediaAccess
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.ui.components.ChoiceChips
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.MediaThumbnail
import com.swarupchanda.cleora.ui.components.Pill
import com.swarupchanda.cleora.ui.components.TonalButton
import com.swarupchanda.cleora.ui.components.cardColor
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDate
import com.swarupchanda.cleora.ui.components.formatDuration
import com.swarupchanda.cleora.ui.components.formatResolution
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Date
import android.icu.text.DateFormat as IcuDateFormat

enum class MediaListType { LARGE_VIDEOS, SCREENSHOTS, LARGE_IMAGES }

@get:StringRes
private val MediaListType.titleRes: Int
    get() = when (this) {
        MediaListType.LARGE_VIDEOS -> R.string.clean_media_title_large_videos
        MediaListType.SCREENSHOTS -> R.string.clean_media_title_screenshots
        MediaListType.LARGE_IMAGES -> R.string.clean_media_title_large_images
    }

@get:StringRes
private val MediaListType.loadingRes: Int
    get() = when (this) {
        MediaListType.LARGE_VIDEOS -> R.string.clean_media_loading_videos
        MediaListType.SCREENSHOTS -> R.string.clean_media_loading_screenshots
        MediaListType.LARGE_IMAGES -> R.string.clean_media_loading_images
    }

/** Labels the cleanup in history. */
private val MediaListType.deletionSource: String
    get() = when (this) {
        MediaListType.LARGE_VIDEOS -> "large_videos"
        MediaListType.SCREENSHOTS -> "screenshots"
        MediaListType.LARGE_IMAGES -> "large_images"
    }

/**
 * Large videos (list), screenshots (grid grouped by month) and large images (grid). Tapping an item opens the
 * preview; the circle or a long press selects it. Deleting always goes through [DeletionHost].
 */
@Composable
fun MediaListScreen(
    type: MediaListType,
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: MediaListViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::refreshAccess)
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshAccess()
        onPauseOrDispose { }
    }
    LaunchedEffect(deletion) { deletion.completed.collect { viewModel.onDeleted(it) } }

    DetailScaffold(
        title = stringResource(type.titleRes),
        onBack = onBack,
        actions = {
            if (state.access != MediaAccess.NONE) {
                CleoraIconButton(
                    icon = R.drawable.ic_refresh,
                    contentDescription = stringResource(R.string.clean_media_rescan),
                    onClick = viewModel::scan,
                    enabled = !state.scanning,
                )
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            val content = state.content
            val centered = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
            when {
                state.access == MediaAccess.NONE -> Box(centered, contentAlignment = Alignment.Center) {
                    NoAccess(type, onGrant = permission::request)
                }
                content == null || (state.indexedCount == 0 && state.scanning) -> Box(centered, contentAlignment = Alignment.Center) {
                    LoadingState(stringResource(if (state.indexedCount == 0) R.string.clean_media_indexing else type.loadingRes))
                }
                state.indexedCount == 0 && !state.scannedOnce -> Box(centered, contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = R.drawable.ic_radar,
                        title = stringResource(R.string.clean_media_not_indexed_title),
                        message = stringResource(R.string.clean_media_not_indexed_body),
                        actionLabel = stringResource(R.string.action_scan),
                        onAction = viewModel::scan,
                    )
                }
                else -> MediaGrid(
                    state = state,
                    content = content,
                    gridState = gridState,
                    bottomPadding = padding.calculateBottomPadding() + if (state.selected.isEmpty()) Spacing.xxl else SelectionBarSpace,
                    onOpen = onOpenMedia,
                    onToggle = viewModel::toggle,
                    onThreshold = { bytes ->
                        viewModel.setThreshold(bytes)
                        scope.launch { gridState.scrollToItem(0) }
                    },
                    onSort = { sort ->
                        viewModel.setSort(sort)
                        scope.launch { gridState.scrollToItem(0) }
                    },
                    onSelectAll = viewModel::selectAll,
                    onClear = viewModel::clearSelection,
                    onToggleSection = viewModel::toggleSection,
                    onSelectOld = viewModel::selectOldScreenshots,
                    onAllowAll = permission::request,
                )
            }
            FloatingSelectionBar(
                count = state.selected.size,
                bytes = state.selectedBytes,
                onDelete = { deletion.request(viewModel.deletionTargets(), type.deletionSource) },
                onClear = viewModel::clearSelection,
            )
        }
    }
    DeletionHost(deletion)
}

@Composable
private fun NoAccess(type: MediaListType, onGrant: () -> Unit) {
    EmptyState(
        icon = R.drawable.ic_lock,
        title = stringResource(
            if (type == MediaListType.LARGE_VIDEOS) R.string.clean_media_no_access_videos_title else R.string.clean_media_no_access_photos_title,
        ),
        message = stringResource(
            when (type) {
                MediaListType.LARGE_VIDEOS -> R.string.clean_media_no_access_videos_body
                MediaListType.SCREENSHOTS -> R.string.clean_media_no_access_screenshots_body
                MediaListType.LARGE_IMAGES -> R.string.clean_media_no_access_images_body
            },
        ),
        actionLabel = stringResource(R.string.action_grant_access),
        onAction = onGrant,
    )
}

private fun LazyGridScope.fullWidth(key: String, content: @Composable LazyGridItemScope.() -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key, content = content)

@Composable
private fun MediaGrid(
    state: MediaListUiState,
    content: MediaListContent,
    gridState: LazyGridState,
    bottomPadding: Dp,
    onOpen: (Long) -> Unit,
    onToggle: (Long) -> Unit,
    onThreshold: (Long) -> Unit,
    onSort: (MediaSort) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onToggleSection: (MediaSection) -> Unit,
    onSelectOld: () -> Unit,
    onAllowAll: () -> Unit,
) {
    val type = state.type
    val isList = type == MediaListType.LARGE_VIDEOS
    val gap = if (isList) Spacing.sm else 6.dp
    val shortDate = rememberShortDateFormatter()
    val monthLabel = rememberMonthFormatter()
    LazyVerticalGrid(
        columns = if (isList) GridCells.Adaptive(340.dp) else GridCells.Adaptive(108.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.sm, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(gap),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        fullWidth("summary") {
            CleanSummaryCard(
                bytes = content.totalBytes,
                caption = summaryCaption(type, content.items.size, state.threshold),
                updating = state.scanning,
            )
        }
        if (state.access == MediaAccess.PARTIAL) {
            fullWidth("partial") {
                InfoBanner(
                    title = stringResource(R.string.clean_media_partial_title),
                    text = stringResource(R.string.clean_media_partial_body),
                    icon = R.drawable.ic_lock,
                    actionLabel = stringResource(R.string.clean_media_partial_action),
                    onAction = onAllowAll,
                )
            }
        }
        val old = state.oldScreenshots
        if (old != null && content.items.isNotEmpty()) {
            fullWidth("old") { OldScreenshotsCard(old, state.selected, onSelectOld) }
        }
        if (state.thresholds.isNotEmpty()) {
            fullWidth("thresholds") {
                ChoiceChips(
                    options = state.thresholds,
                    selected = state.threshold,
                    label = { stringResource(R.string.clean_media_above, formatBytes(it)) },
                    onSelect = onThreshold,
                    modifier = Modifier
                        .bleedHorizontally(Spacing.screen)
                        .padding(top = Spacing.xs),
                )
            }
        }
        fullWidth("controls") {
            SelectionControls(
                selected = state.selected.size,
                total = content.items.size,
                onSelectAll = onSelectAll,
                onClear = onClear,
            ) {
                SortMenu(
                    options = type.sortOptions,
                    selected = state.sort,
                    label = { sortLabel(it) },
                    onSelect = onSort,
                )
            }
        }
        if (content.items.isEmpty()) {
            fullWidth("empty") {
                if (state.scanning) {
                    LoadingState(stringResource(type.loadingRes))
                } else {
                    EmptyList(type, state.threshold, smallestThreshold = state.thresholds.firstOrNull() ?: 0L)
                }
            }
        } else {
            content.sections.forEach { section ->
                val month = section.month
                if (month != null) {
                    stickyHeader(key = section.key, contentType = "month") {
                        MonthHeader(
                            label = monthLabel(month),
                            section = section,
                            selected = state.selected,
                            onToggle = { onToggleSection(section) },
                        )
                    }
                }
                if (isList) {
                    items(section.items, key = { it.id }, contentType = { "video" }) { item ->
                        VideoRow(
                            item = item,
                            selected = item.id in state.selected,
                            onOpen = { onOpen(item.id) },
                            onToggle = { onToggle(item.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                } else {
                    items(section.items, key = { it.id }, contentType = { "tile" }) { item ->
                        val labels = if (type == MediaListType.SCREENSHOTS) {
                            listOf(shortDate(item.captureTimeMillis), formatBytes(item.sizeBytes)).filter { it.isNotEmpty() }
                        } else {
                            listOf(formatResolution(item.width, item.height), formatBytes(item.sizeBytes)).filter { it.isNotEmpty() }
                        }
                        SelectableTile(
                            name = item.displayName,
                            selected = item.id in state.selected,
                            onToggle = { onToggle(item.id) },
                            onOpen = { onOpen(item.id) },
                            bottomLabels = labels,
                            modifier = Modifier.animateItem(),
                        ) {
                            MediaThumbnail(item, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun summaryCaption(type: MediaListType, count: Int, threshold: Long): String = when (type) {
    MediaListType.LARGE_VIDEOS -> pluralStringResource(R.plurals.clean_media_summary_videos, count, formatCount(count), formatBytes(threshold))
    MediaListType.SCREENSHOTS -> pluralStringResource(R.plurals.clean_media_summary_screenshots, count, formatCount(count))
    MediaListType.LARGE_IMAGES -> pluralStringResource(R.plurals.clean_media_summary_images, count, formatCount(count), formatBytes(threshold))
}

@Composable
private fun sortLabel(sort: MediaSort): String = stringResource(
    when (sort) {
        MediaSort.LARGEST -> R.string.clean_media_sort_largest
        MediaSort.NEWEST -> R.string.clean_media_sort_newest
        MediaSort.OLDEST -> R.string.clean_media_sort_oldest
        MediaSort.LONGEST -> R.string.clean_media_sort_longest
        MediaSort.RESOLUTION -> R.string.clean_media_sort_resolution
    },
)

@Composable
private fun EmptyList(type: MediaListType, threshold: Long, smallestThreshold: Long) {
    val canLower = threshold > smallestThreshold
    when (type) {
        MediaListType.SCREENSHOTS -> EmptyState(
            icon = R.drawable.ic_screenshot_monitor,
            title = stringResource(R.string.clean_media_empty_screenshots_title),
            message = stringResource(R.string.clean_media_empty_screenshots_body),
        )
        MediaListType.LARGE_VIDEOS -> EmptyState(
            icon = R.drawable.ic_movie,
            title = stringResource(R.string.clean_media_empty_videos_title, formatBytes(threshold)),
            message = stringResource(if (canLower) R.string.clean_media_empty_try_smaller else R.string.clean_media_empty_videos_body),
        )
        MediaListType.LARGE_IMAGES -> EmptyState(
            icon = R.drawable.ic_image,
            title = stringResource(R.string.clean_media_empty_images_title, formatBytes(threshold)),
            message = stringResource(if (canLower) R.string.clean_media_empty_try_smaller else R.string.clean_media_empty_images_body),
        )
    }
}

@Composable
private fun OldScreenshotsCard(old: OldScreenshots, selected: Set<Long>, onSelect: () -> Unit) {
    val count = old.ids.size
    val allSelected = remember(old, selected) { count > 0 && old.ids.all { it in selected } }
    CleoraCard(Modifier.fillMaxWidth(), padding = PaddingValues(Spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_auto_delete, CleoraThemeColors.current.downloads, size = 40.dp, iconSize = 20.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    pluralStringResource(R.plurals.clean_media_old_title, old.days, formatCount(old.days)),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    if (count > 0) {
                        pluralStringResource(R.plurals.clean_media_old_body, count, formatCount(count), formatBytes(old.bytes))
                    } else {
                        stringResource(R.string.clean_media_old_none)
                    },
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (count > 0) {
            Spacer(Modifier.height(Spacing.md))
            TonalButton(
                text = if (allSelected) {
                    stringResource(R.string.clean_media_old_selected)
                } else {
                    pluralStringResource(R.plurals.clean_media_old_action, old.days, formatCount(old.days))
                },
                onClick = onSelect,
                enabled = !allSelected,
                icon = if (allSelected) R.drawable.ic_check else R.drawable.ic_select_all,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.clean_media_old_favorites_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MonthHeader(label: String, section: MediaSection, selected: Set<Long>, onToggle: () -> Unit) {
    val count = section.items.size
    val selectedInSection = remember(section, selected) { section.items.count { it.id in selected } }
    val all = selectedInSection == count
    val actionDescription = stringResource(
        if (all) R.string.clean_media_section_deselect_a11y else R.string.clean_media_section_select_a11y,
        label,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = Spacing.md, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                pluralStringResource(R.plurals.clean_media_section_summary, count, formatCount(count), formatBytes(section.bytes)),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onToggle, modifier = Modifier.semantics { contentDescription = actionDescription }) {
            Text(stringResource(if (all) R.string.clean_media_deselect else R.string.clean_media_select))
        }
    }
}

@Composable
private fun VideoRow(
    item: MediaItem,
    selected: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val stateText = stringResource(if (selected) R.string.a11y_selected else R.string.a11y_not_selected)
    val openLabel = stringResource(R.string.clean_media_preview)
    val toggleLabel = stringResource(if (selected) R.string.clean_media_deselect else R.string.clean_media_select)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) scheme.primaryContainer else cardColor())
            .then(if (selected) Modifier.border(2.dp, scheme.primary, shape) else Modifier)
            .combinedClickable(
                onClickLabel = openLabel,
                onLongClickLabel = toggleLabel,
                onLongClick = onToggle,
                onClick = onOpen,
            )
            .semantics {
                this.selected = selected
                stateDescription = stateText
            }
            .padding(start = Spacing.sm, top = Spacing.sm, bottom = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(128.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp)),
        ) {
            MediaThumbnail(item, Modifier.fillMaxSize())
            if (item.durationMillis > 0) {
                Pill(
                    text = formatDuration(item.durationMillis),
                    icon = R.drawable.ic_play_arrow,
                    container = ImageScrim,
                    content = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp),
                )
            }
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(formatBytes(item.sizeBytes), style = MaterialTheme.typography.titleMedium.tabular(), color = scheme.primary)
            val details = listOf(formatResolution(item.width, item.height), formatDate(item.captureTimeMillis))
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                item.folder.ifEmpty { stringResource(R.string.clean_media_storage_root) },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SelectCheckButton(
            selected = selected,
            onToggle = onToggle,
            contentDescription = stringResource(R.string.clean_media_select_item, item.displayName),
        )
    }
}

/** "December" for this year, "December 2025" otherwise. */
@Composable
private fun rememberMonthFormatter(): (YearMonth) -> String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) {
        val monthOnly = IcuDateFormat.getInstanceForSkeleton("MMMM", locale)
        val withYear = IcuDateFormat.getInstanceForSkeleton("yMMMM", locale)
        val thisYear = YearMonth.now().year
        val zone = ZoneId.systemDefault()
        val format: (YearMonth) -> String = { month ->
            val date = Date.from(month.atDay(1).atStartOfDay(zone).toInstant())
            (if (month.year == thisYear) monthOnly else withYear).format(date)
        }
        format
    }
}

/** "Dec 3" for this year, "Dec 3, 2025" otherwise; empty for unknown dates. */
@Composable
internal fun rememberShortDateFormatter(): (Long) -> String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) {
        val sameYear = IcuDateFormat.getInstanceForSkeleton("MMMd", locale)
        val otherYear = IcuDateFormat.getInstanceForSkeleton("yMMMd", locale)
        val thisYear = YearMonth.now().year
        val zone = ZoneId.systemDefault()
        val format: (Long) -> String = { millis ->
            if (millis <= 0) {
                ""
            } else {
                val year = Instant.ofEpochMilli(millis).atZone(zone).year
                (if (year == thisYear) sameYear else otherYear).format(Date(millis))
            }
        }
        format
    }
}
