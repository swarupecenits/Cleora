package com.swarupchanda.cleora.domain.cleanup

import com.swarupchanda.cleora.domain.classify.StoragePaths
import com.swarupchanda.cleora.domain.model.CleanupInput
import com.swarupchanda.cleora.domain.model.Confidence
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingBucket
import com.swarupchanda.cleora.domain.model.Recommendation
import com.swarupchanda.cleora.domain.model.RecommendationType

/**
 * Builds Smart Cleanup suggestions. Rules run in priority order and every item is suggested at most once,
 * by the highest-priority rule that matches it. Favourites are never suggested.
 */
object SmartCleanupPlanner {
    private const val DAY_MILLIS = 86_400_000L
    private const val LARGE_VIDEO_MIN_AGE_MILLIS = 365 * DAY_MILLIS
    private const val OLD_DOWNLOAD_MIN_AGE_MILLIS = 90 * DAY_MILLIS

    fun plan(input: CleanupInput): List<Recommendation> {
        val now = input.nowMillis
        val settings = input.settings
        val favoriteIds = HashSet<Long>()
        val mediaIds = HashSet<Long>(input.media.size * 2)
        fun register(item: MediaItem) {
            mediaIds.add(item.id)
            if (item.isFavorite) favoriteIds.add(item.id)
        }
        input.media.forEach(::register)
        input.duplicates.forEach { group -> group.items.forEach(::register) }
        input.similar.forEach { group -> group.members.forEach { register(it.item) } }

        // File records that mirror a known media item are covered by the media rules.
        val files = input.files.filter { it.mediaId == null || it.mediaId !in mediaIds }
        val claimed = HashSet<String>()
        val recommendations = ArrayList<Recommendation>()

        fun rule(type: RecommendationType, confidence: Confidence, collect: Collector.() -> Unit) {
            val collector = Collector(claimed, favoriteIds)
            collector.collect()
            collector.toRecommendation(type, confidence)?.let(recommendations::add)
        }

        rule(RecommendationType.DUPLICATES, Confidence.HIGH) {
            for (group in input.duplicates) {
                for (item in group.items) if (item.id != group.keeperId) media(item)
            }
        }
        rule(RecommendationType.MESSAGING_STATUSES, Confidence.HIGH) {
            for (item in input.media) if (item.messaging?.bucket == MessagingBucket.STATUSES) media(item)
            for (file in files) if (file.messaging?.bucket == MessagingBucket.STATUSES) file(file)
        }
        rule(RecommendationType.OLD_SCREENSHOTS, Confidence.HIGH) {
            val maxAge = settings.oldScreenshotDays.coerceAtLeast(0) * DAY_MILLIS
            for (item in input.media) {
                if (item.source == MediaSource.SCREENSHOT && now - item.captureTimeMillis > maxAge) media(item)
            }
        }
        rule(RecommendationType.INSTALLER_FILES, Confidence.REVIEW) {
            for (file in files) if (file.type == FileType.APK) file(file)
        }
        rule(RecommendationType.MESSAGING_SENT, Confidence.REVIEW) {
            for (item in input.media) if (item.messaging?.isSent == true) media(item)
            for (file in files) if (file.messaging?.isSent == true) file(file)
        }
        rule(RecommendationType.SIMILAR_PHOTOS, Confidence.REVIEW) {
            for (group in input.similar) {
                for (member in group.members) if (member.item.id != group.suggestedKeeperId) media(member.item)
            }
        }
        rule(RecommendationType.LARGE_OLD_VIDEOS, Confidence.REVIEW) {
            val threshold = settings.largeVideoThresholdBytes
            for (item in input.media) {
                if (item.kind == MediaKind.VIDEO && item.sizeBytes >= threshold &&
                    now - item.captureTimeMillis > LARGE_VIDEO_MIN_AGE_MILLIS
                ) {
                    media(item)
                }
            }
            for (file in files) {
                if (file.type == FileType.VIDEO && file.sizeBytes >= threshold &&
                    now - file.modifiedMillis > LARGE_VIDEO_MIN_AGE_MILLIS
                ) {
                    file(file)
                }
            }
        }
        rule(RecommendationType.OLD_DOWNLOADS, Confidence.REVIEW) {
            for (item in input.media) {
                val modified = item.dateModifiedMillis.takeIf { it > 0 } ?: item.dateAddedMillis
                if (item.source == MediaSource.DOWNLOAD && now - modified > OLD_DOWNLOAD_MIN_AGE_MILLIS) media(item)
            }
            for (file in files) {
                if (now - file.modifiedMillis > OLD_DOWNLOAD_MIN_AGE_MILLIS && isInDownloads(file)) file(file)
            }
        }

        recommendations.sortWith(
            compareBy<Recommendation> { it.confidence.ordinal }
                .thenByDescending { it.bytes }
                .thenBy { it.type.ordinal },
        )
        return recommendations
    }

    /** Bytes of the HIGH confidence suggestions, the space Smart Cleanup pre-selects. */
    fun recoverableBytes(recommendations: List<Recommendation>): Long =
        recommendations.sumOf { if (it.confidence == Confidence.HIGH) it.bytes else 0L }

    private fun isInDownloads(file: FileItem): Boolean =
        file.path?.let(StoragePaths::isInDownloads) ?: StoragePaths.isInDownloads(file.location)

    private class Collector(private val claimed: MutableSet<String>, private val favoriteIds: Set<Long>) {
        private val keys = ArrayList<String>()
        private val sizes = ArrayList<Long>()

        fun media(item: MediaItem) {
            if (item.isFavorite || item.id in favoriteIds) return
            add(ItemKey.media(item.id), item.sizeBytes)
        }

        fun file(file: FileItem) = add(file.key, file.sizeBytes)

        private fun add(key: String, size: Long) {
            if (!claimed.add(key)) return
            keys.add(key)
            sizes.add(size.coerceAtLeast(0))
        }

        fun toRecommendation(type: RecommendationType, confidence: Confidence): Recommendation? {
            if (keys.isEmpty()) return null
            // Largest items first so the UI can show the most valuable ones at the top.
            val order = keys.indices.sortedByDescending { sizes[it] }
            return Recommendation(
                type = type,
                itemKeys = order.map { keys[it] },
                bytes = sizes.sum(),
                confidence = confidence,
            )
        }
    }
}
