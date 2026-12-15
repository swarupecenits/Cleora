package com.swarupchanda.cleora.feature.clean.similar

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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.model.SimilarGroup
import com.swarupchanda.cleora.domain.model.SimilarMember
import com.swarupchanda.cleora.domain.model.SimilarSensitivity
import com.swarupchanda.cleora.feature.clean.GroupGrid
import com.swarupchanda.cleora.feature.clean.MediaAccessBanner
import com.swarupchanda.cleora.feature.clean.SavingsHeader
import com.swarupchanda.cleora.feature.clean.gridColumns
import com.swarupchanda.cleora.feature.clean.listBottomPadding
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.ChoiceChips
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.CleoraProgressBar
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.MediaTile
import com.swarupchanda.cleora.ui.components.Pill
import com.swarupchanda.cleora.ui.components.SelectionBar
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDateTime
import com.swarupchanda.cleora.ui.components.formatResolution
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.delete.DeletionHost
import com.swarupchanda.cleora.ui.delete.DeletionViewModel
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular

private const val DELETE_SOURCE = "similar"

/** Visually similar photos (bursts, retakes, edits), compared side by side. The user decides what to keep. */
@Composable
fun SimilarScreen(
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: SimilarViewModel = hiltViewModel(),
    deletion: DeletionViewModel = hiltViewModel(),
) {
    val content by viewModel.content.collectAsStateWithLifecycle()
    val sensitivity by viewModel.sensitivity.collectAsStateWithLifecycle()
    val updating by viewModel.updating.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val access by viewModel.access.collectAsStateWithLifecycle()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::refreshAccess)

    LaunchedEffect(deletion) {
        deletion.completed.collect { outcome -> viewModel.onDeleted(outcome.removed.mapNotNull { it.mediaId }) }
    }

    DetailScaffold(
        title = stringResource(R.string.clean_sim_title),
        subtitle = stringResource(R.string.clean_sim_subtitle),
        onBack = onBack,
        actions = {
            if (!content?.groups.isNullOrEmpty()) {
                CleoraIconButton(R.drawable.ic_select_all, stringResource(R.string.clean_sim_select_all), viewModel::selectAllButBest)
                if (selection.count > 0) {
                    CleoraIconButton(R.drawable.ic_deselect, stringResource(R.string.clean_sim_clear), viewModel::clear)
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val columns = gridColumns(maxWidth - (Spacing.screen + Spacing.lg) * 2, minCellWidth = 132.dp, maxColumns = 4)
                val current = content
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = Spacing.sm,
                        bottom = padding.calculateBottomPadding() +
                            listBottomPadding(selection.count > 0, extra = if (selection.wipedGroups > 0) 88.dp else 0.dp),
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    if (!access.hasAnyVisualMedia || access.visualPartial) {
                        item(key = "access", contentType = "banner") {
                            MediaAccessBanner(access, permission::request, Modifier.padding(horizontal = Spacing.screen))
                        }
                    }
                    if (current != null && current.groups.isNotEmpty()) {
                        item(key = "summary", contentType = "summary") {
                            SavingsHeader(
                                bytes = current.reclaimableBytes,
                                caption = stringResource(R.string.clean_sim_savings_caption),
                                stats = listOf(
                                    formatCount(current.groups.size) to stringResource(R.string.clean_sim_stat_groups),
                                    formatCount(current.photoCount) to stringResource(R.string.clean_sim_stat_photos),
                                ),
                                note = stringResource(R.string.clean_sim_explainer),
                                modifier = Modifier.padding(horizontal = Spacing.screen),
                            )
                        }
                    }
                    item(key = "sensitivity", contentType = "chips") {
                        SensitivityPicker(
                            selected = sensitivity ?: SimilarSensitivity.BALANCED,
                            updating = updating,
                            onSelect = viewModel::setSensitivity,
                        )
                    }
                    when {
                        current == null -> item(key = "loading", contentType = "state") {
                            LoadingState(stringResource(R.string.clean_sim_loading), Modifier.padding(top = Spacing.xxl))
                        }
                        current.groups.isEmpty() -> item(key = "empty", contentType = "state") {
                            val relaxed = sensitivity == SimilarSensitivity.RELAXED
                            EmptyState(
                                icon = R.drawable.ic_burst_mode,
                                title = stringResource(R.string.clean_sim_empty_title),
                                message = stringResource(if (relaxed) R.string.clean_sim_empty_body_relaxed else R.string.clean_sim_empty_body),
                                actionLabel = if (relaxed) null else stringResource(R.string.clean_sim_try_relaxed),
                                onAction = if (relaxed) null else ({ viewModel.setSensitivity(SimilarSensitivity.RELAXED) }),
                            )
                        }
                        else -> items(current.groups, key = { it.id }, contentType = { "group" }) { group ->
                            SimilarGroupCard(
                                group = group,
                                columns = columns,
                                selected = selected,
                                onToggle = viewModel::toggle,
                                onOpen = onOpenMedia,
                                onKeepBest = { viewModel.keepBest(group) },
                                modifier = Modifier
                                    .padding(horizontal = Spacing.screen)
                                    .animateItem(),
                            )
                        }
                    }
                }
            }

            Column(Modifier.align(Alignment.BottomCenter)) {
                AnimatedVisibility(
                    visible = selection.wipedGroups > 0 && selection.count > 0,
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(150)),
                ) {
                    InfoBanner(
                        text = selection.wipedGroups.coerceAtLeast(1).let { pluralStringResource(R.plurals.clean_sim_warning, it, formatCount(it)) },
                        icon = R.drawable.ic_warning,
                        tone = BannerTone.WARNING,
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
                        onDelete = { deletion.request(viewModel.selectedTargets(), DELETE_SOURCE) },
                        onClear = viewModel::clear,
                    )
                }
            }
        }
    }
    DeletionHost(deletion)
}

