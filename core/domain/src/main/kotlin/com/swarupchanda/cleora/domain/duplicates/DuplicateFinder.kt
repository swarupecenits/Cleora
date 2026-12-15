package com.swarupchanda.cleora.domain.duplicates

import com.swarupchanda.cleora.domain.model.DuplicateGroup
import com.swarupchanda.cleora.domain.model.MediaItem

/**
 * Duplicate detection narrows candidates in cheap-to-expensive stages: equal sizes first, then any
 * finer keys (partial hashes, full SHA-256) computed only for the survivors of the previous stage.
 */
object DuplicateFinder {
    /** Groups of at least two items sharing the same size, ignoring items smaller than [minSizeBytes]. */
    fun <T> sizeCollisions(items: List<T>, minSizeBytes: Long, sizeOf: (T) -> Long): List<List<T>> {
        val bySize = LinkedHashMap<Long, MutableList<T>>()
        for (item in items) {
            val size = sizeOf(item)
            if (size < minSizeBytes) continue
            bySize.getOrPut(size) { ArrayList(2) }.add(item)
        }
        return bySize.values.filter { it.size >= 2 }
    }

    /** Splits each group by [keyOf], dropping items without a key and groups left with a single item. */
    fun <T, K : Any> refine(groups: List<List<T>>, keyOf: (T) -> K?): List<List<T>> {
        val refined = ArrayList<List<T>>()
        for (group in groups) {
            if (group.size < 2) continue
            val byKey = LinkedHashMap<K, MutableList<T>>()
            for (item in group) {
                val key = keyOf(item) ?: continue
                byKey.getOrPut(key) { ArrayList(2) }.add(item)
            }
            for (subGroup in byKey.values) if (subGroup.size >= 2) refined.add(subGroup)
        }
        return refined
    }

    /** Byte-identical media grouped by SHA-256, keeper first, largest reclaimable space first. */
    fun groups(items: List<MediaItem>): List<DuplicateGroup> {
        val byHash = LinkedHashMap<String, MutableList<MediaItem>>()
        for (item in items) {
            val hash = item.sha256 ?: continue
            byHash.getOrPut(hash) { ArrayList(2) }.add(item)
        }
        val groups = ArrayList<Pair<DuplicateGroup, Long>>()
        for ((hash, copies) in byHash) {
            if (copies.size < 2) continue
            copies.sortWith(KeeperPolicy.comparator)
            val group = DuplicateGroup(hash = hash, items = copies, keeperId = copies[0].id)
            groups.add(group to group.reclaimableBytes)
        }
        groups.sortWith(compareByDescending<Pair<DuplicateGroup, Long>> { it.second }.thenBy { it.first.hash })
        return groups.map { it.first }
    }
}
