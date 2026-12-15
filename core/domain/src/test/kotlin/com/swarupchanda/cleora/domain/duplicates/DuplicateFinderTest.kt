package com.swarupchanda.cleora.domain.duplicates

import com.swarupchanda.cleora.domain.media
import com.swarupchanda.cleora.domain.model.MediaSource
import kotlin.test.Test
import kotlin.test.assertEquals

class DuplicateFinderTest {
    private data class Blob(val name: String, val size: Long, val hash: String?)

    @Test
    fun `size collisions keep same-size groups at or above the minimum`() {
        val items = listOf(
            Blob("a", 100, null),
            Blob("b", 100, null),
            Blob("c", 200, null),
            Blob("d", 50, null),
            Blob("e", 50, null),
            Blob("f", 99, null),
            Blob("g", 100, null),
        )
        val groups = DuplicateFinder.sizeCollisions(items, minSizeBytes = 100) { it.size }
        assertEquals(listOf(listOf("a", "b", "g")), groups.map { group -> group.map { it.name } })
        assertEquals(2, DuplicateFinder.sizeCollisions(items, minSizeBytes = 0) { it.size }.size)
        assertEquals(emptyList(), DuplicateFinder.sizeCollisions(emptyList<Blob>(), 0) { it.size })
    }

    @Test
    fun `refine splits by key and drops unkeyed items and singletons`() {
        val groups = listOf(
            listOf(Blob("a", 1, "x"), Blob("b", 1, "y"), Blob("c", 1, "x"), Blob("d", 1, null), Blob("e", 1, "y")),
            listOf(Blob("f", 2, "z"), Blob("g", 2, "w")),
            listOf(Blob("h", 3, null), Blob("i", 3, null)),
            listOf(Blob("j", 4, "k")),
        )
        val refined = DuplicateFinder.refine(groups) { it.hash }
        assertEquals(listOf(listOf("a", "c"), listOf("b", "e")), refined.map { group -> group.map { it.name } })
    }

    @Test
    fun `refine can chain cheap and expensive keys`() {
        val items = listOf(Blob("a", 10, "full1"), Blob("b", 10, "full1"), Blob("c", 10, "full2"), Blob("d", 20, "full1"))
        val bySize = DuplicateFinder.sizeCollisions(items, 1) { it.size }
        val byPrefix = DuplicateFinder.refine(bySize) { it.hash?.take(4) }
        val byHash = DuplicateFinder.refine(byPrefix) { it.hash }
        assertEquals(listOf(listOf("a", "b")), byHash.map { group -> group.map { it.name } })
    }

    @Test
    fun `groups media by content hash with the keeper first`() {
        val download = media(1, source = MediaSource.DOWNLOAD, sha256 = "aa", sizeBytes = 5_000)
        val camera = media(2, source = MediaSource.CAMERA, sha256 = "aa", sizeBytes = 5_000)
        val other = media(3, source = MediaSource.OTHER, sha256 = "aa", sizeBytes = 5_000)
        val unique = media(4, sha256 = "bb")
        val unhashed = media(5, sha256 = null)
        val unhashedTwin = media(6, sha256 = null)

        val groups = DuplicateFinder.groups(listOf(download, camera, other, unique, unhashed, unhashedTwin))
        assertEquals(1, groups.size)
        val group = groups.single()
        assertEquals("aa", group.hash)
        assertEquals(2, group.keeperId)
        assertEquals(listOf(2L, 3L, 1L), group.items.map { it.id })
        assertEquals(10_000, group.reclaimableBytes)
    }

    @Test
    fun `groups are sorted by reclaimable bytes`() {
        val small = listOf(media(1, sha256 = "s", sizeBytes = 100), media(2, sha256 = "s", sizeBytes = 100))
        val bigPair = listOf(media(3, sha256 = "b", sizeBytes = 1_000), media(4, sha256 = "b", sizeBytes = 1_000))
        val manySmall = (5L..10L).map { media(it, sha256 = "m", sizeBytes = 300) }
        val groups = DuplicateFinder.groups(small + bigPair + manySmall)
        assertEquals(listOf("m", "b", "s"), groups.map { it.hash })
        assertEquals(listOf(1_500L, 1_000L, 100L), groups.map { it.reclaimableBytes })
    }
}
