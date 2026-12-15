package com.swarupchanda.cleora.feature.swipe

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.Pill
import com.swarupchanda.cleora.ui.components.TonalButton
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatDateTime
import com.swarupchanda.cleora.ui.components.formatDuration
import com.swarupchanda.cleora.ui.components.formatResolution
import com.swarupchanda.cleora.ui.image.ThumbRequest
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Motion
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import kotlinx.coroutines.Job
import kotlin.math.abs

/** Share of the deck width a card must travel before release counts as a decision. */
internal const val SWIPE_THRESHOLD = 0.35f

/** Vertical drag follows the finger at this rate, so cards feel anchored to the horizontal axis. */
internal const val VERTICAL_DAMPING = 0.5f

private const val MAX_ROTATION = 12f
private const val ROTATION_PER_WIDTH = 24f
private const val BEHIND_SCALE = 0.94f
private const val VIDEO_THUMB_PX = 1024
private const val MIN_REQUEST_PX = 512
private val CardShape = RoundedCornerShape(28.dp)
private val CardScrim = Color(0x99000000)

/** How far the card below peeks out under the top card. */
internal val BehindPeek = 12.dp

/** Drag offset of the card on top. Every card gets its own, so a new top card always starts centred. */
@Stable
internal class CardMotion(initialX: Float) {
    var x by mutableFloatStateOf(initialX)
    var y by mutableFloatStateOf(0f)

    /** True while the card flies away or slides back in; input is ignored meanwhile. */
    var busy by mutableStateOf(initialX != 0f)
    var job: Job? = null

    /** 0 at rest, 1 once the card is past the decision threshold. */
    fun progress(threshold: Float): Float = if (threshold > 0f) (abs(x) / threshold).coerceIn(0f, 1f) else 0f
}

/** Measured size of the deck, read by gestures and layers without causing recomposition. */
@Stable
internal class DeckSize {
    var width by mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)
    val threshold: Float get() = width * SWIPE_THRESHOLD
}

/** The card on top plus the next one peeking out below it. Only [queue]'s first two items are composed. */
@Composable
internal fun CardDeck(
    queue: List<MediaItem>,
    motion: CardMotion,
    deck: DeckSize,
    failed: Set<Long>,
    requestSize: IntSize,
    isBlocked: () -> Boolean,
    onThreshold: () -> Unit,
    onRelease: (MediaItem, Velocity) -> Unit,
    onCancel: () -> Unit,
    onFailed: (Long) -> Unit,
    onOpen: (MediaItem) -> Unit,
    onSkip: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val top = queue.firstOrNull() ?: return
    val next = queue.getOrNull(1)
    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged {
                deck.width = it.width.toFloat()
                deck.height = it.height.toFloat()
            }
            .swipeGestures(
                motion = motion,
                deck = deck,
                isBlocked = isBlocked,
                onThreshold = onThreshold,
                onRelease = { velocity -> onRelease(top, velocity) },
                onCancel = onCancel,
            ),
    ) {
        listOfNotNull(next, top).forEach { item ->
            key(item.id) {
                SwipeCard(
                    item = item,
                    isTop = item.id == top.id,
                    motion = motion,
                    deck = deck,
                    failed = item.id in failed,
                    requestSize = requestSize,
                    onFailed = { onFailed(item.id) },
                    onOpen = { onOpen(item) },
                    onSkip = { onSkip(item) },
                )
            }
        }
    }
}

