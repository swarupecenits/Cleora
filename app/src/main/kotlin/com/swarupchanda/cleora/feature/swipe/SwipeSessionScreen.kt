package com.swarupchanda.cleora.feature.swipe

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.SwipeDecision
import com.swarupchanda.cleora.domain.model.SwipeSessionSummary
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.CleoraProgressBar
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.PrimaryButton
import com.swarupchanda.cleora.ui.components.SurfaceDivider
import com.swarupchanda.cleora.ui.components.TonalButton
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDateTime
import com.swarupchanda.cleora.ui.components.formatDuration
import com.swarupchanda.cleora.ui.components.formatResolution
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private const val FLY_DISTANCE = 1.5f
private const val INFO_DRAG = 0.16f
private const val MIN_FLING_DRAG = 0.08f
private const val MIN_FLY_SPEED = 3.5f
private const val PRELOAD_AHEAD = 2
private val FlingVelocity = 900.dp
private val SettleSpring = spring<Float>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
private val EnterSpring = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

/**
 * Full-screen SwipeClean review: swipe right (or tap the heart) to keep, left (or tap the bin) to mark for deletion,
 * up for details. Swipes only record decisions; deleting happens in [SwipeReviewScreen] after confirmation.
 */
@Composable
fun SwipeSessionScreen(
    sessionId: Long,
    onBack: () -> Unit,
    onReview: (Long) -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: SwipeSessionViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    // Runs on every return to the screen, e.g. after a card was deleted from the full-screen viewer.
    LaunchedEffect(viewModel) { viewModel.revalidate() }
    val loaded = settings
    ImmersiveDarkTheme(dynamicColor = loaded?.dynamicColor == true) {
        if (loaded == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            )
        } else {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val summary by viewModel.summary.collectAsStateWithLifecycle()
            SessionContent(
                state = state,
                summary = summary,
                hapticsEnabled = loaded.hapticsEnabled,
                onBack = onBack,
                onReview = { onReview(sessionId) },
                onOpenMedia = onOpenMedia,
                onDecide = viewModel::decide,
                onSkip = viewModel::skip,
                onUndo = viewModel::undo,
                onEntered = viewModel::consumeEntry,
                onDone = { viewModel.complete(onBack) },
            )
        }
    }
}

