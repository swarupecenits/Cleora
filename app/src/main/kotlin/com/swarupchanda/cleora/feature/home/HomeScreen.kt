package com.swarupchanda.cleora.feature.home

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.permission.MediaAccess
import com.swarupchanda.cleora.data.repository.StorageOverview
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.model.Availability
import com.swarupchanda.cleora.domain.model.CategoryUsage
import com.swarupchanda.cleora.domain.model.HealthLevel
import com.swarupchanda.cleora.domain.model.HealthSignal
import com.swarupchanda.cleora.domain.model.HealthSignalType
import com.swarupchanda.cleora.domain.model.ScanPhase
import com.swarupchanda.cleora.domain.model.ScanProgress
import com.swarupchanda.cleora.domain.model.ScanState
import com.swarupchanda.cleora.domain.model.StorageCategory
import com.swarupchanda.cleora.domain.model.StorageSnapshot
import com.swarupchanda.cleora.feature.clean.CleanDestination
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraProgressBar
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.Pill
import com.swarupchanda.cleora.ui.components.PrimaryButton
import com.swarupchanda.cleora.ui.components.RingSegment
import com.swarupchanda.cleora.ui.components.SectionHeader
import com.swarupchanda.cleora.ui.components.SegmentedBar
import com.swarupchanda.cleora.ui.components.Sparkline
import com.swarupchanda.cleora.ui.components.StorageRing
import com.swarupchanda.cleora.ui.components.SurfaceDivider
import com.swarupchanda.cleora.ui.components.TonalButton
import com.swarupchanda.cleora.ui.components.color
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDate
import com.swarupchanda.cleora.ui.components.formatRelative
import com.swarupchanda.cleora.ui.components.icon
import com.swarupchanda.cleora.ui.components.label
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    onOpenClean: (CleanDestination) -> Unit,
    onOpenSwipe: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenHistory: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val scan by viewModel.scanState.collectAsStateWithLifecycle()
    val trigger by viewModel.scanTrigger.collectAsStateWithLifecycle()
    val access by viewModel.access.collectAsStateWithLifecycle()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::onPermissionResult)
    val context = LocalContext.current
    val manualScanRunning = scan is ScanState.Running && trigger == ScanTrigger.MANUAL
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = topInset + Spacing.md, bottom = Spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        item(key = "header") {
            HomeHeader(
                lastScan = overview?.lastScanMillis,
                updating = scan is ScanState.Running && trigger == ScanTrigger.AUTO,
            )
        }
        item(key = "hero") { StorageHeroCard(overview) }
        item(key = "scan") {
            ScanSection(
                scan = scan,
                trigger = trigger,
                access = access,
                hasScanned = overview?.lastScanMillis != null,
                onScan = viewModel::startScan,
                onCancel = viewModel::cancelScan,
                onDismiss = viewModel::dismissScanResult,
                onGrant = permission::request,
            )
        }
        if (access.hasAnyVisualMedia) {
            item(key = "quick") {
                QuickCleanCard(
                    recoverable = overview?.recoverableBytes ?: 0L,
                    ready = overview?.recommendations != null,
                    scanning = manualScanRunning,
                    onQuickClean = { onOpenClean(CleanDestination.SMART_CLEANUP) },
                    onScan = viewModel::startScan,
                )
            }
        }
        overview?.let { o ->
            item(key = "health") {
                HealthCard(
                    overview = o,
                    onSignal = { type ->
                        when (type) {
                            HealthSignalType.DUPLICATES -> onOpenClean(CleanDestination.DUPLICATES)
                            HealthSignalType.OLD_SCREENSHOTS -> onOpenClean(CleanDestination.SCREENSHOTS)
                            HealthSignalType.MESSAGING_JUNK -> onOpenClean(CleanDestination.MESSAGING)
                            HealthSignalType.LARGE_VIDEOS -> onOpenClean(CleanDestination.LARGE_VIDEOS)
                            HealthSignalType.LOW_FREE_SPACE -> onOpenClean(CleanDestination.SMART_CLEANUP)
                            HealthSignalType.STALE_SCAN, HealthSignalType.NO_SCAN_YET -> viewModel.startScan()
                        }
                    },
                )
            }
        }
        item(key = "swipe") { SwipeShortcutCard(onOpenSwipe) }
        overview?.let { o ->
            item(key = "categories") {
                CategoriesCard(
                    overview = o,
                    onCategory = { usage ->
                        when {
                            usage.category == StorageCategory.APPS && usage.availability == Availability.NEEDS_ACCESS ->
                                context.startActivity(AccessRepository.usageAccessIntent(context))
                            usage.availability == Availability.NEEDS_ACCESS && usage.category in setOf(StorageCategory.IMAGES, StorageCategory.VIDEOS, StorageCategory.AUDIO) ->
                                permission.request()
                            usage.availability == Availability.NEEDS_ACCESS -> onOpenFiles()
                            usage.category == StorageCategory.IMAGES -> onOpenClean(CleanDestination.LARGE_IMAGES)
                            usage.category == StorageCategory.VIDEOS -> onOpenClean(CleanDestination.LARGE_VIDEOS)
                            usage.category in setOf(StorageCategory.AUDIO, StorageCategory.DOCUMENTS, StorageCategory.DOWNLOADS, StorageCategory.OTHER) ->
                                onOpenClean(CleanDestination.LARGE_FILES)
                        }
                    },
                )
            }
            if (o.trend.size >= 2) item(key = "trend") { TrendCard(o.trend) }
            item(key = "footer") { FooterStats(o, onOpenHistory) }
        }
    }
}

