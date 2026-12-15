package com.swarupchanda.cleora.feature.clean.messaging

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.repository.FolderGrant
import com.swarupchanda.cleora.domain.model.CleanupSafety
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.feature.clean.files.GrantedFolderRow
import com.swarupchanda.cleora.feature.clean.files.openFileItem
import com.swarupchanda.cleora.feature.clean.files.shortLocation
import com.swarupchanda.cleora.feature.clean.media.CleanSummaryCard
import com.swarupchanda.cleora.feature.clean.media.FloatingSelectionBar
import com.swarupchanda.cleora.feature.clean.media.SelectableTile
import com.swarupchanda.cleora.feature.clean.media.SelectionBarSpace
import com.swarupchanda.cleora.feature.clean.media.SelectionControls
import com.swarupchanda.cleora.feature.clean.media.SortMenu
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.FileRow
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.Pill
import com.swarupchanda.cleora.ui.components.SurfaceDivider
import com.swarupchanda.cleora.ui.components.Thumbnail
import com.swarupchanda.cleora.ui.components.cardColor
import com.swarupchanda.cleora.ui.components.color
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDate
import com.swarupchanda.cleora.ui.components.icon
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Motion
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import kotlinx.coroutines.launch

/**
 * "WhatsApp & junk": messaging media grouped by app and bucket, each with a clear safety label. Tapping a bucket
 * browses its files with selection; nothing is deleted without the user's selection and confirmation.
 */
@Composable
fun MessagingScreen(
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: MessagingViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val overviewList = rememberLazyListState()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::refreshAccess)
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.onFolderPicked(uri)
    }

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshAccess()
        onPauseOrDispose { }
    }
    LaunchedEffect(deletion) { deletion.completed.collect { viewModel.onDeleted(it) } }
    BackHandler(enabled = state.open != null) { viewModel.closeGroup() }

    val grantFolder: (MessagingApp) -> Unit = { app ->
        try {
            folderPicker.launch(viewModel.initialUriFor(app))
        } catch (_: ActivityNotFoundException) {
            viewModel.showNotice(MessagingNotice.PICKER_UNAVAILABLE)
        }
    }

    AnimatedContent(
        targetState = state.open,
        transitionSpec = { fadeIn(tween(Motion.SHORT + 60)) togetherWith fadeOut(tween(Motion.SHORT - 30)) },
        label = "messaging",
    ) { open ->
        if (open == null) {
            MessagingOverviewScreen(
                state = state,
                listState = overviewList,
                onBack = onBack,
                onOpenGroup = viewModel::openGroup,
                onGrantMedia = permission::request,
                onGrantFolder = grantFolder,
                onRemoveFolder = viewModel::removeFolder,
                onDismissNotice = viewModel::dismissNotice,
                onScan = viewModel::scan,
            )
        } else {
            MessagingGroupScreen(
                key = open,
                state = state,
                onBack = viewModel::closeGroup,
                onOpenItem = { item -> context.openFileItem(item, onOpenMedia) },
                onToggle = viewModel::toggle,
                onSelectAll = viewModel::selectAll,
                onClear = viewModel::clearSelection,
                onSort = viewModel::setSort,
                onLayout = viewModel::setLayout,
                onDelete = { deletion.request(viewModel.deletionTargets(), "messaging") },
            )
        }
    }
    DeletionHost(deletion)
}

// ---------------------------------------------------------------- overview

