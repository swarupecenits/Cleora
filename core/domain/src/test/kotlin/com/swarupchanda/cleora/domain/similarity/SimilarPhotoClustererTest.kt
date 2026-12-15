package com.swarupchanda.cleora.domain.similarity

import com.swarupchanda.cleora.domain.media
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.MessagingBucket
import com.swarupchanda.cleora.domain.model.MessagingInfo
import com.swarupchanda.cleora.domain.model.SimilarGroup
import com.swarupchanda.cleora.domain.model.SimilarSensitivity
import java.util.Random
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SimilarPhotoClustererTest {
    private val balanced = SimilarPhotoClusterer(SimilarConfig(maxDistance = SimilarSensitivity.BALANCED.maxDistance))
    private val base = 0x0123_4567_89AB_CDEFL
    private val unrelated = base xor 0x5555_5555_5555_5555L

    private fun flip(hash: Long, vararg bits: Int): Long = bits.fold(hash) { h, bit -> h xor (1L shl bit) }

    private fun photo(id: Long, hash: Long?, time: Long = id * 1_000, block: (MediaItem) -> MediaItem = { it }) =
        block(media(id, perceptualHash = hash, captureMillis = time))

    private fun List<SimilarGroup>.ids(): List<List<Long>> = map { group -> group.members.map { it.item.id } }

    @Test
    fun `empty and single inputs have no groups`() {
        assertEquals(emptyList(), balanced.cluster(emptyList()))
        assertEquals(emptyList(), balanced.cluster(listOf(photo(1, base))))
    }

    @Test
    fun `groups similar photos and leaves unrelated ones out`() {
        val groups = balanced.cluster(
            listOf(
                photo(1, base),
                photo(2, flip(base, 1, 2, 3)),
                photo(3, flip(base, 10, 11, 12, 13, 14, 15, 16, 17)),
                photo(4, unrelated),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(setOf(1L, 2L, 3L), groups[0].members.map { it.item.id }.toSet())
    }

    @Test
    fun `only images with a perceptual hash are clustered`() {
        val groups = balanced.cluster(
            listOf(
                photo(1, base),
                photo(2, base) { it.copy(kind = MediaKind.VIDEO) },
                photo(3, base) { it.copy(kind = MediaKind.AUDIO) },
                photo(4, null),
            ),
        )
        assertEquals(emptyList(), groups)
    }

    @Test
    fun `byte-identical copies collapse to the copy worth keeping`() {
        val camera = photo(1, base) { it.copy(sha256 = "same") }
        val whatsapp = photo(2, base) {
            it.copy(
                sha256 = "same",
                source = MediaSource.MESSAGING,
                messaging = MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.IMAGES),
            )
        }
        val similar = photo(3, flip(base, 5, 6)) { it.copy(sha256 = "other") }

        val groups = balanced.cluster(listOf(whatsapp, similar, camera))
        assertEquals(1, groups.size)
        assertEquals(setOf(1L, 3L), groups[0].members.map { it.item.id }.toSet())

        // Copies alone are duplicates, not similar photos.
        assertEquals(emptyList(), balanced.cluster(listOf(camera, whatsapp)))
    }

    @Test
    fun `burst shots may be slightly further apart`() {
        val leader = photo(1, base, time = 0)
        val burst = photo(2, flip(base, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), time = 5_000)
        val later = photo(3, flip(base, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31), time = 30_000)
        val tooFar = photo(4, flip(base, 40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54), time = 6_000)

        val groups = balanced.cluster(listOf(leader, burst, later, tooFar))
        assertEquals(listOf(setOf(1L, 2L)), groups.map { group -> group.members.map { it.item.id }.toSet() })

        val noBurst = SimilarPhotoClusterer(SimilarConfig(maxDistance = 10, burstExtraDistance = 0))
        assertEquals(emptyList(), noBurst.cluster(listOf(leader, burst)))
    }

    @Test
    fun `strict sensitivity needs closer hashes`() {
        val strict = SimilarPhotoClusterer(SimilarConfig(maxDistance = SimilarSensitivity.STRICT.maxDistance))
        val a = photo(1, base, time = 0)
        val b = photo(2, flip(base, 0, 1, 2, 3, 4, 5, 6, 7), time = 3_600_000)
        assertEquals(emptyList(), strict.cluster(listOf(a, b)))
        assertEquals(1, balanced.cluster(listOf(a, b)).size)
    }

    @Test
    fun `keeper prefers favourites, then pixels, then size, then earlier capture`() {
        fun keeperOf(vararg items: MediaItem) = balanced.cluster(items.toList()).single().suggestedKeeperId

        val small = photo(1, base) { it.copy(width = 100, height = 100) }
        val big = photo(2, flip(base, 1)) { it.copy(width = 4000, height = 3000) }
        assertEquals(2, keeperOf(small, big))
        assertEquals(1, keeperOf(small.copy(isFavorite = true), big))

        val light = photo(3, base) { it.copy(sizeBytes = 1_000) }
        val heavy = photo(4, flip(base, 1)) { it.copy(sizeBytes = 2_000) }
        assertEquals(4, keeperOf(light, heavy))

        val early = photo(5, base, time = 1_000)
        val late = photo(6, flip(base, 1), time = 2_000)
        assertEquals(5, keeperOf(late, early))
    }

    @Test
    fun `members are keeper first, then most similar, then earliest`() {
        val keeperHash = base
        val keeper = photo(10, keeperHash, time = 4_000) { it.copy(width = 8000, height = 6000) }
        val close = photo(11, flip(keeperHash, 0), time = 2_000)
        val farEarly = photo(12, flip(keeperHash, 1, 2, 3, 4), time = 1_000)
        val farLate = photo(13, flip(keeperHash, 5, 6, 7, 8), time = 3_000)

        val group = balanced.cluster(listOf(farLate, keeper, farEarly, close)).single()
        assertEquals(listOf(10L, 11L, 12L, 13L), group.members.map { it.item.id })
        assertEquals(listOf(100, 98, 94, 94), group.members.map { it.similarityPercent })
        assertEquals(10, group.id)
        assertEquals(10, group.suggestedKeeperId)
        assertTrue(group.isBurst)
    }

    @Test
    fun `burst flag needs every photo inside the burst span`() {
        val a = photo(1, base, time = 0)
        val b = photo(2, flip(base, 1), time = 59_000)
        assertTrue(balanced.cluster(listOf(a, b)).single().isBurst)
        val c = photo(3, flip(base, 2), time = 61_000)
        assertFalse(balanced.cluster(listOf(a, b, c)).single().isBurst)
    }

    @Test
    fun `groups are sorted by their newest photo`() {
        val day = 86_400_000L
        val other = unrelated
        val groups = balanced.cluster(
            listOf(
                photo(1, base, time = 1 * day),
                photo(2, flip(base, 1), time = 5 * day),
                photo(3, other, time = 2 * day),
                photo(4, flip(other, 1), time = 3 * day),
            ),
        )
        assertEquals(listOf(listOf(1L, 2L), listOf(3L, 4L)).map { it.toSet() }, groups.ids().map { it.toSet() })
    }

    @Test
    fun `matches a brute force reference of the leader clustering`() {
        val random = Random(2024)
        val scenes = LongArray(300) { random.nextLong() }
        val sceneTimes = LongArray(scenes.size) { random.nextLong(0, 365L * 86_400_000L) }
        val items = List(3_000) { i ->
            val scene = random.nextInt(scenes.size)
            var hash = scenes[scene]
            repeat(random.nextInt(17)) { hash = hash xor (1L shl random.nextInt(64)) }
            photo(i + 1L, hash, time = sceneTimes[scene] + random.nextInt(40) * 1_000L)
        }
        for (sensitivity in SimilarSensitivity.entries) {
            val config = SimilarConfig(maxDistance = sensitivity.maxDistance)
            val expected = referenceClusters(items, config)
            val actual = SimilarPhotoClusterer(config).cluster(items).map { group -> group.members.map { it.item.id }.toSet() }
            assertEquals(expected, actual.toSet(), sensitivity.name)
            assertEquals(actual.size, actual.toSet().size)
        }
    }

    /** The clustering rules applied literally, comparing every leader with every photo. */
    private fun referenceClusters(items: List<MediaItem>, config: SimilarConfig): Set<Set<Long>> {
        val sorted = items.sortedWith(compareBy<MediaItem> { it.captureTimeMillis }.thenBy { it.id })
        val assigned = HashSet<Long>()
        val groups = HashSet<Set<Long>>()
        for (leader in sorted) {
            if (!assigned.add(leader.id)) continue
            val members = mutableSetOf(leader.id)
            for (other in sorted) {
                if (other.id in assigned) continue
                val distance = java.lang.Long.bitCount(leader.perceptualHash!! xor other.perceptualHash!!)
                val inBurst = abs(other.captureTimeMillis - leader.captureTimeMillis) <= config.burstWindowMillis
                if (distance <= config.maxDistance || (inBurst && distance <= config.maxDistance + config.burstExtraDistance)) {
                    assigned.add(other.id)
                    members.add(other.id)
                }
            }
            if (members.size >= 2) groups.add(members)
        }
        return groups
    }

    @Test
    fun `handles a large library quickly`() {
        val random = Random(99)
        val items = ArrayList<MediaItem>()
        var id = 0L
        repeat(19_000) { items.add(photo(++id, random.nextLong(), time = random.nextLong(0, 5L * 365 * 86_400_000L))) }
        repeat(500) {
            val hash = random.nextLong()
            val time = random.nextLong(0, 5L * 365 * 86_400_000L)
            items.add(photo(++id, hash, time = time))
            items.add(photo(++id, flip(hash, random.nextInt(64), random.nextInt(64)), time = time + 2_000))
        }
        items.shuffle(random)

        val clusterer = SimilarPhotoClusterer(SimilarConfig(maxDistance = SimilarSensitivity.RELAXED.maxDistance))
        clusterer.cluster(items.take(5_000)) // warm up the JIT
        val start = System.nanoTime()
        val groups = clusterer.cluster(items)
        val elapsedMillis = (System.nanoTime() - start) / 1_000_000
        println("Clustered ${items.size} photos into ${groups.size} groups in $elapsedMillis ms")
        assertTrue(groups.size >= 500)
        assertTrue(elapsedMillis < 2_500, "took $elapsedMillis ms")
    }
}
