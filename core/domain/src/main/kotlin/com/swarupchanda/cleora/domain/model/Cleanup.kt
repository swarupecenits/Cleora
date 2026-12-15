package com.swarupchanda.cleora.domain.model

enum class RecommendationType {
    DUPLICATES,
    OLD_SCREENSHOTS,
    MESSAGING_STATUSES,
    INSTALLER_FILES,
    MESSAGING_SENT,
    SIMILAR_PHOTOS,
    LARGE_OLD_VIDEOS,
    OLD_DOWNLOADS,
}

enum class Confidence {
    /** Very likely unnecessary; pre-selected in Smart Cleanup (still needs the user's confirmation). */
    HIGH,

    /** Worth reviewing; never pre-selected. */
    REVIEW,
}

/** A Smart Cleanup suggestion. It only recommends; nothing is deleted without explicit approval. */
data class Recommendation(
    val type: RecommendationType,
    /** Keys from [ItemKey] of the files in this suggestion. */
    val itemKeys: List<String>,
    val bytes: Long,
    val confidence: Confidence,
) {
    val count: Int get() = itemKeys.size
}

data class CleanupInput(
    val media: List<MediaItem>,
    val files: List<FileItem>,
    val duplicates: List<DuplicateGroup>,
    val similar: List<SimilarGroup>,
    val settings: CleanerSettings,
    val nowMillis: Long,
)
