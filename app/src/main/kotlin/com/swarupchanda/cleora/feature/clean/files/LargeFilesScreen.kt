package com.swarupchanda.cleora.feature.clean.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.repository.FolderGrant
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.feature.clean.media.CleanSummaryCard
import com.swarupchanda.cleora.feature.clean.media.FloatingSelectionBar
import com.swarupchanda.cleora.feature.clean.media.SelectionBarSpace
import com.swarupchanda.cleora.feature.clean.media.SelectionControls
import com.swarupchanda.cleora.feature.clean.media.SortMenu
import com.swarupchanda.cleora.feature.clean.media.bleedHorizontally
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.ChoiceChips
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.FileRow
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.PrimaryButton
import com.swarupchanda.cleora.ui.components.SurfaceDivider
import com.swarupchanda.cleora.ui.components.TonalButton
import com.swarupchanda.cleora.ui.components.cardColor
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDate
import com.swarupchanda.cleora.ui.components.label
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * Every large file CLEORA knows about: media from MediaStore plus other files from the all-files walk or from
 * folders the user granted. Explains what Android hides without broader access and offers both ways to get it.
 */
@Composable
fun LargeFilesScreen(
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: LargeFilesViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::refreshAccess)
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.onFolderPicked(uri)
    }
    val allFilesIntent = remember(context) { AccessRepository.allFilesAccessIntent(context) }

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshAccess()
        onPauseOrDispose { }
    }
    LaunchedEffect(deletion) { deletion.completed.collect { viewModel.onDeleted(it) } }

    val actions = LargeFilesActions(
        onOpen = { item -> context.openFileItem(item, onOpenMedia) },
        onToggle = viewModel::toggle,
        onFilter = { filter ->
            viewModel.setFilter(filter)
            scope.launch { listState.scrollToItem(0) }
        },
        onThreshold = { bytes ->
            viewModel.setThreshold(bytes)
            scope.launch { listState.scrollToItem(0) }
        },
        onSort = { sort ->
            viewModel.setSort(sort)
            scope.launch { listState.scrollToItem(0) }
        },
        onSelectAll = viewModel::selectAll,
        onClear = viewModel::clearSelection,
        onGrantMedia = permission::request,
        onEnableFullAccess = if (allFilesIntent == null) {
            null
        } else {
            {
                if (!context.tryStart(allFilesIntent) && !context.tryStart(genericAllFilesIntent())) {
                    viewModel.showNotice(FolderNotice.SETTINGS_UNAVAILABLE)
                }
            }
        },
        onAddFolder = {
            try {
                folderPicker.launch(null)
            } catch (_: ActivityNotFoundException) {
                viewModel.showNotice(FolderNotice.PICKER_UNAVAILABLE)
            }
        },
        onRemoveGrant = viewModel::removeGrant,
        onDismissNotice = viewModel::dismissNotice,
        onScan = viewModel::scan,
    )

    DetailScaffold(
        title = stringResource(R.string.clean_files_title),
        onBack = onBack,
        actions = {
            CleoraIconButton(
                icon = R.drawable.ic_refresh,
                contentDescription = stringResource(R.string.clean_files_rescan),
                onClick = viewModel::scan,
                enabled = !state.scanning,
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            val list = state.list
            if (list == null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(bottom = padding.calculateBottomPadding()),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingState(stringResource(R.string.clean_files_loading))
                }
            } else {
                LargeFilesContent(
                    state = state,
                    list = list,
                    listState = listState,
                    bottomPadding = padding.calculateBottomPadding() + if (state.selected.isEmpty()) Spacing.xxl else SelectionBarSpace,
                    actions = actions,
                )
            }
            FloatingSelectionBar(
                count = state.selected.size,
                bytes = state.selectedBytes,
                onDelete = { deletion.request(viewModel.deletionTargets(), "large_files") },
                onClear = viewModel::clearSelection,
            )
        }
    }
    DeletionHost(deletion)
}

private class LargeFilesActions(
    val onOpen: (FileItem) -> Unit,
    val onToggle: (String) -> Unit,
    val onFilter: (FileTypeFilter) -> Unit,
    val onThreshold: (Long) -> Unit,
    val onSort: (FileSort) -> Unit,
    val onSelectAll: () -> Unit,
    val onClear: () -> Unit,
    val onGrantMedia: () -> Unit,
    /** Null where "All files access" doesn't exist (Android 10 uses legacy storage instead). */
    val onEnableFullAccess: (() -> Unit)?,
    val onAddFolder: () -> Unit,
    val onRemoveGrant: (FolderGrant) -> Unit,
    val onDismissNotice: () -> Unit,
    val onScan: () -> Unit,
)

