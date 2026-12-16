package com.swarupchanda.cleora.feature.swipe

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.repository.MediaRepository
import com.swarupchanda.cleora.data.repository.SwipeRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.model.ScanState
import com.swarupchanda.cleora.domain.model.SwipeFilter
import com.swarupchanda.cleora.domain.model.SwipeSessionSummary
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.CleoraProgressBar
import com.swarupchanda.cleora.ui.components.DangerButton
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LocalTabBarInset
import com.swarupchanda.cleora.ui.components.PrimaryButton
import com.swarupchanda.cleora.ui.components.SectionHeader
import com.swarupchanda.cleora.ui.components.SurfaceDivider
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDate
import com.swarupchanda.cleora.ui.components.formatRelative
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

private const val COMPLETED_PREVIEW = 3
private val PhotoFilters = SwipeFilter.entries.filterNot { it.isVideo }

@HiltViewModel
class SwipeHomeViewModel @Inject constructor(
    private val swipe: SwipeRepository,
    private val accessRepository: AccessRepository,
    private val scanEngine: ScanEngine,
    media: MediaRepository,
) : ViewModel() {
    val access: StateFlow<AccessState> = accessRepository.state

    /** All sessions, most recently used first; null while loading. */
    val sessions: StateFlow<List<SwipeSessionSummary>?> =
        swipe.sessions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val indexedCount: StateFlow<Int?> = media.indexedCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How many items each filter would review, refreshed whenever the index grows or shrinks. */
    val counts: StateFlow<Map<SwipeFilter, Int>?> = media.indexedCount
        .distinctUntilChanged()
        .mapLatest { SwipeFilter.entries.associateWith { swipe.countFor(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val scanning: StateFlow<Boolean> = scanEngine.state
        .map { it is ScanState.Running }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), scanEngine.state.value is ScanState.Running)

    private val _starting = MutableStateFlow(false)
    val starting: StateFlow<Boolean> = _starting.asStateFlow()

    private val started = Channel<Long>(Channel.BUFFERED)

    /** Ids of sessions just created, to open them. */
    val sessionStarted: Flow<Long> = started.receiveAsFlow()

    fun start(filter: SwipeFilter) {
        if (_starting.value) return
        _starting.value = true
        viewModelScope.launch {
            try {
                started.send(swipe.start(filter))
            } finally {
                _starting.value = false
            }
        }
    }

    /** Forgets a session and its decisions. Nothing is deleted. */
    fun discard(sessionId: Long) {
        viewModelScope.launch { swipe.deleteSession(sessionId) }
    }

    /** After the permission dialog: re-read access and index whatever just became visible. */
    fun onPermissionResult() {
        if (accessRepository.refresh().hasAnyVisualMedia) scanEngine.start(ScanTrigger.AUTO)
    }

    fun scan() {
        scanEngine.start(ScanTrigger.MANUAL)
    }
}

/** SwipeClean tab: explains the feature, resumes unfinished sessions and starts new ones. */
@Composable
fun SwipeHomeScreen(
    onOpenSession: (Long) -> Unit,
    onReview: (Long) -> Unit,
    viewModel: SwipeHomeViewModel = hiltViewModel(),
) {
    val access by viewModel.access.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    val indexed by viewModel.indexedCount.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val starting by viewModel.starting.collectAsStateWithLifecycle()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::onPermissionResult)
    val openSession by rememberUpdatedState(onOpenSession)
    LaunchedEffect(viewModel) { viewModel.sessionStarted.collect { openSession(it) } }

    var selected by rememberSaveable { mutableStateOf(SwipeFilter.ALL) }
    var discardId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showAllCompleted by rememberSaveable { mutableStateOf(false) }

    val all = sessions.orEmpty()
    val unfinished = remember(all) { all.filterNot { it.isCompleted } }
    val completed = remember(all) { all.filter { it.isCompleted } }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = topInset + Spacing.md, bottom = Spacing.xxl + LocalTabBarInset.current),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        item(key = "header") { SwipeHeader() }
        item(key = "hero") { HeroCard() }
        if (!access.hasAnyVisualMedia) {
            item(key = "permission") {
                InfoBanner(
                    title = stringResource(R.string.swipe_permission_title),
                    text = stringResource(R.string.swipe_permission_body),
                    icon = R.drawable.ic_lock,
                    actionLabel = stringResource(R.string.action_allow),
                    onAction = permission::request,
                )
            }
        } else if (access.visualPartial) {
            item(key = "partial") {
                InfoBanner(
                    title = stringResource(R.string.swipe_partial_title),
                    text = stringResource(R.string.swipe_partial_body),
                    icon = R.drawable.ic_photo_library,
                    tone = BannerTone.WARNING,
                    actionLabel = stringResource(R.string.swipe_partial_action),
                    onAction = permission::request,
                )
            }
        }
        if (access.hasAnyVisualMedia && indexed == 0) {
            item(key = "index") {
                if (scanning) {
                    InfoBanner(text = stringResource(R.string.swipe_indexing), icon = R.drawable.ic_sync)
                } else {
                    InfoBanner(
                        title = stringResource(R.string.swipe_index_empty_title),
                        text = stringResource(R.string.swipe_index_empty_body),
                        icon = R.drawable.ic_radar,
                        actionLabel = stringResource(R.string.swipe_index_scan),
                        onAction = viewModel::scan,
                    )
                }
            }
        }
        if (unfinished.isNotEmpty()) {
            item(key = "continue") { SectionHeader(title = stringResource(R.string.swipe_continue_title)) }
            items(unfinished, key = { "session-${it.id}" }) { session ->
                SessionCard(
                    session = session,
                    onResume = { onOpenSession(session.id) },
                    onReview = { onReview(session.id) },
                    onDiscard = { discardId = session.id },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        item(key = "start") {
            StartCard(
                counts = counts,
                selected = selected,
                enabled = access.hasAnyVisualMedia,
                starting = starting,
                onSelect = { selected = it },
                onStart = { viewModel.start(selected) },
            )
        }
        if (completed.isNotEmpty()) {
            item(key = "completed") {
                CompletedSessions(
                    sessions = completed,
                    expanded = showAllCompleted,
                    onToggle = { showAllCompleted = !showAllCompleted },
                    onReview = onReview,
                    onRemove = { discardId = it },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    val pendingDiscard = discardId
    if (pendingDiscard != null) {
        DiscardDialog(
            decisions = all.firstOrNull { it.id == pendingDiscard }?.reviewedCount ?: 0,
            onConfirm = {
                viewModel.discard(pendingDiscard)
                discardId = null
            },
            onDismiss = { discardId = null },
        )
    }
}

@Composable
private fun SwipeHeader() {
    Column {
        Text(
            stringResource(R.string.swipe_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.swipe_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HeroCard() {
    val scheme = MaterialTheme.colorScheme
    val colors = CleoraThemeColors.current
    CleoraCard(Modifier.fillMaxWidth(), color = scheme.primaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.swipe_hero_title), style = MaterialTheme.typography.titleLarge, color = scheme.onPrimaryContainer)
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    stringResource(R.string.swipe_hero_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
            Spacer(Modifier.width(Spacing.md))
            HeroIllustration()
        }
        Spacer(Modifier.height(Spacing.lg))
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            HowToStep(R.drawable.ic_swipe_left, colors.delete, stringResource(R.string.swipe_hero_left), Modifier.weight(1f).fillMaxHeight())
            HowToStep(R.drawable.ic_swipe_right, colors.keep, stringResource(R.string.swipe_hero_right), Modifier.weight(1f).fillMaxHeight())
            HowToStep(R.drawable.ic_checklist, scheme.primary, stringResource(R.string.swipe_hero_review), Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Two tilted photo cards with keep and delete marks. */
@Composable
private fun HeroIllustration() {
    val scheme = MaterialTheme.colorScheme
    val colors = CleoraThemeColors.current
    Box(Modifier.size(width = 96.dp, height = 88.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(width = 50.dp, height = 66.dp)
                .graphicsLayer {
                    rotationZ = -12f
                    translationX = -14.dp.toPx()
                }
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.primary.copy(alpha = 0.25f)),
        )
        Box(
            Modifier
                .size(width = 50.dp, height = 66.dp)
                .graphicsLayer {
                    rotationZ = 8f
                    translationX = 10.dp.toPx()
                }
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_image), contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
        }
        HeroMark(R.drawable.ic_close, colors.delete, Modifier.align(Alignment.BottomStart))
        HeroMark(R.drawable.ic_favorite_fill, colors.keep, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun HeroMark(icon: Int, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun HowToStep(icon: Int, tint: Color, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f))
            .padding(horizontal = Spacing.sm, vertical = Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(Spacing.xs))
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** An unfinished session with its progress, stats and actions. */
@Composable
private fun SessionCard(
    session: SwipeSessionSummary,
    onResume: () -> Unit,
    onReview: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = CleoraThemeColors.current
    val reviewed = session.reviewedCount
    val total = max(session.totalCount, reviewed)
    val fraction = if (total > 0) reviewed / total.toFloat() else 0f
    CleoraCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(session.filter.icon, scheme.primary)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(session.filter.label(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.swipe_session_updated, formatRelative(session.updatedAtMillis)),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            Text(
                stringResource(R.string.swipe_percent, (fraction * 100).roundToInt()),
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = scheme.primary,
            )
        }
        Spacer(Modifier.height(Spacing.md))
        CleoraProgressBar(fraction)
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.swipe_session_progress, formatCount(reviewed), formatCount(total)),
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.md))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            StatPill(pluralStringResource(R.plurals.swipe_session_kept, session.keptCount, formatCount(session.keptCount)), colors.keep)
            StatPill(pluralStringResource(R.plurals.swipe_session_marked, session.markedCount, formatCount(session.markedCount)), colors.delete)
            StatPill(stringResource(R.string.swipe_session_savings, formatBytes(session.markedBytes)), scheme.primary)
        }
        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(stringResource(R.string.swipe_resume), onResume, Modifier.fillMaxWidth(), icon = R.drawable.ic_swipe)
        Spacer(Modifier.height(Spacing.xs))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onReview, enabled = session.markedCount > 0) {
                Text(stringResource(R.string.swipe_review_marked))
            }
            TextButton(onClick = onDiscard) {
                Text(stringResource(R.string.swipe_discard), color = colors.danger)
            }
        }
    }
}

@Composable
private fun StatPill(text: String, dot: Color) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium.tabular(), maxLines = 1)
    }
}

/** Filter picker with live counts and the start button. */
@Composable
private fun StartCard(
    counts: Map<SwipeFilter, Int>?,
    selected: SwipeFilter,
    enabled: Boolean,
    starting: Boolean,
    onSelect: (SwipeFilter) -> Unit,
    onStart: () -> Unit,
) {
    CleoraCard(Modifier.fillMaxWidth()) {
        SectionHeader(title = stringResource(R.string.swipe_start_title), subtitle = stringResource(R.string.swipe_start_subtitle))
        Spacer(Modifier.height(Spacing.lg))
        PhotoFilters.chunked(2).forEach { row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                row.forEach { filter ->
                    FilterOption(
                        filter = filter,
                        count = counts?.get(filter),
                        selected = filter == selected,
                        enabled = enabled,
                        onSelect = { onSelect(filter) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(Spacing.sm))
        }
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.swipe_videos_header),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.sm))
        FilterOption(
            filter = SwipeFilter.VIDEOS,
            count = counts?.get(SwipeFilter.VIDEOS),
            selected = selected == SwipeFilter.VIDEOS,
            enabled = enabled,
            onSelect = { onSelect(SwipeFilter.VIDEOS) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.xl))
        val count = counts?.get(selected) ?: 0
        PrimaryButton(
            text = if (count > 0) {
                pluralStringResource(if (selected.isVideo) R.plurals.swipe_start_videos else R.plurals.swipe_start_photos, count, formatCount(count))
            } else {
                stringResource(R.string.swipe_start_empty)
            },
            onClick = onStart,
            modifier = Modifier.fillMaxWidth(),
            icon = R.drawable.ic_swipe,
            enabled = enabled && count > 0,
            loading = starting,
        )
    }
}

