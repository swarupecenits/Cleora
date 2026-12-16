package com.swarupchanda.cleora.feature.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.swarupchanda.cleora.BuildConfig
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.MediaAccess
import com.swarupchanda.cleora.data.repository.CleanupHistoryItem
import com.swarupchanda.cleora.data.repository.ScanHistoryItem
import com.swarupchanda.cleora.data.repository.ScanStatus
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.DeleteMode
import com.swarupchanda.cleora.domain.model.SimilarSensitivity
import com.swarupchanda.cleora.domain.model.SizePresets
import com.swarupchanda.cleora.domain.model.ThemeMode
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.ChoiceChips
import com.swarupchanda.cleora.ui.components.CleoraCard
import com.swarupchanda.cleora.ui.components.CleoraIconButton
import com.swarupchanda.cleora.ui.components.DetailScaffold
import com.swarupchanda.cleora.ui.components.EmptyState
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.LoadingState
import com.swarupchanda.cleora.ui.components.LocalTabBarInset
import com.swarupchanda.cleora.ui.components.Pill
import com.swarupchanda.cleora.ui.components.SectionHeader
import com.swarupchanda.cleora.ui.components.SurfaceDivider
import com.swarupchanda.cleora.ui.components.TonalButton
import com.swarupchanda.cleora.ui.components.formatBytes
import com.swarupchanda.cleora.ui.components.formatCount
import com.swarupchanda.cleora.ui.components.formatDateTime
import com.swarupchanda.cleora.ui.components.formatDuration
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import com.swarupchanda.cleora.ui.theme.tabular

// ---------------------------------------------------------------- building blocks

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.08.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Spacing.sm, bottom = Spacing.sm).semantics { heading() },
        )
        CleoraCard(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = Spacing.sm), content = content)
    }
}

@Composable
private fun SettingRow(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.xl, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Spacing.lg))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) {
            Spacer(Modifier.width(Spacing.md))
            trailing()
        } else if (onClick != null) {
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(@DrawableRes icon: Int, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Switch) { onChange(!checked) }
            .padding(horizontal = Spacing.xl, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Spacing.lg))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(Spacing.md))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun <T> ChipsRow(@DrawableRes icon: Int, title: String, subtitle: String?, options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(vertical = Spacing.md)) {
        Row(Modifier.padding(horizontal = Spacing.xl), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(Spacing.lg))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        ChoiceChips(
            options = options,
            selected = selected,
            label = label,
            onSelect = onSelect,
            contentPadding = PaddingValues(start = Spacing.xl + 22.dp + Spacing.lg, end = Spacing.xl),
        )
    }
}

@Composable
private fun RowDivider() = SurfaceDivider(Modifier.padding(start = Spacing.xl + 22.dp + Spacing.lg))

