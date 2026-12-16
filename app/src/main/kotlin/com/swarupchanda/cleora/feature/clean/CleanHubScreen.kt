package com.swarupchanda.cleora.feature.clean

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.model.ScanPhase
import com.swarupchanda.cleora.domain.model.ScanProgress
import com.swarupchanda.cleora.domain.model.ScanState
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.CleoraProgressBar
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LocalTabBarInset
import com.swarupchanda.cleora.ui.components.PrimaryButton
import com.swarupchanda.cleora.ui.components.SectionHeader
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular
import kotlin.math.roundToInt

enum class CleanDestination { DUPLICATES, SIMILAR, LARGE_VIDEOS, SCREENSHOTS, LARGE_IMAGES, LARGE_FILES, MESSAGING, SMART_CLEANUP }

/** The Clean tab: Smart Cleanup at the top, then every cleanup category with live numbers. */
@Composable
fun CleanHubScreen(
    onOpen: (CleanDestination) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CleanHubViewModel = hiltViewModel(),
) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val index by viewModel.index.collectAsStateWithLifecycle()
    val scan by viewModel.scanState.collectAsStateWithLifecycle()
    val trigger by viewModel.scanTrigger.collectAsStateWithLifecycle()
    val access by viewModel.access.collectAsStateWithLifecycle()
    val permission = rememberMediaPermissionRequester(onResult = viewModel::onPermissionResult)
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val running = scan as? ScanState.Running
    val manualProgress = running?.progress?.takeIf { trigger == ScanTrigger.MANUAL }
    val showScanPrompt = index?.neverScanned == true && running == null && access.hasAnyVisualMedia
    val colors = CleoraThemeColors.current
    val thresholds = stats.thresholds

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = topInset + Spacing.lg, bottom = Spacing.xxl + LocalTabBarInset.current),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        item(key = "header") { HubHeader(Modifier.padding(bottom = Spacing.xs)) }
        if (!access.hasAnyVisualMedia || access.visualPartial) {
            item(key = "access") { MediaAccessBanner(access, permission::request, Modifier.animateItem()) }
        }
        if (manualProgress != null) {
            item(key = "progress") { ScanProgressLine(manualProgress, onCancel = viewModel::cancelScan, modifier = Modifier.animateItem()) }
        } else if (showScanPrompt) {
            item(key = "scan") {
                InfoBanner(
                    title = stringResource(R.string.clean_hub_scan_title),
                    text = stringResource(R.string.clean_hub_scan_body),
                    icon = R.drawable.ic_radar,
                    actionLabel = stringResource(R.string.action_scan),
                    onAction = viewModel::startScan,
                    modifier = Modifier.animateItem(),
                )
            }
        }
        item(key = "smart") { SmartHeroCard(stats.smart, onOpen = { onOpen(CleanDestination.SMART_CLEANUP) }) }

        item(key = "section_media") {
            SectionHeader(stringResource(R.string.clean_hub_section_media), Modifier.padding(top = Spacing.md))
        }
        item(key = CleanDestination.DUPLICATES.name) {
            CategoryCard(
                icon = R.drawable.ic_content_copy,
                tint = colors.images,
                title = stringResource(R.string.clean_hub_duplicates),
                stat = stats.duplicates?.let { s ->
                    if (s.count == 0) {
                        stringResource(R.string.clean_hub_duplicates_none)
                    } else {
                        pluralStringResource(R.plurals.clean_hub_groups_stat, s.count, formatCount(s.count), formatBytes(s.bytes))
                    }
                },
                onClick = { onOpen(CleanDestination.DUPLICATES) },
            )
        }
        item(key = CleanDestination.SIMILAR.name) {
            CategoryCard(
                icon = R.drawable.ic_burst_mode,
                tint = colors.audio,
                title = stringResource(R.string.clean_hub_similar),
                stat = stats.similar?.let { s ->
                    if (s.count == 0) {
                        stringResource(R.string.clean_hub_similar_none)
                    } else {
                        pluralStringResource(R.plurals.clean_hub_groups_stat, s.count, formatCount(s.count), formatBytes(s.bytes))
                    }
                },
                onClick = { onOpen(CleanDestination.SIMILAR) },
            )
        }
        item(key = CleanDestination.LARGE_VIDEOS.name) {
            CategoryCard(
                icon = R.drawable.ic_movie,
                tint = colors.videos,
                title = stringResource(R.string.clean_hub_large_videos),
                stat = thresholdStat(
                    stat = stats.largeVideos,
                    threshold = thresholds?.video,
                    statRes = R.plurals.clean_hub_videos_stat,
                    noneRes = R.string.clean_hub_videos_none,
                ),
                onClick = { onOpen(CleanDestination.LARGE_VIDEOS) },
            )
        }
        item(key = CleanDestination.SCREENSHOTS.name) {
            CategoryCard(
                icon = R.drawable.ic_screenshot_monitor,
                tint = colors.downloads,
                title = stringResource(R.string.clean_hub_screenshots),
                stat = stats.screenshots?.let { s ->
                    if (s.count == 0) {
                        stringResource(R.string.clean_hub_screenshots_none)
                    } else {
                        pluralStringResource(R.plurals.clean_hub_screenshots_stat, s.count, formatCount(s.count), formatBytes(s.bytes))
                    }
                },
                onClick = { onOpen(CleanDestination.SCREENSHOTS) },
            )
        }
        item(key = CleanDestination.LARGE_IMAGES.name) {
            CategoryCard(
                icon = R.drawable.ic_photo_library,
                tint = colors.documents,
                title = stringResource(R.string.clean_hub_large_images),
                stat = thresholdStat(
                    stat = stats.largeImages,
                    threshold = thresholds?.image,
                    statRes = R.plurals.clean_hub_images_stat,
                    noneRes = R.string.clean_hub_images_none,
                ),
                onClick = { onOpen(CleanDestination.LARGE_IMAGES) },
            )
        }

        item(key = "section_files") {
            SectionHeader(stringResource(R.string.clean_hub_section_files), Modifier.padding(top = Spacing.md))
        }
        item(key = CleanDestination.LARGE_FILES.name) {
            CategoryCard(
                icon = R.drawable.ic_hard_drive,
                tint = MaterialTheme.colorScheme.primary,
                title = stringResource(R.string.clean_hub_large_files),
                stat = thresholdStat(
                    stat = stats.largeFiles,
                    threshold = thresholds?.file,
                    statRes = R.plurals.clean_hub_files_stat,
                    noneRes = R.string.clean_hub_files_none,
                ),
                onClick = { onOpen(CleanDestination.LARGE_FILES) },
            )
        }
        item(key = CleanDestination.MESSAGING.name) {
            CategoryCard(
                icon = R.drawable.ic_forum,
                tint = colors.apps,
                title = stringResource(R.string.clean_hub_messaging),
                stat = stats.messaging?.let { s ->
                    if (s.count == 0) {
                        stringResource(R.string.clean_hub_messaging_none)
                    } else {
                        pluralStringResource(R.plurals.clean_hub_messaging_stat, s.count, formatCount(s.count), formatBytes(s.bytes))
                    }
                },
                onClick = { onOpen(CleanDestination.MESSAGING) },
            )
        }
    }
}