@Composable
private fun FilterOption(
    filter: SwipeFilter,
    count: Int?,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val available = enabled && count != null && count > 0
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .alpha(if (available || count == null) 1f else 0.45f)
            .clip(shape)
            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainer)
            .then(if (selected) Modifier.border(1.5.dp, scheme.primary, shape) else Modifier)
            .selectable(selected = selected, enabled = available, role = Role.RadioButton, onClick = onSelect)
            .padding(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(filter.icon),
            contentDescription = null,
            tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                filter.label(),
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (count == null) "—" else mediaCountText(count, filter.isVideo),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = if (selected) scheme.onPrimaryContainer.copy(alpha = 0.75f) else scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Finished sessions, compact; ones that still have items marked for deletion offer a review. */
@Composable
private fun CompletedSessions(
    sessions: List<SwipeSessionSummary>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onReview: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = if (expanded) sessions else sessions.take(COMPLETED_PREVIEW)
    Column(modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.swipe_completed_title),
            actionLabel = if (sessions.size > COMPLETED_PREVIEW) stringResource(if (expanded) R.string.swipe_show_less else R.string.swipe_show_all) else null,
            onAction = onToggle,
        )
        Spacer(Modifier.height(Spacing.sm))
        CleoraCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = Spacing.lg, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs)) {
            shown.forEachIndexed { index, session ->
                if (index > 0) SurfaceDivider()
                CompletedRow(session, onReview = { onReview(session.id) }, onRemove = { onRemove(session.id) })
            }
        }
    }
}