@Composable
private fun SessionContent(
    state: SwipeSessionState,
    summary: SwipeSessionSummary?,
    hapticsEnabled: Boolean,
    onBack: () -> Unit,
    onReview: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    onDecide: (MediaItem, SwipeDecision) -> Boolean,
    onSkip: (MediaItem) -> Boolean,
    onUndo: () -> Unit,
    onEntered: (Long) -> Unit,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val window = LocalWindowInfo.current.containerSize
    val requestSize = IntSize(window.width, window.height)
    val flyDistance = window.width * FLY_DISTANCE
    val flingVelocity = with(LocalDensity.current) { FlingVelocity.toPx() }
    val deck = remember { DeckSize() }
    var failed by remember { mutableStateOf(emptySet<Long>()) }
    var infoId by rememberSaveable { mutableStateOf<Long?>(null) }
    val hapticsOn by rememberUpdatedState(hapticsEnabled)
    val undoing by rememberUpdatedState(state.undoing)

    val queue = state.queue
    val top = queue.firstOrNull()
    val entry = state.entry
    val motion = remember(top?.id) {
        val returning = top != null && entry != null && entry.mediaId == top.id
        CardMotion(if (returning && entry.fromLeft) -flyDistance else if (returning) flyDistance else 0f)
    }

    // A card brought back by undo slides in from the side it left.
    LaunchedEffect(motion) {
        if (top != null && motion.busy) {
            animate(motion.x, 0f, animationSpec = EnterSpring) { value, _ -> motion.x = value }
            motion.busy = false
            onEntered(top.id)
        }
    }

    // The card below the top one loads with the deck; the next ones are decoded ahead of time.
    val upcoming = remember(queue) { queue.drop(2).take(PRELOAD_AHEAD) }
    LaunchedEffect(upcoming, requestSize) {
        val loader = SingletonImageLoader.get(context)
        upcoming.forEach { loader.enqueue(cardRequest(context, it, requestSize)) }
    }

    fun buzz(type: HapticFeedbackType) {
        if (hapticsOn) haptics.performHapticFeedback(type)
    }

    fun settle(velocity: Velocity = Velocity.Zero) {
        val m = motion
        m.job?.cancel()
        m.job = scope.launch {
            launch { animate(m.x, 0f, velocity.x, SettleSpring) { value, _ -> m.x = value } }
            launch { animate(m.y, 0f, velocity.y, SettleSpring) { value, _ -> m.y = value } }
        }
    }

    /** Flies the top card off to the side of [decision], then records it. [velocityX] is null for button presses. */
    fun commit(item: MediaItem, decision: SwipeDecision, velocityX: Float? = null) {
        val m = motion
        if (item.id != top?.id || m.busy) return
        val unavailable = item.id in failed
        if (decision == SwipeDecision.DELETE && unavailable) {
            settle()
            return
        }
        m.busy = true
        m.job?.cancel()
        buzz(HapticFeedbackType.Confirm)
        m.job = scope.launch {
            val target = if (decision == SwipeDecision.KEEP) flyDistance else -flyDistance
            val spec: AnimationSpec<Float> = if (velocityX == null) {
                tween(durationMillis = 260, easing = FastOutLinearInEasing)
            } else {
                val speed = max(abs(velocityX), deck.width * MIN_FLY_SPEED).coerceAtLeast(1f)
                tween(durationMillis = (abs(target - m.x) / speed * 1000f).roundToInt().coerceIn(120, 300), easing = LinearEasing)
            }
            animate(m.x, target, animationSpec = spec) { value, _ -> m.x = value }
            val recorded = if (unavailable) onSkip(item) else onDecide(item, decision)
            if (!recorded) {
                animate(m.x, 0f, animationSpec = SettleSpring) { value, _ -> m.x = value }
                m.y = 0f
                m.busy = false
            }
        }
    }

    fun release(item: MediaItem, velocity: Velocity) {
        val m = motion
        val threshold = deck.threshold
        if (threshold <= 0f) return settle(velocity)
        val horizontalFling = abs(velocity.x) > flingVelocity && abs(velocity.x) > abs(velocity.y)
        val minDrag = deck.width * MIN_FLING_DRAG
        val decision = when {
            horizontalFling && velocity.x > 0f && m.x > minDrag -> SwipeDecision.KEEP
            horizontalFling && velocity.x < 0f && m.x < -minDrag -> SwipeDecision.DELETE
            m.x >= threshold -> SwipeDecision.KEEP
            m.x <= -threshold -> SwipeDecision.DELETE
            else -> null
        }
        if (decision != null) return commit(item, decision, velocity.x)
        val swipedUp = -m.y / VERTICAL_DAMPING > deck.height * INFO_DRAG ||
            (velocity.y < -flingVelocity && abs(velocity.y) > abs(velocity.x))
        settle(velocity)
        if (swipedUp) infoId = item.id
    }

    val busy = motion.busy || state.undoing
    val interactive = top != null && !busy
    val canUndo = !busy && (summary?.reviewedCount ?: 0) > 0

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            SessionTopBar(summary = summary, finished = state.finished, onBack = onBack, onReview = onReview)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg, bottom = Spacing.sm + BehindPeek),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.phase == SessionPhase.MISSING -> EmptyState(
                        icon = R.drawable.ic_swipe,
                        title = stringResource(R.string.swipe_missing_title),
                        message = stringResource(R.string.swipe_missing_body),
                        actionLabel = stringResource(R.string.action_back),
                        onAction = onBack,
                    )
                    state.finished -> SessionSummaryCard(
                        summary = summary,
                        videos = summary?.filter?.isVideo == true,
                        onReview = onReview,
                        onDone = onDone,
                    )
                    top == null -> LoadingState(stringResource(R.string.swipe_loading))
                    else -> CardDeck(
                        queue = queue,
                        motion = motion,
                        deck = deck,
                        failed = failed,
                        requestSize = requestSize,
                        isBlocked = { undoing },
                        onThreshold = { buzz(HapticFeedbackType.GestureThresholdActivate) },
                        onRelease = ::release,
                        onCancel = { settle() },
                        onFailed = { id -> failed = failed + id },
                        onOpen = { item -> onOpenMedia(item.id) },
                        onSkip = { item -> commit(item, SwipeDecision.KEEP) },
                    )
                }
            }
            when {
                state.phase != SessionPhase.READY -> Spacer(Modifier.height(Spacing.lg))
                state.finished -> TextButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = Spacing.md),
                ) {
                    Icon(painterResource(R.drawable.ic_undo), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(R.string.swipe_undo_last))
                }
                else -> DeckControls(
                    motion = motion,
                    deck = deck,
                    enabled = interactive,
                    canDelete = top != null && top.id !in failed,
                    canUndo = canUndo,
                    onDelete = { top?.let { commit(it, SwipeDecision.DELETE) } },
                    onUndo = onUndo,
                    onInfo = { infoId = top?.id },
                    onKeep = { top?.let { commit(it, SwipeDecision.KEEP) } },
                )
            }
        }
        val infoItem = infoId?.let { id -> queue.firstOrNull { it.id == id } }
        if (infoItem != null) {
            SwipeInfoSheet(
                item = infoItem,
                onOpenFullScreen = {
                    infoId = null
                    onOpenMedia(infoItem.id)
                },
                onDismiss = { infoId = null },
            )
        }
    }
}