@Composable
private fun HomeHeader(lastScan: Long?, updating: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_cleora_mark), contentDescription = null, modifier = Modifier.size(36.dp))
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.14.em),
                modifier = Modifier.semantics { heading() },
            )
            Text(
                when {
                    updating -> stringResource(R.string.home_subtitle_updating)
                    lastScan != null -> stringResource(R.string.home_subtitle_last_scan, formatRelative(lastScan))
                    else -> stringResource(R.string.app_tagline)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (updating) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun StorageHeroCard(overview: StorageOverview?) {
    CleoraCard(modifier = Modifier.fillMaxWidth()) {
        val volume = overview?.volume
        if (overview == null || volume == null) {
            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 3.dp)
            }
            return@CleoraCard
        }
        val segments = overview.categories
            .filter { it.bytes > 0 }
            .map { RingSegment((it.bytes.toDouble() / volume.totalBytes).toFloat(), it.category.color()) }
        val percent = (volume.usedFraction * 100).roundToInt()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 320.dp
            val ring: @Composable (Modifier) -> Unit = { m ->
                StorageRing(segments = segments, modifier = m) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$percent%", style = MaterialTheme.typography.headlineMedium.tabular())
                        Text(
                            stringResource(R.string.home_used_percent),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (wide) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ring(Modifier.size(156.dp))
                    Spacer(Modifier.width(Spacing.xxl))
                    VolumeStats(volume.usedBytes, volume.freeBytes, volume.totalBytes, Modifier.weight(1f))
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    ring(Modifier.size(172.dp))
                    Spacer(Modifier.height(Spacing.xl))
                    VolumeStats(volume.usedBytes, volume.freeBytes, volume.totalBytes, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun VolumeStats(used: Long, free: Long, total: Long, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(stringResource(R.string.home_used), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatBytes(used), style = MaterialTheme.typography.headlineMedium.tabular())
        Text(
            stringResource(R.string.home_of_total, formatBytes(total)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.md))
        SurfaceDivider()
        Spacer(Modifier.height(Spacing.md))
        Text(stringResource(R.string.home_available), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatBytes(free), style = MaterialTheme.typography.titleLarge.tabular(), color = CleoraThemeColors.current.success)
    }
}

@Composable
private fun ScanSection(
    scan: ScanState,
    trigger: ScanTrigger,
    access: AccessState,
    hasScanned: Boolean,
    onScan: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onGrant: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        val noMedia = !access.hasAnyVisualMedia && access.audio == MediaAccess.NONE
        when {
            noMedia -> PermissionCard(onGrant)
            scan is ScanState.Running && trigger == ScanTrigger.MANUAL -> ScanProgressCard(scan.progress, onCancel)
            scan is ScanState.Finished && scan.result.cancelled ->
                InfoBanner(text = stringResource(R.string.scan_cancelled), tone = BannerTone.WARNING, icon = R.drawable.ic_info, actionLabel = stringResource(R.string.action_ok), onAction = onDismiss)
            scan is ScanState.Finished && trigger == ScanTrigger.MANUAL -> InfoBanner(
                title = stringResource(R.string.scan_done_title),
                text = stringResource(
                    R.string.scan_done_body,
                    formatBytes(scan.result.recoverableBytes),
                    formatCount(scan.result.duplicateGroups),
                    formatCount(scan.result.similarGroups),
                ),
                tone = BannerTone.SUCCESS,
                icon = R.drawable.ic_task_alt,
                actionLabel = stringResource(R.string.action_ok),
                onAction = onDismiss,
            )
            scan is ScanState.Failed -> InfoBanner(
                text = stringResource(R.string.scan_failed, scan.message),
                tone = BannerTone.DANGER,
                icon = R.drawable.ic_error,
                actionLabel = stringResource(R.string.action_retry),
                onAction = onScan,
            )
            !hasScanned && scan !is ScanState.Running -> FirstScanCard(onScan)
        }
        if (access.visualPartial) {
            InfoBanner(
                title = stringResource(R.string.home_partial_title),
                text = stringResource(R.string.home_partial_body),
                icon = R.drawable.ic_lock,
                actionLabel = stringResource(R.string.home_partial_action),
                onAction = onGrant,
            )
        }
    }
}

@Composable
private fun PermissionCard(onGrant: () -> Unit) {
    CleoraCard(Modifier.fillMaxWidth()) {
        IconBadge(R.drawable.ic_shield, MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(Spacing.md))
        Text(stringResource(R.string.home_permission_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(Spacing.xs))
        Text(
            stringResource(R.string.home_permission_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(stringResource(R.string.action_grant_access), onGrant, Modifier.fillMaxWidth(), icon = R.drawable.ic_lock)
    }
}

@Composable
private fun FirstScanCard(onScan: () -> Unit) {
    CleoraCard(Modifier.fillMaxWidth()) {
        IconBadge(R.drawable.ic_radar, MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(Spacing.md))
        Text(stringResource(R.string.home_first_scan_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(Spacing.xs))
        Text(
            stringResource(R.string.home_first_scan_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(stringResource(R.string.action_scan), onScan, Modifier.fillMaxWidth(), icon = R.drawable.ic_radar)
    }
}

@Composable
fun scanPhaseLabel(phase: ScanPhase): String = stringResource(
    when (phase) {
        ScanPhase.PREPARING -> R.string.scan_phase_preparing
        ScanPhase.MEDIA -> R.string.scan_phase_media
        ScanPhase.FILES -> R.string.scan_phase_files
        ScanPhase.DUPLICATES -> R.string.scan_phase_duplicates
        ScanPhase.SIMILAR -> R.string.scan_phase_similar
        ScanPhase.SUMMARY -> R.string.scan_phase_summary
    },
)

@Composable
private fun ScanProgressCard(progress: ScanProgress, onCancel: () -> Unit) {
    CleoraCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_radar, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(scanPhaseLabel(progress.phase), style = MaterialTheme.typography.titleMedium)
                val detail = when {
                    progress.total > 0 -> stringResource(R.string.scan_progress_counts, formatCount(progress.processed), formatCount(progress.total))
                    progress.phase == ScanPhase.FILES && progress.processed > 0 ->
                        pluralStringResource(R.plurals.scan_progress_files, progress.processed, formatCount(progress.processed))
                    else -> null
                }
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodySmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("${(progress.overallFraction * 100).roundToInt()}%", style = MaterialTheme.typography.titleMedium.tabular())
        }
        Spacer(Modifier.height(Spacing.md))
        CleoraProgressBar(progress.overallFraction)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel_scan)) }
        }
    }
}

@Composable
private fun QuickCleanCard(recoverable: Long, ready: Boolean, scanning: Boolean, onQuickClean: () -> Unit, onScan: () -> Unit) {
    CleoraCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.home_ready_to_free), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ready && recoverable > 0) {
            Text(formatBytes(recoverable), style = MaterialTheme.typography.displaySmall.tabular(), color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.home_ready_to_free_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(
                if (ready) stringResource(R.string.home_nothing_to_free) else "—",
                style = MaterialTheme.typography.titleLarge,
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            PrimaryButton(
                text = stringResource(R.string.home_quick_clean),
                onClick = onQuickClean,
                icon = R.drawable.ic_auto_awesome,
                enabled = ready && recoverable > 0,
                modifier = Modifier.weight(1f),
            )
            TonalButton(
                text = stringResource(R.string.home_scan),
                onClick = onScan,
                icon = R.drawable.ic_radar,
                enabled = !scanning,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HealthCard(overview: StorageOverview, onSignal: (HealthSignalType) -> Unit) {
    val colors = CleoraThemeColors.current
    val health = overview.health
    val tint = when (health.level) {
        HealthLevel.EXCELLENT -> colors.success
        HealthLevel.GOOD -> MaterialTheme.colorScheme.primary
        HealthLevel.FAIR -> colors.warning
        HealthLevel.CRITICAL -> colors.danger
    }
    CleoraCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StorageRing(
                segments = listOf(RingSegment(health.score / 100f, tint)),
                strokeWidth = 7.dp,
                modifier = Modifier.size(60.dp),
            ) {
                Text("${health.score}", style = MaterialTheme.typography.titleMedium.tabular())
            }
            Spacer(Modifier.width(Spacing.lg))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_health), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(
                        when (health.level) {
                            HealthLevel.EXCELLENT -> R.string.health_excellent
                            HealthLevel.GOOD -> R.string.health_good
                            HealthLevel.FAIR -> R.string.health_fair
                            HealthLevel.CRITICAL -> R.string.health_critical
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = tint,
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))
        val signals = health.signals.take(4)
        if (signals.isEmpty()) {
            Text(stringResource(R.string.signal_all_good), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        signals.forEach { signal ->
            SignalRow(signal, onClick = { onSignal(signal.type) })
        }
    }
}

@Composable
private fun SignalRow(signal: HealthSignal, onClick: () -> Unit) {
    val colors = CleoraThemeColors.current
    val (icon, tint) = when (signal.type) {
        HealthSignalType.LOW_FREE_SPACE -> R.drawable.ic_warning to colors.danger
        HealthSignalType.DUPLICATES -> R.drawable.ic_content_copy to colors.images
        HealthSignalType.OLD_SCREENSHOTS -> R.drawable.ic_screenshot_monitor to colors.downloads
        HealthSignalType.MESSAGING_JUNK -> R.drawable.ic_forum to colors.apps
        HealthSignalType.LARGE_VIDEOS -> R.drawable.ic_movie to colors.videos
        HealthSignalType.STALE_SCAN -> R.drawable.ic_history to colors.warning
        HealthSignalType.NO_SCAN_YET -> R.drawable.ic_radar to MaterialTheme.colorScheme.primary
    }
    val text = when (signal.type) {
        HealthSignalType.LOW_FREE_SPACE -> stringResource(R.string.signal_low_space, formatBytes(signal.bytes))
        HealthSignalType.DUPLICATES -> pluralStringResource(R.plurals.signal_duplicates, signal.count, formatCount(signal.count), formatBytes(signal.bytes))
        HealthSignalType.OLD_SCREENSHOTS -> pluralStringResource(R.plurals.signal_old_screenshots, signal.count, formatCount(signal.count), formatBytes(signal.bytes))
        HealthSignalType.MESSAGING_JUNK -> stringResource(R.string.signal_messaging, formatBytes(signal.bytes))
        HealthSignalType.LARGE_VIDEOS -> pluralStringResource(R.plurals.signal_large_videos, signal.count, formatCount(signal.count), formatBytes(signal.bytes))
        HealthSignalType.STALE_SCAN -> stringResource(R.string.signal_stale_scan)
        HealthSignalType.NO_SCAN_YET -> stringResource(R.string.signal_no_scan)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, tint, size = 36.dp, iconSize = 18.dp)
        Spacer(Modifier.width(Spacing.md))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SwipeShortcutCard(onOpenSwipe: () -> Unit) {
    CleoraCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpenSwipe,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_swipe), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(Modifier.width(Spacing.lg))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_swipe_title), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    stringResource(R.string.home_swipe_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(stringResource(R.string.home_swipe_action), onOpenSwipe, Modifier.fillMaxWidth(), icon = R.drawable.ic_swipe_left)
    }
}

@Composable
private fun CategoriesCard(overview: StorageOverview, onCategory: (CategoryUsage) -> Unit) {
    val total = overview.volume?.totalBytes?.takeIf { it > 0 } ?: overview.categories.sumOf { it.bytes }.coerceAtLeast(1)
    CleoraCard(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = Spacing.xl)) {
        SectionHeader(
            title = stringResource(R.string.home_breakdown),
            subtitle = stringResource(R.string.home_breakdown_hint),
            modifier = Modifier.padding(horizontal = Spacing.xl),
        )
        Spacer(Modifier.height(Spacing.md))
        SegmentedBar(
            segments = overview.categories.map { RingSegment((it.bytes.toDouble() / total).toFloat(), it.category.color()) },
            modifier = Modifier.padding(horizontal = Spacing.xl),
        )
        Spacer(Modifier.height(Spacing.sm))
        overview.categories.forEach { usage ->
            CategoryRow(usage, total, onClick = { onCategory(usage) })
        }
    }
}

@Composable
private fun CategoryRow(usage: CategoryUsage, total: Long, onClick: () -> Unit) {
    val clickable = usage.category != StorageCategory.SYSTEM
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.xl, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(usage.category.icon, usage.category.color(), size = 40.dp, iconSize = 20.dp)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(usage.category.label(), style = MaterialTheme.typography.titleSmall)
            val note = when (usage.availability) {
                Availability.NEEDS_ACCESS -> stringResource(R.string.availability_needs_access)
                Availability.PARTIAL -> stringResource(R.string.availability_partial)
                Availability.ESTIMATED -> stringResource(R.string.availability_estimated)
                Availability.MEASURED -> usage.itemCount?.let { pluralStringResource(R.plurals.item_count, it, formatCount(it)) }
            }
            if (note != null) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (usage.availability == Availability.NEEDS_ACCESS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (usage.availability == Availability.NEEDS_ACCESS) {
            Pill(stringResource(R.string.action_allow), container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer)
        } else {
            Column(horizontalAlignment = Alignment.End) {
                Text(formatBytes(usage.bytes), style = MaterialTheme.typography.titleSmall.tabular())
                val pct = usage.bytes.toDouble() / total * 100
                Text(
                    if (pct in 0.0..0.95 && usage.bytes > 0) "<1%" else "${pct.roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TrendCard(trend: List<StorageSnapshot>) {
    val first = trend.first()
    val last = trend.last()
    val delta = last.usedBytes - first.usedBytes
    CleoraCard(Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.home_trend),
            subtitle = when {
                abs(delta) < 50_000_000L -> stringResource(R.string.home_trend_flat, formatDate(first.timestampMillis))
                delta > 0 -> stringResource(R.string.home_trend_up, formatBytes(delta), formatDate(first.timestampMillis))
                else -> stringResource(R.string.home_trend_down, formatBytes(-delta), formatDate(first.timestampMillis))
            },
        )
        Spacer(Modifier.height(Spacing.md))
        Sparkline(
            values = trend.takeLast(60).map { (it.usedBytes / 1_000_000L).toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            color = if (delta > 0) CleoraThemeColors.current.warning else CleoraThemeColors.current.success,
        )
    }
}

@Composable
private fun FooterStats(overview: StorageOverview, onOpenHistory: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val parts = buildList {
            add(pluralStringResource(R.plurals.home_indexed, overview.indexedCount, formatCount(overview.indexedCount)))
            if (overview.totalFreedBytes > 0) add(stringResource(R.string.home_freed_total, formatBytes(overview.totalFreedBytes)))
            if (overview.trashBytes > 0) add(stringResource(R.string.home_in_trash, formatBytes(overview.trashBytes)))
        }
        Text(
            parts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onOpenHistory) {
            Icon(painterResource(R.drawable.ic_history), contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.Unspecified.takeOrElseDefault())
            Spacer(Modifier.width(Spacing.xs))
            Text(stringResource(R.string.home_history))
        }
    }
}

@Composable
private fun Color.takeOrElseDefault(): Color = if (this == Color.Unspecified) MaterialTheme.colorScheme.primary else this