@Composable
private fun CompletedRow(session: SwipeSessionSummary, onReview: () -> Unit, onRemove: () -> Unit) {
    val colors = CleoraThemeColors.current
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(session.filter.icon, colors.success, size = 36.dp, iconSize = 18.dp)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(session.filter.label(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(
                    formatDate(session.updatedAtMillis),
                    pluralStringResource(R.plurals.swipe_completed_reviewed, session.reviewedCount, formatCount(session.reviewedCount)),
                ).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (session.markedCount > 0) {
                Text(
                    pluralStringResource(
                        R.plurals.swipe_completed_marked,
                        session.markedCount,
                        formatCount(session.markedCount),
                        formatBytes(session.markedBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.delete,
                    maxLines = 1,
                )
            }
        }
        if (session.markedCount > 0) {
            TextButton(onClick = onReview) { Text(stringResource(R.string.action_review)) }
        }
        CleoraIconButton(R.drawable.ic_close, stringResource(R.string.swipe_remove_session), onRemove, tint = scheme.onSurfaceVariant)
    }
}

@Composable
private fun DiscardDialog(decisions: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconBadge(R.drawable.ic_history, CleoraThemeColors.current.danger, size = 52.dp, iconSize = 26.dp) },
        title = { Text(stringResource(R.string.swipe_discard_title), textAlign = TextAlign.Center) },
        text = {
            Text(
                pluralStringResource(R.plurals.swipe_discard_body, decisions, formatCount(decisions)),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = { DangerButton(text = stringResource(R.string.swipe_discard_confirm), onClick = onConfirm, icon = null) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