/** Horizontal drags move the top card; release decisions are left to [onRelease]. */
private fun Modifier.swipeGestures(
    motion: CardMotion,
    deck: DeckSize,
    isBlocked: () -> Boolean,
    onThreshold: () -> Unit,
    onRelease: (Velocity) -> Unit,
    onCancel: () -> Unit,
): Modifier = pointerInput(motion) {
    val tracker = VelocityTracker()
    var active = false
    var rawX = 0f
    var rawY = 0f
    var pastThreshold = false
    detectDragGestures(
        onDragStart = {
            active = !motion.busy && !isBlocked()
            if (active) {
                motion.job?.cancel()
                tracker.resetTracking()
                rawX = motion.x
                rawY = motion.y / VERTICAL_DAMPING
                pastThreshold = abs(rawX) >= deck.threshold
            }
        },
        onDragEnd = {
            if (active) {
                active = false
                onRelease(tracker.calculateVelocity())
            }
        },
        onDragCancel = {
            if (active) {
                active = false
                onCancel()
            }
        },
        onDrag = { change, delta ->
            if (active) {
                change.consume()
                tracker.addPointerInputChange(change)
                rawX += delta.x
                rawY += delta.y
                motion.x = rawX
                motion.y = rawY * VERTICAL_DAMPING
                val past = abs(rawX) >= deck.threshold
                if (past && !pastThreshold) onThreshold()
                pastThreshold = past
            }
        },
    )
}

@Composable
private fun SwipeCard(
    item: MediaItem,
    isTop: Boolean,
    motion: CardMotion,
    deck: DeckSize,
    failed: Boolean,
    requestSize: IntSize,
    onFailed: () -> Unit,
    onOpen: () -> Unit,
    onSkip: () -> Unit,
) {
    // A card that first appears below the top one fades in instead of popping up.
    val appear = remember { Animatable(if (isTop) 1f else 0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(Motion.SHORT)) }
    val peek = with(LocalDensity.current) { BehindPeek.toPx() }
    val colors = CleoraThemeColors.current
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (isTop) {
                    translationX = motion.x
                    translationY = motion.y
                    rotationZ = (motion.x / size.width.coerceAtLeast(1f) * ROTATION_PER_WIDTH).coerceIn(-MAX_ROTATION, MAX_ROTATION)
                    transformOrigin = TransformOrigin(0.5f, 0.8f)
                } else {
                    // Grows into place while the top card is dragged away.
                    val p = motion.progress(deck.threshold)
                    val scale = BEHIND_SCALE + (1f - BEHIND_SCALE) * p
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    translationY = peek * (1f - p)
                    alpha = appear.value * (0.6f + 0.4f * p)
                }
                shape = CardShape
                clip = true
            }
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, colors.cardBorder, CardShape),
    ) {
        if (failed) {
            UnavailableContent(enabled = isTop, onSkip = onSkip)
        } else {
            val context = LocalContext.current
            val request = remember(item.uri, item.dateModifiedMillis, item.kind, requestSize) { cardRequest(context, item, requestSize) }
            AsyncImage(
                model = request,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                onError = { onFailed() },
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        enabled = isTop,
                        onClickLabel = stringResource(R.string.swipe_open_full_screen),
                        role = Role.Image,
                        onClick = onOpen,
                    ),
            )
            if (item.kind == MediaKind.VIDEO) VideoOverlay(item, enabled = isTop, onPlay = onOpen)
        }
        CardDetails(
            item,
            Modifier
                .align(Alignment.BottomStart)
                .padding(Spacing.md),
        )
        if (isTop) SwipeFeedback(motion, deck)
    }
}

/** Coloured tint and KEEP / DELETE stamp, both proportional to the drag. Drawn without recomposition. */
@Composable
private fun BoxScope.SwipeFeedback(motion: CardMotion, deck: DeckSize) {
    val colors = CleoraThemeColors.current
    Box(
        Modifier
            .matchParentSize()
            .drawBehind {
                val p = motion.progress(deck.threshold)
                if (p > 0f) drawRect(if (motion.x > 0f) colors.keep else colors.delete, alpha = 0.32f * p)
            },
    )
    Stamp(
        text = R.string.swipe_stamp_keep,
        color = colors.keep,
        rotation = -14f,
        visibility = { if (motion.x > 0f) motion.progress(deck.threshold) else 0f },
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(Spacing.xxl),
    )
    Stamp(
        text = R.string.swipe_stamp_delete,
        color = colors.delete,
        rotation = 14f,
        visibility = { if (motion.x < 0f) motion.progress(deck.threshold) else 0f },
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(Spacing.xxl),
    )
}

