package com.swarupchanda.cleora.domain.model

/**
 * Exclusive storage categories. Every byte is counted once: "Downloads" covers everything inside the
 * Download folder, the other file categories cover the rest of shared storage by type, and SYSTEM is what
 * remains of the used space that apps cannot measure.
 */
enum class StorageCategory { IMAGES, VIDEOS, AUDIO, DOCUMENTS, APPS, DOWNLOADS, OTHER, SYSTEM }

enum class Availability {
    /** Measured from real data. */
    MEASURED,

    /** Only part of the category could be measured with the current access. */
    PARTIAL,

    /** Derived from other numbers (for example System & other). */
    ESTIMATED,

    /** Cannot be measured until the user grants an optional access. */
    NEEDS_ACCESS,
}

data class CategoryUsage(
    val category: StorageCategory,
    val bytes: Long,
    val itemCount: Int?,
    val availability: Availability,
)

data class VolumeStats(
    val totalBytes: Long,
    val freeBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val usedFraction: Float get() = if (totalBytes <= 0) 0f else (usedBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
    val freeFraction: Float get() = 1f - usedFraction
}

enum class HealthLevel { EXCELLENT, GOOD, FAIR, CRITICAL }

enum class HealthSignalType {
    LOW_FREE_SPACE,
    DUPLICATES,
    LARGE_VIDEOS,
    OLD_SCREENSHOTS,
    MESSAGING_JUNK,
    STALE_SCAN,
    NO_SCAN_YET,
}

data class HealthSignal(
    val type: HealthSignalType,
    val bytes: Long = 0,
    val count: Int = 0,
)

data class StorageHealth(
    val level: HealthLevel,
    /** 0..100, higher is healthier. */
    val score: Int,
    val signals: List<HealthSignal>,
)

/** One point of the storage usage trend, captured after each scan. */
data class StorageSnapshot(
    val timestampMillis: Long,
    val totalBytes: Long,
    val usedBytes: Long,
    val categories: Map<StorageCategory, Long>,
)