@Composable
private fun HubHeader(modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            stringResource(R.string.clean_hub_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(Spacing.xxs))
        Text(
            stringResource(R.string.clean_hub_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** "12 videos over 100 MB · 4.1 GB", "No videos over 100 MB", or null while loading. */
@Composable
private fun thresholdStat(stat: CategoryStat?, threshold: Long?, statRes: Int, noneRes: Int): String? {
    if (stat == null || threshold == null) return null
    val limit = formatBytes(threshold)
    return if (stat.count == 0) {
        stringResource(noneRes, limit)
    } else {
        pluralStringResource(statRes, stat.count, formatCount(stat.count), limit, formatBytes(stat.bytes))
    }
}

@Composable
private fun SmartHeroCard(smart: SmartStat?, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    CleoraCard(
        modifier = Modifier.fillMaxWidth(),
        color = scheme.primaryContainer,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_auto_awesome, scheme.primary, size = 40.dp, iconSize = 20.dp)
            Spacer(Modifier.width(Spacing.md))
            Text(
                stringResource(R.string.clean_hub_smart_label),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onPrimaryContainer,
                modifier = Modifier.semantics { heading() },
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        when {
            smart == null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 42.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(Spacing.md))
                Text(
                    stringResource(R.string.clean_hub_smart_checking),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer,
                )
            }
            smart.safeBytes > 0 -> {
                Text(formatBytes(smart.safeBytes), style = MaterialTheme.typography.displaySmall.tabular(), color = scheme.primary, maxLines = 1)
                Text(stringResource(R.string.clean_hub_smart_caption), style = MaterialTheme.typography.titleSmall, color = scheme.onPrimaryContainer)
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    stringResource(R.string.clean_hub_smart_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
            else -> {
                Text(stringResource(R.string.clean_hub_smart_nothing), style = MaterialTheme.typography.titleLarge, color = scheme.onPrimaryContainer)
                if (smart.reviewCount > 0) {
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        stringResource(R.string.clean_hub_smart_nothing_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                }
            }
        }
        if (smart != null && smart.reviewCount > 0) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                pluralStringResource(
                    R.plurals.clean_hub_smart_review_more,
                    smart.reviewCount,
                    formatCount(smart.reviewCount),
                    formatBytes(smart.reviewBytes),
                ),
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(
            text = stringResource(R.string.clean_hub_smart_action),
            onClick = onOpen,
            icon = R.drawable.ic_auto_awesome,
            enabled = smart != null,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CategoryCard(
    @DrawableRes icon: Int,
    tint: Color,
    title: String,
    stat: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CleoraCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        padding = PaddingValues(start = Spacing.lg, end = Spacing.md, top = Spacing.lg, bottom = Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, tint)
            Spacer(Modifier.width(Spacing.lg))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stat ?: stringResource(R.string.clean_hub_stat_loading),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ScanProgressLine(progress: ScanProgress, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    CleoraCard(
        modifier = modifier.fillMaxWidth(),
        padding = PaddingValues(start = Spacing.lg, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(Spacing.md))
            Text(
                phaseLabel(progress.phase),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.clean_hub_scan_percent, (progress.overallFraction * 100).roundToInt()),
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CleoraIconButton(
                icon = R.drawable.ic_close,
                contentDescription = stringResource(R.string.action_cancel_scan),
                onClick = onCancel,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CleoraProgressBar(
            fraction = progress.overallFraction,
            height = 6.dp,
            modifier = Modifier.padding(end = Spacing.md),
        )
    }
}

@Composable
private fun phaseLabel(phase: ScanPhase): String = stringResource(
    when (phase) {
        ScanPhase.PREPARING -> R.string.scan_phase_preparing
        ScanPhase.MEDIA -> R.string.scan_phase_media
        ScanPhase.FILES -> R.string.scan_phase_files
        ScanPhase.DUPLICATES -> R.string.scan_phase_duplicates
        ScanPhase.SIMILAR -> R.string.scan_phase_similar
        ScanPhase.SUMMARY -> R.string.scan_phase_summary
    },
)
