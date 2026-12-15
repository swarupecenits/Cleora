package com.swarupchanda.cleora.domain.model

/** Which photos a SwipeClean session reviews and in what order. */
enum class SwipeFilter {
    ALL,
    OLDEST,
    NEWEST,
    LARGEST,
    SMALLEST,
    SCREENSHOTS,
    CAMERA,
    DOWNLOADS,
    WHATSAPP,
    VIDEOS,
}

enum class SwipeDecision { KEEP, DELETE }

data class SwipeSessionSummary(
    val id: Long,
    val filter: SwipeFilter,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    /** Number of items matching the filter when the session started. */
    val totalCount: Int,
    val keptCount: Int,
    val markedCount: Int,
    val markedBytes: Long,
    val isCompleted: Boolean,
) {
    val reviewedCount: Int get() = keptCount + markedCount
}