@Composable
private fun MessagingOverviewScreen(
    state: MessagingUiState,
    listState: LazyListState,
    onBack: () -> Unit,
    onOpenGroup: (MessagingGroupKey) -> Unit,
    onGrantMedia: () -> Unit,
    onGrantFolder: (MessagingApp) -> Unit,
    onRemoveFolder: (FolderGrant) -> Unit,
    onDismissNotice: () -> Unit,
    onScan: () -> Unit,
) {
    DetailScaffold(
        title = stringResource(R.string.clean_msg_title),
        onBack = onBack,
        actions = {
            CleoraIconButton(
                icon = R.drawable.ic_refresh,
                contentDescription = stringResource(R.string.clean_msg_rescan),
                onClick = onScan,
                enabled = !state.scanning,
            )
        },
    ) { padding ->
        val overview = state.overview
        if (overview == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                LoadingState(stringResource(R.string.clean_msg_loading))
            }
            return@DetailScaffold
        }
        val access = state.access
        val showAccessCard = !access.allFiles || access.folders.isNotEmpty()
        // Until some hidden folder is readable the card leads; afterwards it moves below the results.
        val accessFirst = !access.allFiles && access.coveredApps.isEmpty()
        val accessCard: @Composable () -> Unit = {
            HiddenFoldersCard(access = access, onGrant = onGrantFolder, onRemove = onRemoveFolder)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(
                start = Spacing.screen,
                end = Spacing.screen,
                top = Spacing.sm,
                bottom = padding.calculateBottomPadding() + Spacing.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "summary", contentType = "summary") { OverviewSummary(overview, state.scanning) }
            val notice = state.notice
            if (notice != null) {
                item(key = "notice", contentType = "notice") { MessagingNoticeBanner(notice, onDismissNotice) }
            }
            if (access.noMedia) {
                item(key = "media", contentType = "banner") {
                    InfoBanner(
                        title = stringResource(R.string.clean_msg_media_access_title),
                        text = stringResource(R.string.clean_msg_media_access_body),
                        icon = R.drawable.ic_lock,
                        actionLabel = stringResource(R.string.action_allow),
                        onAction = onGrantMedia,
                    )
                }
            } else if (access.partialMedia) {
                item(key = "partial", contentType = "banner") {
                    InfoBanner(
                        title = stringResource(R.string.clean_media_partial_title),
                        text = stringResource(R.string.clean_media_partial_body),
                        icon = R.drawable.ic_lock,
                        actionLabel = stringResource(R.string.clean_media_partial_action),
                        onAction = onGrantMedia,
                    )
                }
            }
            if (showAccessCard && accessFirst) item(key = "access", contentType = "access") { accessCard() }
            if (overview.sections.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    when {
                        state.scanning -> LoadingState(stringResource(R.string.clean_msg_loading))
                        !state.scannedOnce -> EmptyState(
                            icon = R.drawable.ic_radar,
                            title = stringResource(R.string.clean_media_not_indexed_title),
                            message = stringResource(R.string.clean_msg_not_indexed_body),
                            actionLabel = stringResource(R.string.action_scan),
                            onAction = onScan,
                        )
                        else -> EmptyState(
                            icon = R.drawable.ic_forum,
                            title = stringResource(R.string.clean_msg_empty_title),
                            message = stringResource(R.string.clean_msg_empty_body),
                        )
                    }
                }
            }
            overview.sections.forEach { section ->
                item(key = "app-${section.app.name}", contentType = "app") {
                    AppCard(section, onOpenGroup, Modifier.animateItem())
                }
            }
            if (showAccessCard && !accessFirst) item(key = "access", contentType = "access") { accessCard() }
        }
    }
}

