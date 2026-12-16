package com.swarupchanda.cleora.feature.files

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.delete.DeleteTarget
import com.swarupchanda.cleora.data.delete.TargetKind
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.repository.DirectoryEntry
import com.swarupchanda.cleora.data.repository.FolderGrant
import com.swarupchanda.cleora.data.repository.StorageOverview
import com.swarupchanda.cleora.domain.model.Availability
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.StorageCategory
import com.swarupchanda.cleora.feature.clean.CleanDestination
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.FileRow
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.LocalTabBarInset
import com.swarupchanda.cleora.ui.components.PrimaryButton
import com.swarupchanda.cleora.ui.components.SectionHeader
import com.swarupchanda.cleora.ui.components.SelectionBar
import com.swarupchanda.cleora.ui.components.SelectionCheck
import com.swarupchanda.cleora.ui.components.Thumbnail
import com.swarupchanda.cleora.ui.components.TonalButton
import com.swarupchanda.cleora.ui.components.color
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDate
import com.swarupchanda.cleora.ui.components.icon
import com.swarupchanda.cleora.ui.components.label
import com.swarupchanda.cleora.ui.components.openExternally
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import java.io.File

@Composable
fun FilesScreen(
    onOpenClean: (CleanDestination) -> Unit,
    onBrowse: (String?) -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: FilesViewModel = hiltViewModel(),
) {
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val access by viewModel.accessState.collectAsStateWithLifecycle()
    val grants by viewModel.grants.collectAsStateWithLifecycle()
    val largest by viewModel.largest.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addFolder(uri)
    }
    LifecycleResumeEffect(Unit) {
        viewModel.refreshAccess()
        onPauseOrDispose {}
    }
    val openFile: (FileItem) -> Unit = { item ->
        val mediaId = item.mediaId
        if (mediaId != null) onOpenMedia(mediaId) else context.openExternally(item.uri, item.mimeType)
    }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = topInset + Spacing.md, bottom = Spacing.xxl + LocalTabBarInset.current),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        item(key = "header") {
            Column {
                Text(stringResource(R.string.files_title), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                overview?.volume?.let { v ->
                    Text(
                        stringResource(R.string.files_subtitle, formatBytes(v.usedBytes), formatBytes(v.totalBytes)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "access") {
            AccessCard(
                access = access,
                onEnableAllFiles = { AccessRepository.allFilesAccessIntent(context)?.let(context::startActivity) },
                onAddFolder = { pickFolder.launch(null) },
                onBrowse = { onBrowse(null) },
            )
        }
        if (grants.isNotEmpty()) {
            item(key = "grants") { GrantsCard(grants, onRemove = viewModel::removeFolder, onAdd = { pickFolder.launch(null) }) }
        }
        overview?.let { o ->
            item(key = "types") { TypeGrid(o, onOpenClean = onOpenClean) }
        }
        item(key = "largest") {
            FileListCard(
                title = stringResource(R.string.files_largest),
                items = largest,
                emptyText = stringResource(R.string.files_largest_empty),
                actionLabel = stringResource(R.string.files_see_all),
                onAction = { onOpenClean(CleanDestination.LARGE_FILES) },
                onOpen = openFile,
            )
        }
        item(key = "recent") {
            FileListCard(
                title = stringResource(R.string.files_recent),
                items = recent,
                emptyText = stringResource(R.string.files_recent_empty),
                actionLabel = null,
                onAction = null,
                onOpen = openFile,
            )
        }
    }
}

@Composable
private fun AccessCard(access: AccessState, onEnableAllFiles: () -> Unit, onAddFolder: () -> Unit, onBrowse: () -> Unit) {
    val colors = CleoraThemeColors.current
    CleoraCard(Modifier.fillMaxWidth()) {
        if (access.allFiles) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(R.drawable.ic_verified_user, colors.success)
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.files_full_on_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.files_full_on_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            PrimaryButton(stringResource(R.string.files_browse), onBrowse, Modifier.fillMaxWidth(), icon = R.drawable.ic_folder_open)
        } else {
            IconBadge(R.drawable.ic_folder_special, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(Spacing.md))
            Text(stringResource(R.string.files_full_off_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(Spacing.xs))
            Text(stringResource(R.string.files_full_off_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Spacing.lg))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                PrimaryButton(stringResource(R.string.files_enable_all), onEnableAllFiles, Modifier.fillMaxWidth(), icon = R.drawable.ic_lock)
                Spacer(Modifier.height(Spacing.sm))
            }
            TonalButton(stringResource(R.string.files_add_folder), onAddFolder, Modifier.fillMaxWidth(), icon = R.drawable.ic_add)
            Spacer(Modifier.height(Spacing.sm))
            Text(stringResource(R.string.files_add_folder_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GrantsCard(grants: List<FolderGrant>, onRemove: (String) -> Unit, onAdd: () -> Unit) {
    CleoraCard(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = Spacing.lg)) {
        SectionHeader(
            title = stringResource(R.string.files_grants_title),
            subtitle = stringResource(R.string.files_grants_subtitle),
            actionLabel = stringResource(R.string.files_add_short),
            onAction = onAdd,
            modifier = Modifier.padding(horizontal = Spacing.xl),
        )
        grants.forEach { grant ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.xl, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(R.drawable.ic_folder, MaterialTheme.colorScheme.primary, size = 40.dp, iconSize = 20.dp)
                Spacer(Modifier.width(Spacing.md))
                Text(grant.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                CleoraIconButton(R.drawable.ic_close, stringResource(R.string.files_remove_grant, grant.label), { onRemove(grant.treeUri) })
            }
        }
    }
}

@Composable
private fun TypeGrid(overview: StorageOverview, onOpenClean: (CleanDestination) -> Unit) {
    val shown = listOf(
        StorageCategory.IMAGES, StorageCategory.VIDEOS, StorageCategory.AUDIO,
        StorageCategory.DOCUMENTS, StorageCategory.DOWNLOADS, StorageCategory.OTHER,
    )
    val usages = overview.categories.associateBy { it.category }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        SectionHeader(title = stringResource(R.string.files_by_type))
        shown.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                row.forEach { category ->
                    val usage = usages[category]
                    CleoraCard(
                        modifier = Modifier.weight(1f),
                        padding = PaddingValues(Spacing.lg),
                        onClick = {
                            onOpenClean(
                                when (category) {
                                    StorageCategory.IMAGES -> CleanDestination.LARGE_IMAGES
                                    StorageCategory.VIDEOS -> CleanDestination.LARGE_VIDEOS
                                    else -> CleanDestination.LARGE_FILES
                                },
                            )
                        },
                    ) {
                        IconBadge(category.icon, category.color(), size = 40.dp, iconSize = 20.dp)
                        Spacer(Modifier.height(Spacing.md))
                        Text(category.label(), style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (usage == null || usage.availability == Availability.NEEDS_ACCESS) stringResource(R.string.files_needs_access) else formatBytes(usage.bytes),
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileListCard(
    title: String,
    items: List<FileItem>?,
    emptyText: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    onOpen: (FileItem) -> Unit,
) {
    CleoraCard(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = Spacing.lg)) {
        SectionHeader(title = title, actionLabel = actionLabel, onAction = onAction, modifier = Modifier.padding(horizontal = Spacing.xl))
        Spacer(Modifier.height(Spacing.xs))
        when {
            items == null -> LoadingState(stringResource(R.string.files_loading))
            items.isEmpty() -> Text(
                emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.sm),
            )
            else -> items.forEach { item ->
                FileRow(
                    item = item,
                    selected = false,
                    onToggle = {},
                    onOpen = { onOpen(item) },
                    selectable = false,
                    modifier = Modifier.padding(horizontal = Spacing.sm),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- folder browser

@Composable
fun FileBrowserScreen(
    path: String?,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    viewModel: FileBrowserViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var sortMenu by remember { mutableStateOf(false) }

    LaunchedEffect(deletion) {
        deletion.completed.collect {
            viewModel.clearSelection()
            viewModel.reload()
        }
    }

    val listing = state.listing
    val title = listing?.relativePath?.substringAfterLast('/')?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.files_internal_storage)
    DetailScaffold(
        title = title,
        subtitle = listing?.relativePath?.takeIf { it.isNotEmpty() }?.let { "/$it" },
        onBack = onBack,
        actions = {
            Box {
                CleoraIconButton(R.drawable.ic_sort, stringResource(R.string.action_sort), { sortMenu = true })
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    BrowserSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        when (option) {
                                            BrowserSort.NAME -> R.string.files_sort_name
                                            BrowserSort.SIZE -> R.string.files_sort_size
                                            BrowserSort.DATE -> R.string.files_sort_date
                                        },
                                    ),
                                )
                            },
                            leadingIcon = if (option == state.sort) {
                                { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                            } else {
                                null
                            },
                            onClick = {
                                viewModel.setSort(option)
                                sortMenu = false
                            },
                        )
                    }
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(visible = state.selected.isNotEmpty(), enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                SelectionBar(
                    count = state.selected.size,
                    bytes = state.selectedBytes,
                    onDelete = {
                        val targets = state.entries.filter { it.path in state.selected && !it.isDirectory }.map { e ->
                            DeleteTarget(
                                key = ItemKey.file(e.path),
                                uri = Uri.fromFile(File(e.path)).toString(),
                                name = e.name,
                                sizeBytes = e.sizeBytes,
                                kind = TargetKind.FILE,
                                path = e.path,
                            )
                        }
                        deletion.request(targets, "files_browser")
                    },
                    onClear = viewModel::clearSelection,
                    onSelectAll = viewModel::selectAllFiles,
                )
            }
        },
    ) { padding ->
        when {
            state.loading -> LoadingState(stringResource(R.string.files_loading), Modifier.padding(padding))
            state.noAccess -> EmptyState(
                icon = R.drawable.ic_lock,
                title = stringResource(R.string.files_browser_no_access_title),
                message = stringResource(R.string.files_browser_no_access_body),
                actionLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) stringResource(R.string.files_enable_all) else null,
                onAction = { AccessRepository.allFilesAccessIntent(context)?.let(context::startActivity) },
                modifier = Modifier.padding(padding),
            )
            state.entries.isEmpty() -> EmptyState(
                icon = R.drawable.ic_folder_open,
                title = stringResource(R.string.files_folder_empty_title),
                message = stringResource(R.string.files_folder_empty_body),
                modifier = Modifier.padding(padding),
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    start = Spacing.sm,
                    end = Spacing.sm,
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + Spacing.xl,
                ),
            ) {
                items(state.entries, key = { it.path }) { entry ->
                    if (entry.isDirectory) {
                        FolderRow(entry, onClick = { onOpenFolder(entry.path) }, modifier = Modifier.animateItem())
                    } else {
                        EntryRow(
                            entry = entry,
                            selected = entry.path in state.selected,
                            onToggle = { viewModel.toggle(entry.path) },
                            onOpen = { context.openExternally(Uri.fromFile(File(entry.path)).toString(), null) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
    DeletionHost(deletion)
}

@Composable
private fun FolderRow(entry: DirectoryEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(R.drawable.ic_folder, MaterialTheme.colorScheme.primary, size = 48.dp)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.item_count, entry.childCount, formatCount(entry.childCount)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EntryRow(entry: DirectoryEntry, selected: Boolean, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val type = entry.type ?: FileType.OTHER
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (type == FileType.IMAGE || type == FileType.VIDEO) {
            Thumbnail(
                uri = Uri.fromFile(File(entry.path)).toString(),
                isVideo = type == FileType.VIDEO,
                version = entry.modifiedMillis,
                sizePx = 192,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            IconBadge(type.icon, type.color(), size = 48.dp)
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                "${formatBytes(entry.sizeBytes)} · ${formatDate(entry.modifiedMillis)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier
                .clip(CircleShape)
                .clickable(role = Role.Checkbox, onClick = onToggle)
                .padding(6.dp),
        ) { SelectionCheck(selected, onDark = false) }
    }
}
