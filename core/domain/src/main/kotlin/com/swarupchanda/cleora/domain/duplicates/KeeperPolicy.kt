package com.swarupchanda.cleora.domain.duplicates

import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaSource

/** Decides which copy of byte-identical media is most worth keeping. */
object KeeperPolicy {
    /** Orders copies from most to least worth keeping. */
    val comparator: Comparator<MediaItem> = compareByDescending<MediaItem> { it.isFavorite }
        .thenBy { sourceRank(it) }
        .thenBy { it.dateAddedMillis }
        .thenBy { it.relativePath.length }
        .thenBy { it.id }

    fun chooseKeeper(items: List<MediaItem>): MediaItem {
        require(items.isNotEmpty()) { "Cannot choose a keeper from an empty list" }
        return items.minWith(comparator)
    }

    private fun sourceRank(item: MediaItem): Int = when (item.source) {
        MediaSource.CAMERA -> 0
        MediaSource.OTHER -> 1
        MediaSource.SCREENSHOT, MediaSource.SCREEN_RECORDING -> 2
        MediaSource.DOWNLOAD -> 3
        MediaSource.MESSAGING -> when {
            item.messaging?.isSent == true -> 5
            item.messaging?.isHidden == true -> 6
            else -> 4
        }
    }
}