@Composable
private fun SessionTopBar(summary: SwipeSessionSummary?, finished: Boolean, onBack: () -> Unit, onReview: () -> Unit) {
    val reviewed = summary?.reviewedCount ?: 0
    val total = max(summary?.totalCount ?: 0, if (finished) reviewed else reviewed + 1)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = Spacing.xs, end = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CleoraIconButton(R.drawable.ic_arrow_back, stringResource(R.string.action_back), onBack)
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = Spacing.xs),
            ) {
                if (summary != null) {
                    Text(
                        text = if (finished) {
                            pluralStringResource(R.plurals.swipe_position_done, reviewed, formatCount(reviewed))
                        } else {
                            stringResource(R.string.swipe_position, formatCount(reviewed + 1), formatCount(total))
                        },
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        maxLines = 1,
                    )
                    Text(
                        summary.filter.label(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (summary != null) ReviewButton(count = summary.markedCount, onClick = onReview)
        }
        CleoraProgressBar(
            fraction = if (total > 0) reviewed / total.toFloat() else 0f,
            height = 4.dp,
            modifier = Modifier.padding(horizontal = Spacing.screen),
        )
    }
}

/** Pending-review shortcut with the number of items marked for deletion. */
@Composable
private fun ReviewButton(count: Int, onClick: () -> Unit) {
    val colors = CleoraThemeColors.current
    val scheme = MaterialTheme.colorScheme
    val description = pluralStringResource(R.plurals.swipe_review_button_a11y, count, formatCount(count))
    Row(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .background(scheme.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(start = Spacing.md, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = colors.delete, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.action_review), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(Spacing.sm))
        Box(
            Modifier
                .defaultMinSize(minWidth = 24.dp)
                .height(24.dp)
                .clip(CircleShape)
                .background(if (count > 0) colors.delete else scheme.surfaceContainerHighest)
                .padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                formatCount(count),
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = if (count > 0) Color.White else scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeckControls(
    motion: CardMotion,
    deck: DeckSize,
    enabled: Boolean,
    canDelete: Boolean,
    canUndo: Boolean,
    onDelete: () -> Unit,
    onUndo: () -> Unit,
    onInfo: () -> Unit,
    onKeep: () -> Unit,
) {
    val colors = CleoraThemeColors.current
    val neutral = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = Spacing.xs, bottom = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xl, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundAction(
            icon = R.drawable.ic_delete,
            label = stringResource(R.string.swipe_action_delete),
            color = colors.delete,
            size = 72.dp,
            enabled = enabled && canDelete,
            onClick = onDelete,
            emphasis = { if (motion.x < 0f) motion.progress(deck.threshold) else 0f },
        )
        RoundAction(R.drawable.ic_undo, stringResource(R.string.swipe_action_undo), neutral, 56.dp, canUndo, onUndo)
        RoundAction(R.drawable.ic_info, stringResource(R.string.swipe_action_info), neutral, 56.dp, enabled, onInfo)
        RoundAction(
            icon = R.drawable.ic_favorite_fill,
            label = stringResource(R.string.action_keep),
            color = colors.keep,
            size = 72.dp,
            enabled = enabled,
            onClick = onKeep,
            emphasis = { if (motion.x > 0f) motion.progress(deck.threshold) else 0f },
        )
    }
}

/** Round action button; [emphasis] (0..1, read while drawing) grows and fills it while a card is dragged its way. */
@Composable
private fun RoundAction(
    @DrawableRes icon: Int,
    label: String,
    color: Color,
    size: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
    emphasis: () -> Float = { 0f },
) {
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                val scale = 1f + 0.12f * emphasis()
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .drawBehind {
                val stroke = 1.5.dp.toPx()
                drawCircle(color, alpha = 0.14f + 0.36f * emphasis())
                drawCircle(color, radius = (this.size.minDimension - stroke) / 2f, alpha = 0.45f, style = Stroke(stroke))
            }
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(size * 0.42f))
    }
}

@Composable
private fun SessionSummaryCard(summary: SwipeSessionSummary?, videos: Boolean, onReview: () -> Unit, onDone: () -> Unit) {
    val colors = CleoraThemeColors.current
    val reviewed = summary?.reviewedCount ?: 0
    val marked = summary?.markedCount ?: 0
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight),
            verticalArrangement = Arrangement.Center,
        ) {
            CleoraCard(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainer,
                padding = PaddingValues(Spacing.xxl),
            ) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconBadge(R.drawable.ic_task_alt, colors.success, size = 64.dp, iconSize = 32.dp)
                    Spacer(Modifier.height(Spacing.lg))
                    Text(stringResource(R.string.swipe_done_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        pluralStringResource(
                            if (videos) R.plurals.swipe_done_body_videos else R.plurals.swipe_done_body_photos,
                            reviewed,
                            formatCount(reviewed),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Spacing.xl))
                    Row(Modifier.fillMaxWidth()) {
                        SummaryStat(formatCount(reviewed), stringResource(R.string.swipe_label_reviewed), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                        SummaryStat(formatCount(summary?.keptCount ?: 0), stringResource(R.string.swipe_label_kept), colors.keep, Modifier.weight(1f))
                        SummaryStat(formatCount(marked), stringResource(R.string.swipe_label_marked), colors.delete, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(Spacing.lg))
                    SurfaceDivider()
                    Spacer(Modifier.height(Spacing.lg))
                    Text(
                        stringResource(R.string.swipe_label_savings),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        formatBytes(summary?.markedBytes ?: 0L),
                        style = MaterialTheme.typography.displaySmall.tabular(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(Spacing.xl))
                    if (marked > 0) {
                        PrimaryButton(
                            text = pluralStringResource(R.plurals.swipe_done_review, marked, formatCount(marked)),
                            onClick = onReview,
                            modifier = Modifier.fillMaxWidth(),
                            icon = R.drawable.ic_checklist,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                    } else {
                        Text(
                            stringResource(R.string.swipe_done_nothing_marked),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.md))
                    }
                    TonalButton(
                        text = stringResource(R.string.action_done),
                        onClick = onDone,
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_done_all,
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge.tabular(), color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** Details of the card on top, with a shortcut to the full-screen viewer. */
@Composable
private fun SwipeInfoSheet(item: MediaItem, onOpenFullScreen: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.xxl)
                .padding(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(item.displayName, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            DetailLine(R.string.info_size, formatBytes(item.sizeBytes))
            formatResolution(item.width, item.height).takeIf { it.isNotEmpty() }?.let { DetailLine(R.string.info_resolution, it) }
            if (item.kind != MediaKind.IMAGE && item.durationMillis > 0) DetailLine(R.string.info_duration, formatDuration(item.durationMillis))
            DetailLine(R.string.info_captured, formatDateTime(item.captureTimeMillis))
            DetailLine(R.string.info_folder, item.folder.ifEmpty { "/" })
            item.mimeType?.let { DetailLine(R.string.info_type, it) }
            Spacer(Modifier.height(Spacing.xs))
            PrimaryButton(
                text = stringResource(R.string.swipe_open_full_screen),
                onClick = onOpenFullScreen,
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_fullscreen,
            )
        }
    }
}

@Composable
private fun DetailLine(label: Int, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
