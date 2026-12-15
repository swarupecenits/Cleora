package com.swarupchanda.cleora.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.DeleteMode
import com.swarupchanda.cleora.domain.model.SimilarSensitivity
import com.swarupchanda.cleora.domain.model.ThemeMode
import com.swarupchanda.cleora.domain.util.ExclusionRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** User preferences plus a few internal bookkeeping values, stored with DataStore. */
@Singleton
class SettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
) {
    private object Keys {
        val theme = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val deleteMode = stringPreferencesKey("delete_mode")
        val largeVideo = longPreferencesKey("large_video_threshold")
        val largeImage = longPreferencesKey("large_image_threshold")
        val largeFile = longPreferencesKey("large_file_threshold")
        val duplicateMin = longPreferencesKey("duplicate_min_size")
        val duplicateVideos = booleanPreferencesKey("duplicates_include_videos")
        val similarSensitivity = stringPreferencesKey("similar_sensitivity")
        val oldScreenshotDays = intPreferencesKey("old_screenshot_days")
        val excludedFolders = stringSetPreferencesKey("excluded_folders")
        val excludedExtensions = stringSetPreferencesKey("excluded_extensions")
        val includeHidden = booleanPreferencesKey("include_hidden")
        val haptics = booleanPreferencesKey("haptics")
        val onboarding = booleanPreferencesKey("onboarding_completed")
        val mediaStoreVersion = stringPreferencesKey("media_store_version")
        val mediaGeneration = stringPreferencesKey("media_generation")
        val scanAccessKey = stringPreferencesKey("scan_access_key")
        val lastScanAt = longPreferencesKey("last_scan_at")
        val lastSnapshotAt = longPreferencesKey("last_snapshot_at")
    }

    val settings: Flow<CleanerSettings> = store.data.map { fromPreferences(it) }.distinctUntilChanged()

    private fun fromPreferences(p: Preferences): CleanerSettings {
        val defaults = CleanerSettings()
        return CleanerSettings(
            themeMode = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: defaults.themeMode,
            dynamicColor = p[Keys.dynamicColor] ?: defaults.dynamicColor,
            deleteMode = p[Keys.deleteMode]?.let { runCatching { DeleteMode.valueOf(it) }.getOrNull() } ?: defaults.deleteMode,
            largeVideoThresholdBytes = p[Keys.largeVideo] ?: defaults.largeVideoThresholdBytes,
            largeImageThresholdBytes = p[Keys.largeImage] ?: defaults.largeImageThresholdBytes,
            largeFileThresholdBytes = p[Keys.largeFile] ?: defaults.largeFileThresholdBytes,
            duplicateMinSizeBytes = p[Keys.duplicateMin] ?: defaults.duplicateMinSizeBytes,
            duplicatesIncludeVideos = p[Keys.duplicateVideos] ?: defaults.duplicatesIncludeVideos,
            similarSensitivity = p[Keys.similarSensitivity]?.let { runCatching { SimilarSensitivity.valueOf(it) }.getOrNull() }
                ?: defaults.similarSensitivity,
            oldScreenshotDays = p[Keys.oldScreenshotDays] ?: defaults.oldScreenshotDays,
            excludedFolders = p[Keys.excludedFolders] ?: defaults.excludedFolders,
            excludedExtensions = p[Keys.excludedExtensions] ?: defaults.excludedExtensions,
            includeHiddenFiles = p[Keys.includeHidden] ?: defaults.includeHiddenFiles,
            hapticsEnabled = p[Keys.haptics] ?: defaults.hapticsEnabled,
            onboardingCompleted = p[Keys.onboarding] ?: defaults.onboardingCompleted,
        )
    }

    val exclusionRules: Flow<ExclusionRules> = settings
        .map { it.excludedFolders to it.excludedExtensions }
        .distinctUntilChanged()
        .map { (folders, extensions) -> ExclusionRules(folders, extensions) }

    val lastScanAt: Flow<Long?> = store.data.map { it[Keys.lastScanAt] }.distinctUntilChanged()

    suspend fun current(): CleanerSettings = settings.first()

    suspend fun update(transform: (CleanerSettings) -> CleanerSettings) {
        store.edit { p ->
            val s = transform(fromPreferences(p))
            p[Keys.theme] = s.themeMode.name
            p[Keys.dynamicColor] = s.dynamicColor
            p[Keys.deleteMode] = s.deleteMode.name
            p[Keys.largeVideo] = s.largeVideoThresholdBytes
            p[Keys.largeImage] = s.largeImageThresholdBytes
            p[Keys.largeFile] = s.largeFileThresholdBytes
            p[Keys.duplicateMin] = s.duplicateMinSizeBytes
            p[Keys.duplicateVideos] = s.duplicatesIncludeVideos
            p[Keys.similarSensitivity] = s.similarSensitivity.name
            p[Keys.oldScreenshotDays] = s.oldScreenshotDays
            p[Keys.excludedFolders] = s.excludedFolders
            p[Keys.excludedExtensions] = s.excludedExtensions
            p[Keys.includeHidden] = s.includeHiddenFiles
            p[Keys.haptics] = s.hapticsEnabled
            p[Keys.onboarding] = s.onboardingCompleted
        }
    }

    suspend fun mediaStoreVersion(): String? = store.data.first()[Keys.mediaStoreVersion]

    suspend fun setMediaStoreVersion(version: String) {
        store.edit { it[Keys.mediaStoreVersion] = version }
    }

    /** MediaStore generation numbers the index was last synced against (Android 11+). */
    suspend fun mediaGeneration(): String? = store.data.first()[Keys.mediaGeneration]

    suspend fun setMediaGeneration(generation: String) {
        store.edit { it[Keys.mediaGeneration] = generation }
    }

    /** The access the last full scan was made with (see ScanEngine); a different one means the index is out of date. */
    suspend fun accessKey(): String? = store.data.first()[Keys.scanAccessKey]

    suspend fun setAccessKey(key: String) {
        store.edit { it[Keys.scanAccessKey] = key }
    }

    suspend fun setLastScanAt(millis: Long) {
        store.edit { it[Keys.lastScanAt] = millis }
    }

    /** Forgets scan bookkeeping after the index was cleared. */
    suspend fun clearScanState() {
        store.edit {
            it.remove(Keys.lastScanAt)
            it.remove(Keys.lastSnapshotAt)
            it.remove(Keys.mediaGeneration)
            it.remove(Keys.scanAccessKey)
        }
    }

    suspend fun lastSnapshotAt(): Long = store.data.first()[Keys.lastSnapshotAt] ?: 0L

    suspend fun setLastSnapshotAt(millis: Long) {
        store.edit { it[Keys.lastSnapshotAt] = millis }
    }
}
