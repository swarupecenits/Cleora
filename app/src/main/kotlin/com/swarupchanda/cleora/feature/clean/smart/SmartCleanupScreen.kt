package com.swarupchanda.cleora.feature.clean.smart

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.Confidence
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.RecommendationType
import com.swarupchanda.cleora.feature.clean.MediaAccessBanner
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.DangerButton
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.FileRow
import com.swarupchanda.cleora.ui.components.FileThumbnail
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.Pill
import com.swarupchanda.cleora.ui.components.SectionHeader
import com.swarupchanda.cleora.ui.components.SurfaceDivider
import com.swarupchanda.cleora.ui.components.cardColor
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.openExternally
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import kotlinx.coroutines.launch

private const val DELETE_SOURCE = "smart_cleanup"
private val ThumbSize = 56.dp

/** One-tap Smart Cleanup. It only recommends: the user picks suggestions, reviews files and confirms. */
@Composable
fun SmartCleanupScreen(
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: SmartCleanupViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val review by viewModel.review.collectAsStateWithLifecycle()
    val checked by viewModel.checked.collectAsStateWithLifecycle()
    val excluded by viewModel.excluded.collectAsStateWithLifecycle()
    val neverScanned by viewModel.neverScanned.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val access by viewModel.access.collectAsStateWithLifecycle()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::refreshAccess)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }

    LaunchedEffect(deletion) {
        deletion.completed.collect { outcome -> viewModel.onDeleted(outcome.removed.map { it.key }) }
    }

    val openItem: (FileItem) -> Unit = { item ->
        val mediaId = item.mediaId
        if (mediaId != null) onOpenMedia(mediaId) else context.openExternally(item.uri, item.mimeType)
    }
    val current = ui

    DetailScaffold(
        title = stringResource(R.string.clean_smart_title),
        subtitle = stringResource(R.string.clean_smart_subtitle),
        onBack = onBack,
        bottomBar = {
            if (current != null && current.items.isNotEmpty()) {
                CleanBar(
                    count = current.selectedCount,
                    bytes = current.selectedBytes,
                    preparing = preparing,
                    onClean = {
                        if (!preparing) {
                            scope.launch {
                                preparing = true
                                val targets = try {
                                    viewModel.targetsToClean()
                                } finally {
                                    preparing = false
                                }
                                deletion.request(targets, DELETE_SOURCE)
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        when {
            current == null -> Box(Modifier.fillMaxSize().padding(padding)) {
                LoadingState(stringResource(R.string.clean_smart_loading), Modifier.padding(top = Spacing.xxxl))
            }
            current.items.isEmpty() -> Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = Spacing.screen, vertical = Spacing.md)) {
                MediaAccessBanner(access, permission::request)
                when {
                    scanning || neverScanned == null -> LoadingState(stringResource(R.string.clean_smart_loading), Modifier.padding(top = Spacing.xxl))
                    neverScanned == true -> EmptyState(
                        icon = R.drawable.ic_radar,
                        title = stringResource(R.string.clean_hub_scan_title),
                        message = stringResource(R.string.clean_hub_scan_body),
                        actionLabel = stringResource(R.string.action_scan),
                        onAction = viewModel::startScan,
                        modifier = Modifier.padding(top = Spacing.xl),
                    )
                    else -> EmptyState(
                        icon = R.drawable.ic_task_alt,
                        title = stringResource(R.string.clean_smart_empty_title),
                        message = stringResource(R.string.clean_smart_empty_body),
                        modifier = Modifier.padding(top = Spacing.xl),
                    )
                }
            }
            else -> {
                val (safe, toReview) = current.items.partition { it.recommendation.confidence == Confidence.HIGH }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Spacing.screen,
                        end = Spacing.screen,
                        top = padding.calculateTopPadding() + Spacing.sm,
                        bottom = padding.calculateBottomPadding() + Spacing.xxl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    if (!access.hasAnyVisualMedia || access.visualPartial) {
                        item(key = "access", contentType = "banner") { MediaAccessBanner(access, permission::request) }
                    }
                    item(key = "note", contentType = "banner") {
                        InfoBanner(text = stringResource(R.string.clean_smart_note), icon = R.drawable.ic_verified_user)
                    }
                    if (safe.isNotEmpty()) {
                        item(key = "safe_header", contentType = "header") {
                            SectionHeader(
                                title = stringResource(R.string.clean_smart_section_safe),
                                subtitle = stringResource(R.string.clean_smart_section_safe_hint),
                                modifier = Modifier.padding(top = Spacing.sm),
                            )
                        }
                        items(safe, key = { it.type.name }, contentType = { "recommendation" }) { rec ->
                            RecommendationCard(
                                rec = rec,
                                settings = settings,
                                onToggle = { viewModel.toggle(rec.type) },
                                onReview = { viewModel.openReview(rec.type) },
                                onOpenItem = openItem,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    if (toReview.isNotEmpty()) {
                        item(key = "review_header", contentType = "header") {
                            SectionHeader(
                                title = stringResource(R.string.clean_smart_section_review),
                                subtitle = stringResource(R.string.clean_smart_section_review_hint),
                                modifier = Modifier.padding(top = Spacing.sm),
                            )
                        }
                        items(toReview, key = { it.type.name }, contentType = { "recommendation" }) { rec ->
                            RecommendationCard(
                                rec = rec,
                                settings = settings,
                                onToggle = { viewModel.toggle(rec.type) },
                                onReview = { viewModel.openReview(rec.type) },
                                onOpenItem = openItem,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }

    val sheet = review
    val sheetRec = sheet?.let { s -> current?.items?.firstOrNull { it.type == s.type } }
    if (sheet != null && sheetRec != null) {
        ReviewItemsSheet(
            rec = sheetRec,
            items = sheet.items,
            isSelected = { item -> sheetRec.type in checked && item.key !in excluded },
            onToggle = { item -> viewModel.toggleItem(sheetRec.type, item) },
            onSelectAll = { viewModel.selectAllIn(sheetRec.type) },
            onSelectNone = { viewModel.selectNoneIn(sheetRec.type) },
            onOpen = openItem,
            onDismiss = viewModel::closeReview,
        )
    }
    DeletionHost(deletion)
}

@Composable
private fun RecommendationCard(
    rec: RecommendationUi,
    settings: CleanerSettings?,
    onToggle: () -> Unit,
    onReview: () -> Unit,
    onOpenItem: (FileItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val recommendation = rec.recommendation
    val state = when {
        !rec.checked || rec.selectedCount == 0 -> ToggleableState.Off
        rec.excludedCount > 0 -> ToggleableState.Indeterminate
        else -> ToggleableState.On
    }
    val title = rec.type.title()
    val (icon, tint) = rec.type.visual()
    CleoraCard(modifier.fillMaxWidth(), padding = PaddingValues(start = Spacing.lg, end = Spacing.sm, top = Spacing.md, bottom = Spacing.xs)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .triStateToggleable(state = state, onClick = onToggle, role = Role.Checkbox)
                .padding(vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(icon, tint)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    rec.type.reason(settings),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TriStateCheckbox(state = state, onClick = null, modifier = Modifier.padding(horizontal = Spacing.md))
        }
        Spacer(Modifier.height(Spacing.md))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = Spacing.sm)) {
            ConfidencePill(recommendation.confidence)
            Spacer(Modifier.width(Spacing.sm))
            Text(
                pluralStringResource(R.plurals.clean_smart_count, recommendation.count, formatCount(recommendation.count), formatBytes(recommendation.bytes)),
                style = MaterialTheme.typography.labelLarge.tabular(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (rec.checked && rec.excludedCount > 0) {
            Text(
                stringResource(
                    R.string.clean_smart_sheet_selection,
                    formatCount(rec.selectedCount),
                    formatCount(recommendation.count),
                    formatBytes(rec.selectedBytes),
                ),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        Spacer(Modifier.height(Spacing.md))
        ThumbnailStrip(
            previews = rec.previews,
            total = recommendation.count,
            onOpen = onOpenItem,
            onMore = onReview,
            modifier = Modifier.padding(end = Spacing.sm),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onReview) {
                Icon(painterResource(R.drawable.ic_checklist), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.clean_smart_review_items), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ConfidencePill(confidence: Confidence) {
    val colors = CleoraThemeColors.current
    when (confidence) {
        Confidence.HIGH -> Pill(
            text = stringResource(R.string.clean_smart_safe),
            icon = R.drawable.ic_verified_user,
            container = colors.successContainer,
            content = colors.onSuccessContainer,
        )
        Confidence.REVIEW -> Pill(
            text = stringResource(R.string.clean_smart_review),
            icon = R.drawable.ic_visibility,
            container = colors.warningContainer,
            content = colors.onWarningContainer,
        )
    }
}

@Composable
private fun ThumbnailStrip(
    previews: List<FileItem>?,
    total: Int,
    onOpen: (FileItem) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = previews.orEmpty()
    val remaining = total - shown.size
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .height(ThumbSize),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (previews == null) {
            items(minOf(total, 4)) {
                Box(
                    Modifier
                        .size(ThumbSize)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            }
        } else {
            items(shown, key = { it.key }) { item ->
                FileThumbnail(
                    item = item,
                    size = ThumbSize,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = stringResource(R.string.action_open)) { onOpen(item) }
                        .semantics { contentDescription = item.name },
                )
            }
            if (remaining > 0) {
                item(key = "more") {
                    Box(
                        Modifier
                            .size(ThumbSize)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .clickable(onClickLabel = stringResource(R.string.clean_smart_review_items), onClick = onMore),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(R.string.clean_smart_more, formatCount(remaining)),
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanBar(count: Int, bytes: Long, preparing: Boolean, onClean: () -> Unit) {
    Surface(color = cardColor()) {
        Column(Modifier.navigationBarsPadding()) {
            SurfaceDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.screen, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    if (count > 0) {
                        Text(
                            pluralStringResource(R.plurals.selected_count, count, formatCount(count)),
                            style = MaterialTheme.typography.titleSmall.tabular(),
                        )
                        Text(
                            stringResource(R.string.clean_smart_bar_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            stringResource(R.string.clean_smart_nothing_selected),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(Spacing.md))
                DangerButton(
                    text = if (count > 0) stringResource(R.string.clean_smart_clean, formatBytes(bytes)) else stringResource(R.string.clean_smart_clean_none),
                    onClick = onClean,
                    enabled = count > 0,
                    loading = preparing,
                )
            }
        }
    }
}

@Composable
private fun ReviewItemsSheet(
    rec: RecommendationUi,
    items: List<FileItem>?,
    isSelected: (FileItem) -> Boolean,
    onToggle: (FileItem) -> Unit,
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
    onOpen: (FileItem) -> Unit,
    onDismiss: () -> Unit,
) {
    // Opens fully expanded: the list of files needs the room.
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = Spacing.xxl)) {
                Text(rec.type.title(), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(
                        R.string.clean_smart_sheet_selection,
                        formatCount(rec.selectedCount),
                        formatCount(rec.recommendation.count),
                        formatBytes(rec.selectedBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.padding(horizontal = Spacing.md)) {
                TextButton(onClick = onSelectAll) { Text(stringResource(R.string.action_select_all)) }
                TextButton(onClick = onSelectNone) { Text(stringResource(R.string.clean_smart_select_none)) }
            }
            SurfaceDivider()
            if (items == null) {
                LoadingState(stringResource(R.string.clean_smart_sheet_loading))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(start = Spacing.sm, end = Spacing.sm, top = Spacing.sm, bottom = Spacing.xl),
                ) {
                    items(items, key = { it.key }) { item ->
                        FileRow(
                            item = item,
                            selected = isSelected(item),
                            onToggle = { onToggle(item) },
                            onOpen = { onOpen(item) },
                        )
                    }
                    item(key = "nav_space") { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }
}

@Composable
internal fun RecommendationType.title(): String = stringResource(
    when (this) {
        RecommendationType.DUPLICATES -> R.string.clean_smart_type_duplicates
        RecommendationType.OLD_SCREENSHOTS -> R.string.clean_smart_type_old_screenshots
        RecommendationType.MESSAGING_STATUSES -> R.string.clean_smart_type_statuses
        RecommendationType.INSTALLER_FILES -> R.string.clean_smart_type_installers
        RecommendationType.MESSAGING_SENT -> R.string.clean_smart_type_sent
        RecommendationType.SIMILAR_PHOTOS -> R.string.clean_smart_type_similar
        RecommendationType.LARGE_OLD_VIDEOS -> R.string.clean_smart_type_large_videos
        RecommendationType.OLD_DOWNLOADS -> R.string.clean_smart_type_downloads
    },
)

@Composable
private fun RecommendationType.reason(settings: CleanerSettings?): String {
    val defaults = settings ?: CleanerSettings()
    return when (this) {
        RecommendationType.DUPLICATES -> stringResource(R.string.clean_smart_reason_duplicates)
        RecommendationType.OLD_SCREENSHOTS -> pluralStringResource(
            R.plurals.clean_smart_reason_old_screenshots,
            defaults.oldScreenshotDays,
            formatCount(defaults.oldScreenshotDays),
        )
        RecommendationType.MESSAGING_STATUSES -> stringResource(R.string.clean_smart_reason_statuses)
        RecommendationType.INSTALLER_FILES -> stringResource(R.string.clean_smart_reason_installers)
        RecommendationType.MESSAGING_SENT -> stringResource(R.string.clean_smart_reason_sent)
        RecommendationType.SIMILAR_PHOTOS -> stringResource(R.string.clean_smart_reason_similar)
        RecommendationType.LARGE_OLD_VIDEOS -> stringResource(R.string.clean_smart_reason_large_videos, formatBytes(defaults.largeVideoThresholdBytes))
        RecommendationType.OLD_DOWNLOADS -> stringResource(R.string.clean_smart_reason_downloads)
    }
}

@Composable
private fun RecommendationType.visual(): Pair<Int, Color> {
    val colors = CleoraThemeColors.current
    return when (this) {
        RecommendationType.DUPLICATES -> R.drawable.ic_content_copy to colors.images
        RecommendationType.OLD_SCREENSHOTS -> R.drawable.ic_screenshot_monitor to colors.downloads
        RecommendationType.MESSAGING_STATUSES -> R.drawable.ic_motion_photos_on to colors.apps
        RecommendationType.INSTALLER_FILES -> R.drawable.ic_android to colors.documents
        RecommendationType.MESSAGING_SENT -> R.drawable.ic_send to colors.apps
        RecommendationType.SIMILAR_PHOTOS -> R.drawable.ic_burst_mode to colors.audio
        RecommendationType.LARGE_OLD_VIDEOS -> R.drawable.ic_movie to colors.videos
        RecommendationType.OLD_DOWNLOADS -> R.drawable.ic_download to MaterialTheme.colorScheme.primary
    }
}