@Composable
private fun Stamp(@StringRes text: Int, color: Color, rotation: Float, visibility: () -> Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.12.em),
        color = color,
        maxLines = 1,
        modifier = modifier
            .clearAndSetSemantics {}
            .graphicsLayer {
                val v = visibility()
                alpha = v
                rotationZ = rotation
                val scale = 0.85f + 0.15f * v
                scaleX = scale
                scaleY = scale
            }
            .background(Color(0x40000000), shape)
            .border(3.dp, color, shape)
            .padding(horizontal = Spacing.md, vertical = Spacing.xxs),
    )
}

/** Capture time, size, resolution and file name on a small scrim. */
@Composable
private fun CardDetails(item: MediaItem, modifier: Modifier = Modifier) {
    val captured = remember(item.captureTimeMillis) { formatDateTime(item.captureTimeMillis) }
    val meta = remember(item.sizeBytes, item.width, item.height, item.durationMillis, item.kind) {
        listOf(
            formatBytes(item.sizeBytes),
            formatResolution(item.width, item.height),
            if (item.kind == MediaKind.VIDEO && item.durationMillis > 0) formatDuration(item.durationMillis) else "",
        ).filter { it.isNotEmpty() }.joinToString(" · ")
    }
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(CardScrim)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
    ) {
        if (captured.isNotEmpty()) {
            Text(captured, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
        }
        Text(meta, style = MaterialTheme.typography.bodySmall.tabular(), color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        Text(
            item.displayName,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.65f),
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
    }
}

@Composable
private fun BoxScope.VideoOverlay(item: MediaItem, enabled: Boolean, onPlay: () -> Unit) {
    if (item.durationMillis > 0) {
        Pill(
            text = formatDuration(item.durationMillis),
            icon = R.drawable.ic_videocam,
            container = CardScrim,
            content = Color.White,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(Spacing.md),
        )
    }
    Box(
        Modifier
            .align(Alignment.Center)
            .size(72.dp)
            .clip(CircleShape)
            .background(CardScrim)
            .clickable(enabled = enabled, onClickLabel = stringResource(R.string.swipe_play_video), role = Role.Button, onClick = onPlay),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_play_arrow),
            contentDescription = stringResource(R.string.swipe_play_video),
            tint = Color.White,
            modifier = Modifier.size(40.dp),
        )
    }
}

@Composable
private fun UnavailableContent(enabled: Boolean, onSkip: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        IconBadge(R.drawable.ic_visibility_off, MaterialTheme.colorScheme.onSurfaceVariant, size = 64.dp, iconSize = 30.dp)
        Spacer(Modifier.height(Spacing.lg))
        Text(stringResource(R.string.swipe_unavailable_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.xs))
        Text(
            stringResource(R.string.swipe_unavailable_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.xl))
        TonalButton(text = stringResource(R.string.swipe_skip), onClick = onSkip, icon = R.drawable.ic_arrow_forward, enabled = enabled)
    }
}

/** Screen-sized requests for photos (never full resolution) and large MediaStore thumbnails for videos. */
internal fun cardRequest(context: Context, item: MediaItem, size: IntSize): ImageRequest {
    val builder = ImageRequest.Builder(context)
    if (item.kind == MediaKind.VIDEO) {
        builder
            .data(ThumbRequest(item.uri, isVideo = true, version = item.dateModifiedMillis, sizePx = VIDEO_THUMB_PX))
            .size(VIDEO_THUMB_PX, VIDEO_THUMB_PX)
    } else {
        builder
            .data(item.uri)
            .size(size.width.coerceAtLeast(MIN_REQUEST_PX), size.height.coerceAtLeast(MIN_REQUEST_PX))
            .memoryCacheKeyExtra("version", item.dateModifiedMillis.toString())
    }
    return builder
        .scale(Scale.FIT)
        .precision(Precision.INEXACT)
        .build()
}
