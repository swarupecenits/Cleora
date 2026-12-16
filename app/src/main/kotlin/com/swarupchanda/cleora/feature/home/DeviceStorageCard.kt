package com.swarupchanda.cleora.feature.home

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.repository.StorageOverview
import com.swarupchanda.cleora.domain.model.CategoryUsage
import com.swarupchanda.cleora.domain.model.StorageCategory
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.color
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.label
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private val RiseEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private const val LEGEND_ITEMS = 6

/** One layer of the phone's fill, as a fraction of total capacity. */
private class FillBand(val fraction: Float, val color: Color, val striped: Boolean)

/** Colors of the phone illustration; derived from the theme so it reads as one object in light and dark. */
private class PhoneColors(
    val body: Color,
    val bodyEdge: Color,
    val buttons: Color,
    val screen: Color,
    val island: Color,
    val stripe: Color,
    val glare: Color,
)

@Composable
private fun phoneColors(): PhoneColors = if (CleoraThemeColors.current.isDark) {
    PhoneColors(
        body = Color(0xFF262C38),
        bodyEdge = Color.White.copy(alpha = 0.10f),
        buttons = Color(0xFF353C4C),
        screen = Color(0xFF0C0F15),
        island = Color.Black,
        stripe = Color.White.copy(alpha = 0.07f),
        glare = Color.White.copy(alpha = 0.05f),
    )
} else {
    PhoneColors(
        body = Color(0xFFDCE1EA),
        bodyEdge = Color.White.copy(alpha = 0.9f),
        buttons = Color(0xFFC8CEDA),
        screen = Color(0xFFF4F6FB),
        island = Color(0xFF1C2029),
        stripe = Color.White.copy(alpha = 0.5f),
        glare = Color.White.copy(alpha = 0.45f),
    )
}

/**
 * Home hero: the phone drawn as a container filled from the bottom with what occupies it, next to the headline
 * numbers and a legend of the largest categories.
 */
@Composable
internal fun DeviceStorageCard(overview: StorageOverview?, modifier: Modifier = Modifier) {
    val volume = overview?.volume?.takeIf { it.totalBytes > 0 }
    val usages = overview?.categories.orEmpty().filter { it.bytes > 0 }

    // The fill rises once when Home first shows real numbers, not on every return to the tab.
    var risen by rememberSaveable { mutableStateOf(false) }
    val rise = remember { Animatable(if (risen) 1f else 0f) }
    LaunchedEffect(volume != null) {
        if (volume != null && !risen) {
            risen = true
            rise.animateTo(1f, tween(1100, easing = RiseEasing))
        }
    }

    val bands = if (volume == null) {
        emptyList()
    } else {
        // System at the base, then the largest categories, so the stack reads as stable.
        usages.sortedWith(compareBy<CategoryUsage> { it.category != StorageCategory.SYSTEM }.thenByDescending { it.bytes })
            .map { FillBand((it.bytes.toDouble() / volume.totalBytes).toFloat(), it.category.color(), it.category == StorageCategory.SYSTEM) }
    }
    val percent = volume?.let { (it.usedFraction * 100).roundToInt() } ?: 0

    CleoraCard(modifier.fillMaxWidth()) {
        DeviceHeader(totalBytes = volume?.totalBytes)
        Spacer(Modifier.height(Spacing.xl))
        val description = volume?.let {
            stringResource(R.string.home_device_a11y, "$percent%", formatBytes(it.totalBytes), formatBytes(it.freeBytes))
        }.orEmpty()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        ) {
            PhoneStorageGraphic(
                bands = bands,
                progress = { rise.value },
                modifier = Modifier.size(width = 92.dp, height = 188.dp),
            )
            Spacer(Modifier.width(Spacing.xxl))
            Column(Modifier.weight(1f)) {
                if (volume == null) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                } else {
                    PercentHeadline(percent = percent, progress = { rise.value })
                    Text(
                        stringResource(R.string.home_storage_used),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Spacing.xl))
                    VolumeLine(
                        swatch = { UsedSwatch() },
                        label = stringResource(R.string.home_used),
                        value = formatBytes(volume.usedBytes),
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    VolumeLine(
                        swatch = { FreeSwatch() },
                        label = stringResource(R.string.home_available),
                        value = formatBytes(volume.freeBytes),
                        valueColor = CleoraThemeColors.current.success,
                    )
                }
            }
        }
        if (volume != null && usages.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.xl))
            StorageLegend(usages.sortedByDescending { it.bytes }.take(LEGEND_ITEMS))
        }
    }
}