@Composable
private fun AccessPill(granted: Boolean, partial: Boolean = false) {
    val colors = CleoraThemeColors.current
    when {
        partial -> Pill(stringResource(R.string.settings_access_limited), container = colors.warningContainer, content = colors.onWarningContainer)
        granted -> Pill(stringResource(R.string.settings_access_on), container = colors.successContainer, content = colors.onSuccessContainer)
        else -> Pill(stringResource(R.string.settings_access_off), container = MaterialTheme.colorScheme.surfaceContainerHigh, content = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- settings

@Composable
fun SettingsScreen(
    onOpenExclusions: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val access by viewModel.accessState.collectAsStateWithLifecycle()
    val grants by viewModel.grants.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        viewModel.refreshAccess()
        onPauseOrDispose {}
    }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = topInset + Spacing.md, bottom = Spacing.xxl + LocalTabBarInset.current),
        verticalArrangement = Arrangement.spacedBy(Spacing.xl),
    ) {
        item(key = "title") {
            Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        }
        val s = settings
        if (s == null) {
            item { LoadingState(stringResource(R.string.files_loading)) }
            return@LazyColumn
        }
        item(key = "appearance") { AppearanceGroup(s, viewModel::update) }
        item(key = "cleaning") { CleaningGroup(s, viewModel::update) }
        item(key = "detection") { DetectionGroup(s, viewModel::update) }
        item(key = "exclusions") {
            SettingsGroup(stringResource(R.string.settings_group_exclusions)) {
                SettingRow(
                    icon = R.drawable.ic_block,
                    title = stringResource(R.string.settings_exclusions),
                    subtitle = stringResource(
                        R.string.settings_exclusions_summary,
                        pluralStringResource(R.plurals.settings_folders, s.excludedFolders.size, formatCount(s.excludedFolders.size)),
                        pluralStringResource(R.plurals.settings_types, s.excludedExtensions.size, formatCount(s.excludedExtensions.size)),
                    ),
                    onClick = onOpenExclusions,
                )
            }
        }
        item(key = "access") {
            SettingsGroup(stringResource(R.string.settings_group_access)) {
                SettingRow(
                    icon = R.drawable.ic_photo_library,
                    title = stringResource(R.string.settings_access_media),
                    subtitle = stringResource(R.string.settings_access_media_body),
                    onClick = { context.startActivity(AccessRepository.appDetailsIntent(context)) },
                    trailing = { AccessPill(access.hasAnyVisualMedia, partial = access.visualPartial) },
                )
                RowDivider()
                SettingRow(
                    icon = R.drawable.ic_music_note,
                    title = stringResource(R.string.settings_access_audio),
                    onClick = { context.startActivity(AccessRepository.appDetailsIntent(context)) },
                    trailing = { AccessPill(access.audio != MediaAccess.NONE) },
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    RowDivider()
                    SettingRow(
                        icon = R.drawable.ic_folder_special,
                        title = stringResource(R.string.settings_access_all_files),
                        subtitle = stringResource(R.string.settings_access_all_files_body),
                        onClick = { AccessRepository.allFilesAccessIntent(context)?.let(context::startActivity) },
                        trailing = { AccessPill(access.allFiles) },
                    )
                }
                RowDivider()
                SettingRow(
                    icon = R.drawable.ic_apps,
                    title = stringResource(R.string.settings_access_usage),
                    subtitle = stringResource(R.string.settings_access_usage_body),
                    onClick = { context.startActivity(AccessRepository.usageAccessIntent(context)) },
                    trailing = { AccessPill(access.usageAccess) },
                )
                RowDivider()
                SettingRow(
                    icon = R.drawable.ic_folder_open,
                    title = stringResource(R.string.settings_access_folders),
                    subtitle = pluralStringResource(R.plurals.settings_folders, grants.size, formatCount(grants.size)),
                )
            }
        }
        item(key = "data") {
            SettingsGroup(stringResource(R.string.settings_group_data)) {
                SettingRow(R.drawable.ic_radar, stringResource(R.string.settings_rescan), stringResource(R.string.settings_rescan_body), onClick = viewModel::rescan)
                RowDivider()
                SettingRow(R.drawable.ic_history, stringResource(R.string.settings_history), stringResource(R.string.settings_history_body), onClick = onOpenHistory)
                RowDivider()
                SettingRow(R.drawable.ic_database, stringResource(R.string.settings_clear_index), stringResource(R.string.settings_clear_index_body), onClick = { confirmClear = true })
            }
        }
        item(key = "about") {
            SettingsGroup(stringResource(R.string.settings_group_about)) {
                SettingRow(R.drawable.ic_info, stringResource(R.string.settings_about), stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), onClick = onOpenAbout)
                RowDivider()
                SettingRow(R.drawable.ic_privacy_tip, stringResource(R.string.settings_privacy), stringResource(R.string.settings_privacy_body))
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            icon = { IconBadge(R.drawable.ic_database, MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.settings_clear_index_confirm_title), textAlign = TextAlign.Center) },
            text = { Text(stringResource(R.string.settings_clear_index_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearIndex()
                }) { Text(stringResource(R.string.settings_clear_index_action)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun AppearanceGroup(s: CleanerSettings, update: ((CleanerSettings) -> CleanerSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.settings_group_appearance)) {
        ChipsRow(
            icon = R.drawable.ic_contrast,
            title = stringResource(R.string.settings_theme),
            subtitle = null,
            options = ThemeMode.entries,
            selected = s.themeMode,
            label = {
                stringResource(
                    when (it) {
                        ThemeMode.SYSTEM -> R.string.settings_theme_system
                        ThemeMode.LIGHT -> R.string.settings_theme_light
                        ThemeMode.DARK -> R.string.settings_theme_dark
                    },
                )
            },
            onSelect = { mode -> update { it.copy(themeMode = mode) } },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RowDivider()
            SwitchRow(
                icon = R.drawable.ic_palette,
                title = stringResource(R.string.settings_dynamic_color),
                subtitle = stringResource(R.string.settings_dynamic_color_body),
                checked = s.dynamicColor,
                onChange = { on -> update { it.copy(dynamicColor = on) } },
            )
        }
    }
}

@Composable
private fun CleaningGroup(s: CleanerSettings, update: ((CleanerSettings) -> CleanerSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.settings_group_cleaning)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ChipsRow(
                icon = R.drawable.ic_auto_delete,
                title = stringResource(R.string.settings_delete_mode),
                subtitle = stringResource(if (s.deleteMode == DeleteMode.TRASH) R.string.settings_delete_mode_trash_body else R.string.settings_delete_mode_permanent_body),
                options = DeleteMode.entries,
                selected = s.deleteMode,
                label = { stringResource(if (it == DeleteMode.TRASH) R.string.settings_delete_mode_trash else R.string.settings_delete_mode_permanent) },
                onSelect = { mode -> update { it.copy(deleteMode = mode) } },
            )
        } else {
            SettingRow(R.drawable.ic_auto_delete, stringResource(R.string.settings_delete_mode), stringResource(R.string.settings_delete_mode_legacy))
        }
        RowDivider()
        SwitchRow(
            icon = R.drawable.ic_vibration,
            title = stringResource(R.string.settings_haptics),
            subtitle = stringResource(R.string.settings_haptics_body),
            checked = s.hapticsEnabled,
            onChange = { on -> update { it.copy(hapticsEnabled = on) } },
        )
    }
}

@Composable
private fun DetectionGroup(s: CleanerSettings, update: ((CleanerSettings) -> CleanerSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.settings_group_detection)) {
        ChipsRow(
            icon = R.drawable.ic_movie,
            title = stringResource(R.string.settings_large_video),
            subtitle = null,
            options = SizePresets.largeVideo,
            selected = s.largeVideoThresholdBytes,
            label = { formatBytes(it) },
            onSelect = { v -> update { it.copy(largeVideoThresholdBytes = v) } },
        )
        RowDivider()
        ChipsRow(
            icon = R.drawable.ic_image,
            title = stringResource(R.string.settings_large_image),
            subtitle = null,
            options = SizePresets.largeImage,
            selected = s.largeImageThresholdBytes,
            label = { formatBytes(it) },
            onSelect = { v -> update { it.copy(largeImageThresholdBytes = v) } },
        )
        RowDivider()
        ChipsRow(
            icon = R.drawable.ic_draft,
            title = stringResource(R.string.settings_large_file),
            subtitle = null,
            options = SizePresets.largeFile,
            selected = s.largeFileThresholdBytes,
            label = { formatBytes(it) },
            onSelect = { v -> update { it.copy(largeFileThresholdBytes = v) } },
        )
        RowDivider()
        ChipsRow(
            icon = R.drawable.ic_screenshot_monitor,
            title = stringResource(R.string.settings_old_screenshots),
            subtitle = stringResource(R.string.settings_old_screenshots_body),
            options = listOf(7, 14, 30, 60, 90),
            selected = s.oldScreenshotDays,
            label = { pluralStringResource(R.plurals.settings_days, it, it) },
            onSelect = { v -> update { it.copy(oldScreenshotDays = v) } },
        )
        RowDivider()
        ChipsRow(
            icon = R.drawable.ic_burst_mode,
            title = stringResource(R.string.settings_similar_sensitivity),
            subtitle = stringResource(R.string.settings_similar_sensitivity_body),
            options = SimilarSensitivity.entries,
            selected = s.similarSensitivity,
            label = {
                stringResource(
                    when (it) {
                        SimilarSensitivity.STRICT -> R.string.settings_similar_strict
                        SimilarSensitivity.BALANCED -> R.string.settings_similar_balanced
                        SimilarSensitivity.RELAXED -> R.string.settings_similar_relaxed
                    },
                )
            },
            onSelect = { v -> update { it.copy(similarSensitivity = v) } },
        )
        RowDivider()
        SwitchRow(
            icon = R.drawable.ic_movie,
            title = stringResource(R.string.settings_duplicate_videos),
            subtitle = stringResource(R.string.settings_duplicate_videos_body),
            checked = s.duplicatesIncludeVideos,
            onChange = { on -> update { it.copy(duplicatesIncludeVideos = on) } },
        )
        RowDivider()
        ChipsRow(
            icon = R.drawable.ic_content_copy,
            title = stringResource(R.string.settings_duplicate_min),
            subtitle = stringResource(R.string.settings_duplicate_min_body),
            options = listOf(10_000L, 20_000L, 100_000L, 1_000_000L),
            selected = s.duplicateMinSizeBytes,
            label = { formatBytes(it) },
            onSelect = { v -> update { it.copy(duplicateMinSizeBytes = v) } },
        )
        RowDivider()
        SwitchRow(
            icon = R.drawable.ic_visibility,
            title = stringResource(R.string.settings_hidden_files),
            subtitle = stringResource(R.string.settings_hidden_files_body),
            checked = s.includeHiddenFiles,
            onChange = { on -> update { it.copy(includeHiddenFiles = on) } },
        )
    }
}

// ---------------------------------------------------------------- exclusions

@Composable
fun ExclusionsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var typing by rememberSaveable { mutableStateOf(false) }
    var extension by rememberSaveable { mutableStateOf("") }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addExcludedFolder(uri)
    }
    DetailScaffold(title = stringResource(R.string.settings_exclusions), onBack = onBack) { padding ->
        val s = settings ?: return@DetailScaffold LoadingState(stringResource(R.string.files_loading), Modifier.padding(padding))
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        ) {
            InfoBanner(text = stringResource(R.string.exclusions_info), icon = R.drawable.ic_block, tone = BannerTone.INFO)
            SettingsGroup(stringResource(R.string.exclusions_folders)) {
                if (s.excludedFolders.isEmpty()) {
                    Text(
                        stringResource(R.string.exclusions_folders_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.md),
                    )
                }
                s.excludedFolders.sorted().forEach { folder ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.xl, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_folder), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(Spacing.md))
                        Text(folder, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        CleoraIconButton(R.drawable.ic_close, stringResource(R.string.exclusions_remove, folder), { viewModel.removeExcludedFolder(folder) })
                    }
                }
                Row(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    TonalButton(stringResource(R.string.exclusions_pick_folder), { pickFolder.launch(null) }, icon = R.drawable.ic_add)
                    TextButton(onClick = { typing = true }) { Text(stringResource(R.string.exclusions_type_path)) }
                }
            }
            SettingsGroup(stringResource(R.string.exclusions_types)) {
                FlowRow(
                    Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    if (s.excludedExtensions.isEmpty()) {
                        Text(stringResource(R.string.exclusions_types_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    s.excludedExtensions.sorted().forEach { ext ->
                        InputChip(
                            selected = false,
                            onClick = { viewModel.removeExcludedExtension(ext) },
                            label = { Text(".$ext") },
                            trailingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.exclusions_remove, ext), modifier = Modifier.size(InputChipDefaults.IconSize)) },
                            shape = RoundedCornerShape(12.dp),
                        )
                    }
                }
                Row(
                    Modifier.padding(start = Spacing.xl, end = Spacing.xl, bottom = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = extension,
                        onValueChange = { extension = it.take(10) },
                        label = { Text(stringResource(R.string.exclusions_add_type_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Spacer(Modifier.width(Spacing.md))
                    TonalButton(stringResource(R.string.files_add_short), {
                        viewModel.addExcludedExtension(extension)
                        extension = ""
                    }, enabled = extension.isNotBlank())
                }
            }
        }
    }
    if (typing) {
        var path by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(stringResource(R.string.exclusions_type_path)) },
            text = {
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    placeholder = { Text("DCIM/Camera") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addExcludedFolder(path)
                    typing = false
                }, enabled = path.isNotBlank()) { Text(stringResource(R.string.files_add_short)) }
            },
            dismissButton = { TextButton(onClick = { typing = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

// ---------------------------------------------------------------- history

@Composable
fun HistoryScreen(onBack: () -> Unit, viewModel: HistoryViewModel = hiltViewModel()) {
    val scans by viewModel.scans.collectAsStateWithLifecycle()
    val cleanups by viewModel.cleanups.collectAsStateWithLifecycle()
    val freed by viewModel.totalFreed.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    DetailScaffold(
        title = stringResource(R.string.history_title),
        onBack = onBack,
        actions = { CleoraIconButton(R.drawable.ic_delete, stringResource(R.string.history_clear), { confirmClear = true }) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = padding.calculateTopPadding(), bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "freed") {
                CleoraCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.history_freed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatBytes(freed), style = MaterialTheme.typography.displaySmall.tabular(), color = CleoraThemeColors.current.success)
                }
            }
            item(key = "tabs") {
                ChoiceChips(
                    options = listOf(0, 1),
                    selected = tab,
                    label = { stringResource(if (it == 0) R.string.history_scans else R.string.history_cleanups) },
                    onSelect = { tab = it },
                    contentPadding = PaddingValues(0.dp),
                )
            }
            if (tab == 0) {
                val list = scans
                when {
                    list == null -> item { LoadingState(stringResource(R.string.files_loading)) }
                    list.isEmpty() -> item { EmptyState(R.drawable.ic_history, stringResource(R.string.history_scans_empty_title), stringResource(R.string.history_scans_empty_body)) }
                    else -> items(list, key = { "s${it.id}" }) { ScanRow(it) }
                }
            } else {
                val list = cleanups
                when {
                    list == null -> item { LoadingState(stringResource(R.string.files_loading)) }
                    list.isEmpty() -> item { EmptyState(R.drawable.ic_cleaning_services, stringResource(R.string.history_cleanups_empty_title), stringResource(R.string.history_cleanups_empty_body)) }
                    else -> items(list, key = { "c${it.id}" }) { CleanupRow(it) }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.history_clear)) },
            text = { Text(stringResource(R.string.history_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clear()
                }) { Text(stringResource(R.string.action_clear)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun ScanRow(item: ScanHistoryItem) {
    val colors = CleoraThemeColors.current
    val (icon, tint) = when (item.status) {
        ScanStatus.COMPLETED -> R.drawable.ic_task_alt to colors.success
        ScanStatus.CANCELLED -> R.drawable.ic_cancel to colors.warning
        ScanStatus.FAILED -> R.drawable.ic_error to colors.danger
    }
    CleoraCard(Modifier.fillMaxWidth(), padding = PaddingValues(Spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, tint, size = 40.dp, iconSize = 20.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(formatDateTime(item.finishedAtMillis), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(
                        R.string.history_scan_summary,
                        formatCount(item.mediaCount + item.fileCount),
                        formatCount(item.duplicateGroups),
                        formatBytes(item.recoverableBytes),
                        formatDuration(item.finishedAtMillis - item.startedAtMillis),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.automatic) Pill(stringResource(R.string.history_auto))
        }
    }
}

@Composable
private fun CleanupRow(item: CleanupHistoryItem) {
    CleoraCard(Modifier.fillMaxWidth(), padding = PaddingValues(Spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(if (item.trashed) R.drawable.ic_auto_delete else R.drawable.ic_delete, CleoraThemeColors.current.danger, size = 40.dp, iconSize = 20.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(sourceLabel(item.source), style = MaterialTheme.typography.titleSmall)
                Text(
                    buildString {
                        append(pluralStringResource(R.plurals.history_deleted, item.deletedCount, formatCount(item.deletedCount)))
                        append(" · ")
                        append(if (item.trashed) stringResource(R.string.history_to_trash) else stringResource(R.string.history_freed_value, formatBytes(item.bytesFreed)))
                        if (item.failedCount > 0) {
                            append(" · ")
                            append(pluralStringResource(R.plurals.history_failed, item.failedCount, formatCount(item.failedCount)))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(formatDateTime(item.timestampMillis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun sourceLabel(source: String): String = stringResource(
    when (source) {
        "duplicates" -> R.string.source_duplicates
        "similar" -> R.string.source_similar
        "large_videos" -> R.string.source_large_videos
        "screenshots" -> R.string.source_screenshots
        "large_images" -> R.string.source_large_images
        "large_files" -> R.string.source_large_files
        "messaging" -> R.string.source_messaging
        "smart_cleanup" -> R.string.source_smart_cleanup
        "swipeclean" -> R.string.source_swipeclean
        "files_browser" -> R.string.source_files_browser
        "viewer" -> R.string.source_viewer
        else -> R.string.source_other
    },
)

// ---------------------------------------------------------------- about

@Composable
fun AboutScreen(onBack: () -> Unit) {
    DetailScaffold(title = stringResource(R.string.settings_about), onBack = onBack) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.ic_cleora_mark), contentDescription = null, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(Spacing.md))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.12.em))
                Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AboutCard(R.drawable.ic_shield, stringResource(R.string.about_privacy_title), stringResource(R.string.about_privacy_body))
            AboutCard(R.drawable.ic_insights, stringResource(R.string.about_how_title), stringResource(R.string.about_how_body))
            AboutCard(R.drawable.ic_gavel, stringResource(R.string.about_licenses_title), stringResource(R.string.about_licenses_body))
        }
    }
}

@Composable
private fun AboutCard(@DrawableRes icon: Int, title: String, body: String) {
    CleoraCard(Modifier.fillMaxWidth()) {
        SectionHeader(title = title)
        Spacer(Modifier.height(Spacing.sm))
        Row {
            Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(Spacing.md))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
