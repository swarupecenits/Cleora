package com.swarupchanda.cleora.domain.model

/** Byte-identical copies of one file (same SHA-256). */
data class DuplicateGroup(
    val hash: String,
    /** All copies, keeper first. */
    val items: List<MediaItem>,
    /** The copy suggested to keep. */
    val keeperId: Long,
) {
    val copyCount: Int get() = items.size
    val sizePerCopy: Long get() = items.firstOrNull()?.sizeBytes ?: 0
    val reclaimableBytes: Long get() = items.filter { it.id != keeperId }.sumOf { it.sizeBytes }
}

data class SimilarMember(
    val item: MediaItem,
    /** Visual similarity to the suggested keeper, 0..100 (the keeper itself is 100). */
    val similarityPercent: Int,
)

/** Visually similar (not byte-identical) photos, for example burst shots or edited versions. */
data class SimilarGroup(
    val id: Long,
    /** Members, suggested keeper first. */
    val members: List<SimilarMember>,
    val suggestedKeeperId: Long,
    /** True when every photo was captured within a short burst window. */
    val isBurst: Boolean,
) {
    val totalBytes: Long get() = members.sumOf { it.item.sizeBytes }
    val reclaimableBytes: Long get() = members.filter { it.item.id != suggestedKeeperId }.sumOf { it.item.sizeBytes }
}