@Composable
private fun DeviceHeader(totalBytes: Long?) {
    val name = rememberDeviceName()
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(R.drawable.ic_smartphone, MaterialTheme.colorScheme.primary, size = 40.dp, iconSize = 20.dp)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (totalBytes != null) stringResource(R.string.home_device_subtitle, formatBytes(totalBytes)) else stringResource(R.string.home_device_subtitle_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PercentHeadline(percent: Int, progress: () -> Float) {
    // Counts up with the fill; reading the progress here keeps the per-frame recomposition inside this text.
    val shown = (percent * progress()).roundToInt()
    Text(
        buildAnnotatedString {
            append(shown.toString())
            withStyle(SpanStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold)) { append("%") }
        },
        style = MaterialTheme.typography.displayMedium.tabular(),
        maxLines = 1,
    )
}

@Composable
private fun VolumeLine(swatch: @Composable () -> Unit, label: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        swatch()
        Spacer(Modifier.width(Spacing.sm))
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(value, style = MaterialTheme.typography.titleSmall.tabular(), color = valueColor, maxLines = 1)
    }
}

@Composable
private fun UsedSwatch() {
    val colors = CleoraThemeColors.current
    Box(
        Modifier
            .size(10.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Brush.verticalGradient(listOf(colors.images, colors.videos, colors.apps))),
    )
}

@Composable
private fun FreeSwatch() {
    val phone = phoneColors()
    Box(
        Modifier
            .size(10.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(phone.screen)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp)),
    )
}

