package com.swarupchanda.cleora.domain.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class DeleteMode {
    /** Android 11+: move to the system trash, restorable for about 30 days. */
    TRASH,

    /** Delete immediately. */
    PERMANENT,
}

/** Maximum Hamming distance between 64-bit perceptual hashes for photos to count as similar. */
enum class SimilarSensitivity(val maxDistance: Int) {
    STRICT(6),
    BALANCED(10),
    RELAXED(14),
}

object SizePresets {
    const val MB: Long = 1_000_000L
    const val GB: Long = 1_000_000_000L

    val largeVideo: List<Long> = listOf(100 * MB, 250 * MB, 500 * MB, 1 * GB)
    val largeImage: List<Long> = listOf(5 * MB, 10 * MB, 20 * MB, 50 * MB)
    val largeFile: List<Long> = listOf(10 * MB, 50 * MB, 100 * MB, 500 * MB, 1 * GB)
}

data class CleanerSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val deleteMode: DeleteMode = DeleteMode.TRASH,
    val largeVideoThresholdBytes: Long = 100 * SizePresets.MB,
    val largeImageThresholdBytes: Long = 10 * SizePresets.MB,
    val largeFileThresholdBytes: Long = 50 * SizePresets.MB,
    /** Files smaller than this are ignored by duplicate detection (stickers, thumbnails). */
    val duplicateMinSizeBytes: Long = 20_000L,
    val duplicatesIncludeVideos: Boolean = true,
    val similarSensitivity: SimilarSensitivity = SimilarSensitivity.BALANCED,
    val oldScreenshotDays: Int = 30,
    /** Relative folder paths ("DCIM/Camera") excluded from analysis, including sub-folders. */
    val excludedFolders: Set<String> = emptySet(),
    /** Lower-case extensions without the dot excluded from analysis. */
    val excludedExtensions: Set<String> = emptySet(),
    val includeHiddenFiles: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
)
