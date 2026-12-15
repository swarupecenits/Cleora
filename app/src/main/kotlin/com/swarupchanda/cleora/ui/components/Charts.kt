package com.swarupchanda.cleora.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Motion

data class RingSegment(val fraction: Float, val color: Color)

/** Donut chart of storage use. Segments are fractions of the whole ring; the remainder shows the track. */
@Composable
fun StorageRing(
    segments: List<RingSegment>,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 18.dp,
    gapDegrees: Float = 3f,
    trackColor: Color = CleoraThemeColors.current.chartTrack,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(Motion.LONG + 300, easing = Motion.Emphasized)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = strokeWidth.toPx()
            val diameter = size.minDimension - stroke
            val radius = diameter / 2f
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            drawArc(trackColor, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            val capDegrees = Math.toDegrees((stroke / 2f / radius).toDouble()).toFloat()
            val visible = segments.filter { it.fraction > 0.001f }
            var start = -90f
            for (segment in visible) {
                val sweep = 360f * segment.fraction.coerceIn(0f, 1f) * progress.value
                val gap = if (visible.size > 1) gapDegrees else 0f
                val drawable = sweep - gap - 2 * capDegrees
                if (drawable > 0.5f) {
                    drawArc(
                        color = segment.color,
                        startAngle = start + gap / 2f + capDegrees,
                        sweepAngle = drawable,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                } else if (sweep > gap / 2f) {
                    drawArc(segment.color, start + sweep / 2f, 0.1f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                start += sweep
            }
        }
        content()
    }
}

/** Horizontal stacked bar with small gaps between segments. */
@Composable
fun SegmentedBar(
    segments: List<RingSegment>,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
    trackColor: Color = CleoraThemeColors.current.chartTrack,
) {
    val visible = segments.filter { it.fraction > 0.002f }
    val used = visible.sumOf { it.fraction.toDouble() }.toFloat().coerceIn(0f, 1f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(trackColor),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        visible.forEach { segment ->
            Box(
                Modifier
                    .weight(segment.fraction.coerceAtLeast(0.002f))
                    .fillMaxHeight()
                    .background(segment.color),
            )
        }
        if (used < 0.999f) Box(Modifier.weight(1f - used).fillMaxHeight())
    }
}

/** Determinate progress bar, or indeterminate when [fraction] is null. */
@Composable
fun CleoraProgressBar(
    fraction: Float?,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = CleoraThemeColors.current.chartTrack,
    height: Dp = 8.dp,
) {
    if (fraction == null) {
        LinearProgressIndicator(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .clip(CircleShape),
            color = color,
            trackColor = trackColor,
            strokeCap = StrokeCap.Round,
        )
    } else {
        val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(Motion.MEDIUM), label = "progress")
        Box(
            modifier
                .fillMaxWidth()
                .height(height)
                .clip(CircleShape)
                .background(trackColor),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/** Minimal line chart for the storage trend. */
@Composable
fun Sparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 2.5.dp,
) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val min = values.min()
        val max = values.max()
        val range = (max - min).takeIf { it > 0f } ?: 1f
        val stroke = strokeWidth.toPx()
        val stepX = size.width / (values.size - 1)
        fun y(v: Float) = size.height - stroke - (v - min) / range * (size.height - stroke * 2)
        val line = Path().apply {
            moveTo(0f, y(values.first()))
            values.forEachIndexed { i, v -> if (i > 0) lineTo(i * stepX, y(v)) }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, color.copy(alpha = 0.10f))
        drawPath(line, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, radius = stroke * 1.6f, center = Offset((values.size - 1) * stepX, y(values.last())))
    }
}
