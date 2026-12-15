package com.swarupchanda.cleora.domain.similarity

import com.swarupchanda.cleora.domain.duplicates.KeeperPolicy
import com.swarupchanda.cleora.domain.hash.PerceptualHash
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.SimilarGroup
import com.swarupchanda.cleora.domain.model.SimilarMember

data class SimilarConfig(
    /** Maximum Hamming distance between perceptual hashes for photos to count as similar. */
    val maxDistance: Int,
    /** Photos captured this close to a group's leader may be up to [burstExtraDistance] further apart. */
    val burstWindowMillis: Long = 10_000,
    val burstExtraDistance: Int = 4,
    /** A group is a burst when all of its photos were captured within this span. */
    val burstSpanMillis: Long = 60_000,
)

/**
 * Groups visually similar photos with greedy leader clustering: photos are visited by capture time and each
 * photo not yet in a group gathers every unassigned photo within the similarity radius around it. Radius
 * queries go through a [HammingIndex], so large libraries are clustered without comparing every pair.
 */
class SimilarPhotoClusterer(private val config: SimilarConfig) {

    fun cluster(items: List<MediaItem>): List<SimilarGroup> {
        val photos = withoutExactDuplicates(items.filter { it.kind == MediaKind.IMAGE && it.perceptualHash != null })
        if (photos.size < 2) return emptyList()

        val sorted = photos.sortedWith(compareBy<MediaItem> { it.captureTimeMillis }.thenBy { it.id })
        val count = sorted.size
        val hashes = LongArray(count) { sorted[it].perceptualHash!! }
        val times = LongArray(count) { sorted[it].captureTimeMillis }
        val index = HammingIndex(hashes, config.maxDistance)

        val maxDistance = config.maxDistance
        val burstDistance = maxDistance + config.burstExtraDistance.coerceAtLeast(0)
        val assigned = BooleanArray(count)
        val members = ArrayList<Int>()
        val groups = ArrayList<SimilarGroup>()
        for (leader in 0 until count) {
            if (assigned[leader]) continue
            assigned[leader] = true
            members.clear()
            members.add(leader)
            index.forEachWithin(hashes[leader], maxDistance) { neighbour, _ ->
                if (!assigned[neighbour]) {
                    assigned[neighbour] = true
                    members.add(neighbour)
                }
            }
            // The looser burst threshold only applies within the burst window. Photos are sorted by capture
            // time and every earlier photo is already assigned, so scanning forward through the window finds
            // the same neighbours as a wider radius query, without its cost.
            if (burstDistance > maxDistance) {
                val windowEnd = times[leader] + config.burstWindowMillis
                var neighbour = leader + 1
                while (neighbour < count && times[neighbour] <= windowEnd) {
                    if (!assigned[neighbour] && PerceptualHash.hamming(hashes[leader], hashes[neighbour]) <= burstDistance) {
                        assigned[neighbour] = true
                        members.add(neighbour)
                    }
                    neighbour++
                }
            }
            if (members.size >= 2) groups.add(buildGroup(members.map { sorted[it] }))
        }
        return groups
            .map { it to it.members.maxOf { member -> member.item.captureTimeMillis } }
            .sortedWith(compareByDescending<Pair<SimilarGroup, Long>> { it.second }.thenBy { it.first.id })
            .map { it.first }
    }

    /** Keeps one copy (the one [KeeperPolicy] prefers) of byte-identical photos. */
    private fun withoutExactDuplicates(photos: List<MediaItem>): List<MediaItem> {
        val preferred = HashMap<String, MediaItem>()
        for (photo in photos) {
            val sha = photo.sha256 ?: continue
            val current = preferred[sha]
            if (current == null || KeeperPolicy.comparator.compare(photo, current) < 0) preferred[sha] = photo
        }
        if (preferred.isEmpty()) return photos
        return photos.filter { photo -> photo.sha256.let { it == null || preferred[it] === photo } }
    }

    private fun buildGroup(items: List<MediaItem>): SimilarGroup {
        val keeper = items.minWith(KEEPER_ORDER)
        val keeperHash = keeper.perceptualHash!!
        val others = items
            .filter { it !== keeper }
            .map { SimilarMember(it, PerceptualHash.similarityPercent(keeperHash, it.perceptualHash!!)) }
            .sortedWith(
                compareByDescending<SimilarMember> { it.similarityPercent }
                    .thenBy { it.item.captureTimeMillis }
                    .thenBy { it.item.id },
            )
        val members = ArrayList<SimilarMember>(items.size)
        members.add(SimilarMember(keeper, 100))
        members.addAll(others)
        val span = items.maxOf { it.captureTimeMillis } - items.minOf { it.captureTimeMillis }
        return SimilarGroup(
            id = keeper.id,
            members = members,
            suggestedKeeperId = keeper.id,
            isBurst = span <= config.burstSpanMillis,
        )
    }

    private companion object {
        /** Favourites first, then the sharpest (most pixels), then the largest file, then the earliest shot. */
        val KEEPER_ORDER: Comparator<MediaItem> = compareByDescending<MediaItem> { it.isFavorite }
            .thenByDescending { it.pixelCount }
            .thenByDescending { it.sizeBytes }
            .thenBy { it.captureTimeMillis }
            .thenBy { it.id }
    }
}