@Composable
private fun StorageLegend(items: List<CategoryUsage>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                row.forEach { usage -> LegendItem(usage, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LegendItem(usage: CategoryUsage, modifier: Modifier = Modifier) {
    Row(modifier) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(8.dp)
                .clip(RoundedCornerShape(2.5.dp))
                .background(usage.category.color()),
        )
        Spacer(Modifier.width(Spacing.sm))
        Column {
            Text(
                usage.category.label(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(formatBytes(usage.bytes), style = MaterialTheme.typography.titleSmall.tabular(), maxLines = 1)
        }
    }
}

@Composable
private fun PhoneStorageGraphic(bands: List<FillBand>, progress: () -> Float, modifier: Modifier = Modifier) {
    val colors = phoneColors()
    Canvas(modifier) {
        val button = 2.5.dp.toPx()
        val body = Rect(button, 0f, size.width - button, size.height)
        val bodyRadius = body.width * 0.24f

        // Power key on the right, volume keys on the left.
        drawRoundRect(colors.buttons, Offset(size.width - button * 1.6f, size.height * 0.21f), Size(button * 1.6f, size.height * 0.13f), CornerRadius(button))
        drawRoundRect(colors.buttons, Offset(0f, size.height * 0.17f), Size(button * 1.6f, size.height * 0.08f), CornerRadius(button))
        drawRoundRect(colors.buttons, Offset(0f, size.height * 0.28f), Size(button * 1.6f, size.height * 0.08f), CornerRadius(button))

        drawRoundRect(colors.body, body.topLeft, body.size, CornerRadius(bodyRadius))
        val edge = 1.dp.toPx()
        drawRoundRect(
            color = colors.bodyEdge,
            topLeft = body.topLeft + Offset(edge / 2, edge / 2),
            size = Size(body.width - edge, body.height - edge),
            cornerRadius = CornerRadius(bodyRadius - edge / 2),
            style = Stroke(edge),
        )

        val bezel = 4.dp.toPx()
        val screen = body.deflate(bezel)
        val screenRadius = bodyRadius - bezel
        val screenPath = Path().apply { addRoundRect(RoundRect(screen, CornerRadius(screenRadius))) }
        clipPath(screenPath) {
            drawRect(colors.screen, screen.topLeft, screen.size)
            drawFill(bands, screen, progress().coerceIn(0f, 1f), colors)
            drawGlare(screen, colors.glare)
        }
        val islandWidth = screen.width * 0.3f
        val islandHeight = 6.dp.toPx()
        drawRoundRect(
            color = colors.island,
            topLeft = Offset(screen.center.x - islandWidth / 2, screen.top + 6.dp.toPx()),
            size = Size(islandWidth, islandHeight),
            cornerRadius = CornerRadius(islandHeight / 2),
        )
    }
}

private fun DrawScope.drawFill(bands: List<FillBand>, screen: Rect, progress: Float, colors: PhoneColors) {
    if (bands.isEmpty() || progress <= 0f) return
    val gap = 1.5.dp.toPx()
    val minHeight = 2.5.dp.toPx()
    var bottom = screen.bottom
    bands.forEachIndexed { index, band ->
        val height = max(band.fraction.coerceIn(0f, 1f) * screen.height, minHeight) * progress
        val top = (bottom - height).coerceAtLeast(screen.top)
        // Every band but the lowest leaves a hairline gap below it.
        val drawBottom = if (index == 0) bottom else bottom - gap
        if (drawBottom > top) {
            drawRect(band.color, Offset(screen.left, top), Size(screen.width, drawBottom - top))
            if (band.striped) drawStripes(Rect(screen.left, top, screen.right, drawBottom), colors.stripe)
        }
        bottom = top
    }
    // A soft highlight along the surface of the fill.
    drawRect(Color.White.copy(alpha = 0.35f), Offset(screen.left, bottom), Size(screen.width, 1.5.dp.toPx()))
}

private fun DrawScope.drawStripes(area: Rect, color: Color) {
    val step = 6.dp.toPx()
    val width = 2.dp.toPx()
    clipRect(area.left, area.top, area.right, area.bottom) {
        var x = area.left - area.height
        while (x < area.right) {
            drawLine(color, Offset(x, area.bottom), Offset(x + area.height, area.top), strokeWidth = width)
            x += step
        }
    }
}

private fun DrawScope.drawGlare(screen: Rect, color: Color) {
    val glare = Path().apply {
        moveTo(screen.left, screen.top + screen.height * 0.22f)
        lineTo(screen.left + screen.width * 0.5f, screen.top)
        lineTo(screen.left + screen.width * 0.9f, screen.top)
        lineTo(screen.left, screen.top + screen.height * 0.42f)
        close()
    }
    drawPath(
        glare,
        Brush.linearGradient(
            listOf(color, Color.Transparent),
            start = Offset(screen.left, screen.top),
            end = Offset(screen.left + screen.width * 0.7f, screen.top + screen.height * 0.35f),
        ),
    )
}

@Composable
private fun rememberDeviceName(): String {
    val context = LocalContext.current
    val fallback = stringResource(R.string.home_device_fallback)
    return remember(context, fallback) { deviceName(context) ?: fallback }
}

/** The name the user sees in Settings (e.g. "Galaxy S24"), else manufacturer and model when they read naturally. */
private fun deviceName(context: Context): String? {
    val userFacing = runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.trim()
    val maker = Build.MANUFACTURER.orEmpty().trim().replaceFirstChar { it.titlecase(Locale.ROOT) }
    val model = Build.MODEL.orEmpty().trim()
    val fromBuild = when {
        model.isEmpty() || model.looksLikeBuildCode() -> null
        maker.isEmpty() || model.startsWith(maker, ignoreCase = true) -> model
        else -> "$maker $model"
    }
    return userFacing?.takeIf { it.isNotEmpty() && !it.looksLikeBuildCode() } ?: fromBuild
}

/** Codes such as "SM-S918B" or "sdk_gphone64_x86_64" read badly as a device name. */
private fun String.looksLikeBuildCode(): Boolean = '_' in this || BuildCode.matches(this)

private val BuildCode = Regex("^[A-Z]{1,4}-[A-Z0-9]{3,}$")