@Composable
private fun OverviewSummary(overview: MessagingOverview, scanning: Boolean) {
    CleanSummaryCard(
        bytes = overview.bytes,
        caption = pluralStringResource(R.plurals.clean_msg_summary, overview.count, formatCount(overview.count)),
        updating = scanning,
    ) {
        if (overview.safeBytes > 0) {
            val colors = CleoraThemeColors.current
            Spacer(Modifier.height(Spacing.lg))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.successContainer)
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_verified_user),
                    contentDescription = null,
                    tint = colors.success,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.clean_msg_safe_summary, formatBytes(overview.safeBytes)),
                        style = MaterialTheme.typography.titleSmall.tabular(),
                        color = colors.onSuccessContainer,
                    )
                    Text(
                        stringResource(R.string.clean_msg_safe_summary_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSuccessContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppCard(section: MessagingAppSection, onOpenGroup: (MessagingGroupKey) -> Unit, modifier: Modifier = Modifier) {
    CleoraCard(modifier.fillMaxWidth(), padding = PaddingValues(vertical = Spacing.md)) {
        Row(
            Modifier
                .padding(horizontal = Spacing.xl, vertical = Spacing.xs)
                .semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(R.drawable.ic_forum, appColor(section.app))
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(appLabel(section.app), style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(R.plurals.clean_msg_meta, section.count, formatCount(section.count), formatBytes(section.bytes)),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        section.groups.forEach { group -> GroupRow(group, onClick = { onOpenGroup(group.key) }) }
    }
}

@Composable
private fun GroupRow(group: MessagingGroup, onClick: () -> Unit) {
    val kind = group.key.kind
    val count = group.items.size
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.clean_msg_open_group), onClick = onClick)
            .padding(horizontal = Spacing.xl, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(kind.iconRes, kind.tint(), size = 40.dp, iconSize = 20.dp)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(stringResource(kind.labelRes), style = MaterialTheme.typography.titleSmall)
            Text(
                pluralStringResource(R.plurals.clean_msg_meta, count, formatCount(count), formatBytes(group.bytes)),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            SafetyPill(group.safety)
        }
        Spacer(Modifier.width(Spacing.sm))
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SafetyPill(safety: CleanupSafety) {
    val colors = CleoraThemeColors.current
    if (safety == CleanupSafety.SAFE) {
        Pill(
            text = stringResource(R.string.clean_msg_safe),
            container = colors.successContainer,
            content = colors.onSuccessContainer,
            icon = R.drawable.ic_verified_user,
        )
    } else {
        Pill(
            text = stringResource(R.string.clean_msg_review),
            container = colors.warningContainer,
            content = colors.onWarningContainer,
            icon = R.drawable.ic_visibility,
        )
    }
}

@Composable
private fun MessagingNoticeBanner(notice: MessagingNotice, onDismiss: () -> Unit) {
    val (text, tone) = when (notice) {
        MessagingNotice.ADDED -> stringResource(R.string.clean_msg_notice_added) to BannerTone.SUCCESS
        MessagingNotice.NOT_MESSAGING_FOLDER -> stringResource(R.string.clean_msg_notice_not_messaging) to BannerTone.WARNING
        MessagingNotice.FAILED -> stringResource(R.string.clean_msg_notice_failed) to BannerTone.DANGER
        MessagingNotice.REMOVE_FAILED -> stringResource(R.string.clean_msg_notice_remove_failed) to BannerTone.DANGER
        MessagingNotice.PICKER_UNAVAILABLE -> stringResource(R.string.clean_msg_notice_no_picker) to BannerTone.WARNING
    }
    InfoBanner(
        text = text,
        tone = tone,
        icon = if (tone == BannerTone.SUCCESS) R.drawable.ic_task_alt else R.drawable.ic_info,
        actionLabel = stringResource(R.string.clean_msg_dismiss),
        onAction = onDismiss,
    )
}

@Composable
private fun HiddenFoldersCard(
    access: MessagingAccessUi,
    onGrant: (MessagingApp) -> Unit,
    onRemove: (FolderGrant) -> Unit,
) {
    CleoraCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_visibility_off, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(Spacing.md))
            Text(
                stringResource(R.string.clean_msg_access_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
        }
        Spacer(Modifier.height(Spacing.md))
        if (access.allFiles) {
            Text(
                stringResource(R.string.clean_msg_full_access_on),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                stringResource(R.string.clean_msg_access_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.sm))
            grantableApps.forEach { app ->
                AppAccessRow(app = app, granted = app in access.coveredApps, onGrant = { onGrant(app) })
            }
            Text(
                stringResource(R.string.clean_msg_picker_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Spacing.md))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(Spacing.md),
        ) {
            Icon(
                painterResource(R.drawable.ic_privacy_tip),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                stringResource(R.string.clean_msg_android_data_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (access.folders.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.lg))
            SurfaceDivider()
            Spacer(Modifier.height(Spacing.md))
            Text(stringResource(R.string.clean_msg_folders_title), style = MaterialTheme.typography.titleSmall)
            access.folders.forEach { folder ->
                GrantedFolderRow(label = folder.grant.label, onRemove = { onRemove(folder.grant) })
            }
        }
    }
}

@Composable
private fun AppAccessRow(app: MessagingApp, granted: Boolean, onGrant: () -> Unit) {
    val name = appLabel(app)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(R.drawable.ic_forum, appColor(app), size = 36.dp, iconSize = 18.dp)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(if (granted) R.string.clean_msg_app_granted else R.string.clean_msg_app_not_granted),
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) CleoraThemeColors.current.success else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (granted) {
            Icon(
                painterResource(R.drawable.ic_check_circle),
                contentDescription = null,
                tint = CleoraThemeColors.current.success,
                modifier = Modifier.padding(horizontal = Spacing.md),
            )
        } else {
            val description = stringResource(R.string.clean_msg_grant_app, name)
            TextButton(
                onClick = onGrant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.semantics { contentDescription = description },
            ) {
                Text(stringResource(R.string.action_grant_access))
            }
        }
    }
}

// ---------------------------------------------------------------- bucket detail

@Composable
private fun MessagingGroupScreen(
    key: MessagingGroupKey,
    state: MessagingUiState,
    onBack: () -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onSort: (MessagingSort) -> Unit,
    onLayout: (DetailLayout) -> Unit,
    onDelete: () -> Unit,
) {
    // While animating back to the overview this content outlives the open group; keep showing its last data.
    val detail = state.detail?.takeIf { it.key == key }
    val group = detail?.group
    val grid = state.layout == DetailLayout.GRID
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val subtitle = if (group == null) {
        appLabel(key.app)
    } else {
        stringResource(
            R.string.clean_msg_detail_subtitle,
            appLabel(key.app),
            pluralStringResource(R.plurals.clean_msg_meta, group.items.size, formatCount(group.items.size), formatBytes(group.bytes)),
        )
    }
    DetailScaffold(
        title = stringResource(key.kind.labelRes),
        subtitle = subtitle,
        onBack = onBack,
        actions = {
            CleoraIconButton(
                icon = if (grid) R.drawable.ic_view_list else R.drawable.ic_grid_view,
                contentDescription = stringResource(if (grid) R.string.clean_msg_layout_list else R.string.clean_msg_layout_grid),
                onClick = { onLayout(if (grid) DetailLayout.LIST else DetailLayout.GRID) },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            val centered = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
            when {
                detail == null -> Box(centered, contentAlignment = Alignment.Center) {
                    LoadingState(stringResource(R.string.clean_msg_loading))
                }
                detail.items.isEmpty() -> Box(centered, contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = R.drawable.ic_task_alt,
                        title = stringResource(R.string.clean_msg_group_empty_title),
                        message = stringResource(R.string.clean_msg_group_empty_body),
                        actionLabel = stringResource(R.string.action_back),
                        onAction = onBack,
                    )
                }
                else -> LazyVerticalGrid(
                    columns = if (grid) GridCells.Adaptive(108.dp) else GridCells.Adaptive(340.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Spacing.screen,
                        end = Spacing.screen,
                        top = Spacing.sm,
                        bottom = padding.calculateBottomPadding() + if (state.selected.isEmpty()) Spacing.xxl else SelectionBarSpace,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (grid) 6.dp else Spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(if (grid) 6.dp else Spacing.sm),
                ) {
                    item(key = "safety", span = { GridItemSpan(maxLineSpan) }, contentType = "safety") {
                        SafetyBanner(key.kind, group?.safety ?: CleanupSafety.REVIEW, Modifier.padding(bottom = Spacing.xs))
                    }
                    item(key = "controls", span = { GridItemSpan(maxLineSpan) }, contentType = "controls") {
                        SelectionControls(
                            selected = state.selected.size,
                            total = detail.items.size,
                            onSelectAll = onSelectAll,
                            onClear = onClear,
                        ) {
                            SortMenu(
                                options = MessagingSort.entries,
                                selected = state.sort,
                                label = { sortLabel(it) },
                                onSelect = { sort ->
                                    onSort(sort)
                                    scope.launch { gridState.scrollToItem(0) }
                                },
                            )
                        }
                    }
                    items(detail.items, key = { it.key }, contentType = { if (grid) "tile" else "row" }) { item ->
                        val selected = item.key in state.selected
                        if (grid) {
                            MessagingTile(
                                item = item,
                                selected = selected,
                                onToggle = { onToggle(item.key) },
                                onOpen = { onOpenItem(item) },
                                modifier = Modifier.animateItem(),
                            )
                        } else {
                            FileRow(
                                item = item,
                                selected = selected,
                                onToggle = { onToggle(item.key) },
                                onOpen = { onOpenItem(item) },
                                subtitle = listOf(formatDate(item.modifiedMillis), shortLocation(item.location))
                                    .filter { it.isNotEmpty() }
                                    .joinToString(" · "),
                                modifier = Modifier
                                    .animateItem()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else cardColor())
                                    .semantics { this.selected = selected }
                                    .padding(vertical = Spacing.xs),
                            )
                        }
                    }
                }
            }
            FloatingSelectionBar(
                count = state.selected.size,
                bytes = state.selectedBytes,
                onDelete = onDelete,
                onClear = onClear,
            )
        }
    }
}

@Composable
private fun SafetyBanner(kind: MessagingGroupKind, safety: CleanupSafety, modifier: Modifier = Modifier) {
    val safe = safety == CleanupSafety.SAFE
    InfoBanner(
        title = stringResource(if (safe) R.string.clean_msg_safe else R.string.clean_msg_review),
        text = stringResource(kind.noteRes),
        tone = if (safe) BannerTone.SUCCESS else BannerTone.WARNING,
        icon = if (safe) R.drawable.ic_verified_user else R.drawable.ic_visibility,
        modifier = modifier,
    )
}

@Composable
private fun MessagingTile(
    item: FileItem,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visual = item.type == FileType.IMAGE || item.type == FileType.VIDEO
    val isVideo = item.type == FileType.VIDEO
    SelectableTile(
        name = item.name,
        selected = selected,
        onToggle = onToggle,
        onOpen = onOpen,
        topLabel = if (isVideo) item.extension.uppercase().ifEmpty { stringResource(R.string.filetype_video) } else null,
        topIcon = if (isVideo) R.drawable.ic_play_arrow else null,
        bottomLabels = listOf(formatBytes(item.sizeBytes)),
        modifier = modifier,
    ) {
        if (visual) {
            Thumbnail(
                uri = item.uri,
                isVideo = isVideo,
                version = item.modifiedMillis,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(Spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painterResource(item.type.icon),
                    contentDescription = null,
                    tint = item.type.color(),
                    modifier = Modifier.size(30.dp),
                )
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    item.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- labels

@Composable
private fun appLabel(app: MessagingApp): String = stringResource(
    when (app) {
        MessagingApp.WHATSAPP -> R.string.clean_msg_app_whatsapp
        MessagingApp.WHATSAPP_BUSINESS -> R.string.clean_msg_app_whatsapp_business
        MessagingApp.TELEGRAM -> R.string.clean_msg_app_telegram
        MessagingApp.SIGNAL -> R.string.clean_msg_app_signal
        MessagingApp.OTHER -> R.string.clean_msg_app_other
    },
)

@Composable
private fun appColor(app: MessagingApp): Color {
    val colors = CleoraThemeColors.current
    return when (app) {
        MessagingApp.WHATSAPP -> colors.apps
        MessagingApp.WHATSAPP_BUSINESS -> colors.success
        MessagingApp.TELEGRAM -> colors.downloads
        MessagingApp.SIGNAL -> colors.images
        MessagingApp.OTHER -> colors.other
    }
}

@Composable
private fun sortLabel(sort: MessagingSort): String = stringResource(
    when (sort) {
        MessagingSort.LARGEST -> R.string.clean_media_sort_largest
        MessagingSort.NEWEST -> R.string.clean_media_sort_newest
        MessagingSort.OLDEST -> R.string.clean_media_sort_oldest
    },
)

@get:StringRes
private val MessagingGroupKind.labelRes: Int
    get() = when (this) {
        MessagingGroupKind.STATUSES -> R.string.clean_msg_group_statuses
        MessagingGroupKind.SENT -> R.string.clean_msg_group_sent
        MessagingGroupKind.IMAGES -> R.string.clean_msg_group_images
        MessagingGroupKind.VIDEOS -> R.string.clean_msg_group_videos
        MessagingGroupKind.GIFS -> R.string.clean_msg_group_gifs
        MessagingGroupKind.VOICE_NOTES -> R.string.clean_msg_group_voice_notes
        MessagingGroupKind.VIDEO_NOTES -> R.string.clean_msg_group_video_notes
        MessagingGroupKind.AUDIO -> R.string.clean_msg_group_audio
        MessagingGroupKind.DOCUMENTS -> R.string.clean_msg_group_documents
        MessagingGroupKind.STICKERS -> R.string.clean_msg_group_stickers
        MessagingGroupKind.PROFILE_PHOTOS -> R.string.clean_msg_group_profile_photos
        MessagingGroupKind.OTHER -> R.string.clean_msg_group_other
    }

/** What the bucket holds and why it is (or isn't) usually safe to remove. */
@get:StringRes
private val MessagingGroupKind.noteRes: Int
    get() = when (this) {
        MessagingGroupKind.STATUSES -> R.string.clean_msg_note_statuses
        MessagingGroupKind.SENT -> R.string.clean_msg_note_sent
        MessagingGroupKind.PROFILE_PHOTOS -> R.string.clean_msg_note_profile_photos
        MessagingGroupKind.STICKERS -> R.string.clean_msg_note_stickers
        MessagingGroupKind.DOCUMENTS -> R.string.clean_msg_note_documents
        MessagingGroupKind.VOICE_NOTES, MessagingGroupKind.AUDIO -> R.string.clean_msg_note_audio
        MessagingGroupKind.IMAGES, MessagingGroupKind.VIDEOS, MessagingGroupKind.GIFS, MessagingGroupKind.VIDEO_NOTES ->
            R.string.clean_msg_note_received
        MessagingGroupKind.OTHER -> R.string.clean_msg_note_other
    }

@get:DrawableRes
private val MessagingGroupKind.iconRes: Int
    get() = when (this) {
        MessagingGroupKind.STATUSES -> R.drawable.ic_motion_photos_on
        MessagingGroupKind.SENT -> R.drawable.ic_send
        MessagingGroupKind.IMAGES -> R.drawable.ic_image
        MessagingGroupKind.VIDEOS -> R.drawable.ic_movie
        MessagingGroupKind.GIFS -> R.drawable.ic_gif_box
        MessagingGroupKind.VOICE_NOTES -> R.drawable.ic_mic
        MessagingGroupKind.VIDEO_NOTES -> R.drawable.ic_videocam
        MessagingGroupKind.AUDIO -> R.drawable.ic_music_note
        MessagingGroupKind.DOCUMENTS -> R.drawable.ic_description
        MessagingGroupKind.STICKERS -> R.drawable.ic_mood
        MessagingGroupKind.PROFILE_PHOTOS -> R.drawable.ic_account_circle
        MessagingGroupKind.OTHER -> R.drawable.ic_folder
    }

@Composable
private fun MessagingGroupKind.tint(): Color {
    val colors = CleoraThemeColors.current
    return when (this) {
        MessagingGroupKind.STATUSES -> colors.apps
        MessagingGroupKind.SENT -> MaterialTheme.colorScheme.primary
        MessagingGroupKind.IMAGES, MessagingGroupKind.GIFS -> colors.images
        MessagingGroupKind.VIDEOS, MessagingGroupKind.VIDEO_NOTES -> colors.videos
        MessagingGroupKind.VOICE_NOTES, MessagingGroupKind.AUDIO -> colors.audio
        MessagingGroupKind.DOCUMENTS, MessagingGroupKind.STICKERS -> colors.documents
        MessagingGroupKind.PROFILE_PHOTOS -> colors.downloads
        MessagingGroupKind.OTHER -> colors.other
    }
}