@Composable
private fun SensitivityPicker(selected: SimilarSensitivity, updating: Boolean, onSelect: (SimilarSensitivity) -> Unit) {
    Column {
        Text(
            stringResource(R.string.clean_sim_sensitivity),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.xs)
                .semantics { heading() },
        )
        ChoiceChips(
            options = SimilarSensitivity.entries,
            selected = selected,
            label = { it.label() },
            onSelect = onSelect,
        )
        AnimatedVisibility(visible = updating, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Row(
                Modifier
                    .padding(horizontal = Spacing.screen)
                    .padding(top = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CleoraProgressBar(fraction = null, height = 4.dp, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(Spacing.md))
                Text(
                    stringResource(R.string.clean_sim_updating),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SimilarSensitivity.label(): String = stringResource(
    when (this) {
        SimilarSensitivity.STRICT -> R.string.clean_sim_strict
        SimilarSensitivity.BALANCED -> R.string.clean_sim_balanced
        SimilarSensitivity.RELAXED -> R.string.clean_sim_relaxed
    },
)

@Composable
private fun SimilarGroupCard(
    group: SimilarGroup,
    columns: Int,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    onKeepBest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CleoraThemeColors.current
    CleoraCard(modifier.fillMaxWidth(), padding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg, bottom = Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    pluralStringResource(R.plurals.clean_sim_group_title, group.members.size, formatCount(group.members.size)),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.clean_sim_group_reclaim, formatBytes(group.reclaimableBytes)),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = colors.success,
                )
            }
            if (group.isBurst) {
                Spacer(Modifier.width(Spacing.sm))
                Pill(
                    text = stringResource(R.string.clean_sim_burst),
                    icon = R.drawable.ic_burst_mode,
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))
        GroupGrid(group.members, columns = columns, spacing = 8.dp) { member ->
            SimilarTile(
                member = member,
                isBest = member.item.id == group.suggestedKeeperId,
                selected = member.item.id in selected,
                onToggle = { onToggle(member.item.id) },
                onOpen = { onOpen(member.item.id) },
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onKeepBest) {
                Icon(painterResource(R.drawable.ic_done_all), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.clean_sim_keep_best), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SimilarTile(member: SimilarMember, isBest: Boolean, selected: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    val item = member.item
    MediaTile(
        item = item,
        selected = selected,
        onToggle = onToggle,
        onOpen = onOpen,
        label = if (isBest) null else stringResource(R.string.clean_sim_percent, member.similarityPercent),
        badge = if (isBest) stringResource(R.string.clean_sim_best) else null,
        badgeColor = CleoraThemeColors.current.keep,
    )
    Spacer(Modifier.height(Spacing.xs))
    Text(
        listOf(formatResolution(item.width, item.height), formatBytes(item.sizeBytes)).filter { it.isNotEmpty() }.joinToString(" · "),
        style = MaterialTheme.typography.labelMedium.tabular(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        formatDateTime(item.captureTimeMillis),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