private fun Context.tryStart(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

/** Fallback for devices without the per-app "All files access" page. */
private fun genericAllFilesIntent(): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
    } else {
        Intent(Settings.ACTION_SETTINGS)
    }

@Composable
private fun LargeFilesContent(
    state: LargeFilesUiState,
    list: LargeFilesList,
    listState: LazyListState,
    bottomPadding: Dp,
    actions: LargeFilesActions,
) {
    val access = state.access
    val headerGap = Modifier.padding(bottom = Spacing.md)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.sm, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "summary", contentType = "summary") {
            CleanSummaryCard(
                bytes = list.totalBytes,
                caption = pluralStringResource(
                    R.plurals.clean_files_summary,
                    list.items.size,
                    formatCount(list.items.size),
                    formatBytes(state.threshold),
                ),
                updating = state.scanning,
                modifier = headerGap,
            )
        }
        val notice = state.notice
        if (notice != null) {
            item(key = "notice", contentType = "notice") { FolderNoticeBanner(notice, actions.onDismissNotice, headerGap) }
        }
        if (state.noMediaAccess) {
            item(key = "media", contentType = "banner") {
                InfoBanner(
                    title = stringResource(R.string.clean_files_media_access_title),
                    text = stringResource(R.string.clean_files_media_access_body),
                    icon = R.drawable.ic_lock,
                    actionLabel = stringResource(R.string.action_allow),
                    onAction = actions.onGrantMedia,
                    modifier = headerGap,
                )
            }
        } else if (access.visualPartial) {
            item(key = "partial", contentType = "banner") {
                InfoBanner(
                    title = stringResource(R.string.clean_media_partial_title),
                    text = stringResource(R.string.clean_media_partial_body),
                    icon = R.drawable.ic_lock,
                    actionLabel = stringResource(R.string.clean_media_partial_action),
                    onAction = actions.onGrantMedia,
                    modifier = headerGap,
                )
            }
        }
        if (!access.allFiles) {
            item(key = "access", contentType = "access") {
                FullAccessCard(
                    grants = state.grants,
                    onEnableFullAccess = actions.onEnableFullAccess,
                    onAddFolder = actions.onAddFolder,
                    onRemoveGrant = actions.onRemoveGrant,
                    modifier = headerGap,
                )
            }
        }
        item(key = "types", contentType = "chips") {
            val counts = list.counts
            val filters = FileTypeFilter.entries.filter { it == FileTypeFilter.ALL || it == state.filter || (counts[it] ?: 0) > 0 }
            ChoiceChips(
                options = filters,
                selected = state.filter,
                label = { stringResource(R.string.clean_files_filter_count, filterLabel(it), formatCount(counts[it] ?: 0)) },
                onSelect = actions.onFilter,
                modifier = Modifier
                    .bleedHorizontally(Spacing.screen)
                    .padding(bottom = Spacing.sm),
            )
        }
        item(key = "sizes", contentType = "chips") {
            ChoiceChips(
                options = state.thresholds,
                selected = state.threshold,
                label = { stringResource(R.string.clean_media_above, formatBytes(it)) },
                onSelect = actions.onThreshold,
                modifier = Modifier.bleedHorizontally(Spacing.screen),
            )
        }
        item(key = "controls", contentType = "controls") {
            SelectionControls(
                selected = state.selected.size,
                total = list.items.size,
                onSelectAll = actions.onSelectAll,
                onClear = actions.onClear,
                modifier = Modifier.padding(vertical = Spacing.xs),
            ) {
                SortMenu(
                    options = FileSort.entries,
                    selected = state.sort,
                    label = { sortLabel(it) },
                    onSelect = actions.onSort,
                )
            }
        }
        if (list.items.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                when {
                    state.scanning -> LoadingState(stringResource(R.string.clean_files_loading))
                    !state.scannedOnce -> EmptyState(
                        icon = R.drawable.ic_radar,
                        title = stringResource(R.string.clean_media_not_indexed_title),
                        message = stringResource(R.string.clean_files_not_indexed_body),
                        actionLabel = stringResource(R.string.action_scan),
                        onAction = actions.onScan,
                    )
                    else -> EmptyState(
                        icon = R.drawable.ic_folder_open,
                        title = stringResource(R.string.clean_files_empty_title, formatBytes(state.threshold)),
                        message = stringResource(
                            if (!access.canReadFiles) R.string.clean_files_empty_limited_body else R.string.clean_files_empty_body,
                        ),
                    )
                }
            }
        } else {
            val count = list.items.size
            itemsIndexed(list.items, key = { _, item -> item.key }, contentType = { _, _ -> "file" }) { index, item ->
                FileListRow(
                    item = item,
                    shape = segmentShape(index, count),
                    selected = item.key in state.selected,
                    onToggle = { actions.onToggle(item.key) },
                    onOpen = { actions.onOpen(item) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun filterLabel(filter: FileTypeFilter): String = stringResource(
    when (filter) {
        FileTypeFilter.ALL -> R.string.clean_files_filter_all
        FileTypeFilter.VIDEOS -> R.string.clean_files_filter_videos
        FileTypeFilter.IMAGES -> R.string.clean_files_filter_images
        FileTypeFilter.AUDIO -> R.string.clean_files_filter_audio
        FileTypeFilter.DOCUMENTS -> R.string.clean_files_filter_documents
        FileTypeFilter.PDFS -> R.string.clean_files_filter_pdfs
        FileTypeFilter.ARCHIVES -> R.string.clean_files_filter_archives
        FileTypeFilter.APKS -> R.string.clean_files_filter_apks
        FileTypeFilter.OTHER -> R.string.clean_files_filter_other
    },
)

@Composable
private fun sortLabel(sort: FileSort): String = stringResource(
    when (sort) {
        FileSort.SIZE -> R.string.clean_files_sort_size
        FileSort.NAME -> R.string.clean_files_sort_name
        FileSort.DATE -> R.string.clean_files_sort_date
    },
)

/** Rows share one card: large outer corners, small inner corners and a hairline gap between rows. */
internal fun segmentShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) 24.dp else 6.dp
    val bottom = if (index == count - 1) 24.dp else 6.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
private fun FileListRow(
    item: FileItem,
    shape: RoundedCornerShape,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = item.extension.takeIf { it.isNotBlank() }?.uppercase() ?: item.type.label()
    val subtitle = listOf(type, formatDate(item.modifiedMillis), item.location.ifEmpty { stringResource(R.string.clean_files_root) })
        .filter { it.isNotEmpty() }
        .joinToString(" · ")
    FileRow(
        item = item,
        selected = selected,
        onToggle = onToggle,
        onOpen = onOpen,
        subtitle = subtitle,
        modifier = modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else cardColor())
            .semantics { this.selected = selected }
            .padding(vertical = Spacing.xs),
    )
}

@Composable
private fun FolderNoticeBanner(notice: FolderNotice, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val (text, tone) = when (notice) {
        FolderNotice.ADDED -> stringResource(R.string.clean_files_notice_added) to BannerTone.SUCCESS
        FolderNotice.FAILED -> stringResource(R.string.clean_files_notice_failed) to BannerTone.DANGER
        FolderNotice.REMOVE_FAILED -> stringResource(R.string.clean_files_notice_remove_failed) to BannerTone.DANGER
        FolderNotice.PICKER_UNAVAILABLE -> stringResource(R.string.clean_files_notice_no_picker) to BannerTone.WARNING
        FolderNotice.SETTINGS_UNAVAILABLE -> stringResource(R.string.clean_files_notice_no_settings) to BannerTone.WARNING
    }
    InfoBanner(
        text = text,
        tone = tone,
        icon = if (tone == BannerTone.SUCCESS) R.drawable.ic_task_alt else R.drawable.ic_info,
        actionLabel = stringResource(R.string.clean_files_dismiss),
        onAction = onDismiss,
        modifier = modifier,
    )
}

@Composable
private fun FullAccessCard(
    grants: List<FolderGrant>,
    onEnableFullAccess: (() -> Unit)?,
    onAddFolder: () -> Unit,
    onRemoveGrant: (FolderGrant) -> Unit,
    modifier: Modifier = Modifier,
) {
    CleoraCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_folder_special, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(Spacing.md))
            Text(
                stringResource(R.string.clean_files_access_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(Spacing.md))
        Text(
            stringResource(R.string.clean_files_access_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onEnableFullAccess != null) {
            Spacer(Modifier.height(Spacing.lg))
            PrimaryButton(
                text = stringResource(R.string.clean_files_full_access_action),
                onClick = onEnableFullAccess,
                icon = R.drawable.ic_verified_user,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.clean_files_full_access_why),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        TonalButton(
            text = stringResource(R.string.clean_files_add_folder_action),
            onClick = onAddFolder,
            icon = R.drawable.ic_add,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) R.string.clean_files_add_folder_hint_download else R.string.clean_files_add_folder_hint,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (grants.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.lg))
            SurfaceDivider()
            Spacer(Modifier.height(Spacing.md))
            Text(stringResource(R.string.clean_files_folders_title), style = MaterialTheme.typography.titleSmall)
            Column {
                grants.forEach { grant ->
                    GrantedFolderRow(label = grant.label, onRemove = { onRemoveGrant(grant) })
                }
            }
        }
    }
}
