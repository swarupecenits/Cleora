package com.swarupchanda.cleora.domain.similarity

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class HammingIndexTest {
    private fun neighbours(index: HammingIndex, hash: Long, radius: Int): List<Pair<Int, Int>> {
        val found = ArrayList<Pair<Int, Int>>()
        index.forEachWithin(hash, radius) { i, distance -> found.add(i to distance) }
        return found
    }

    private fun bruteForce(hashes: LongArray, hash: Long, radius: Int): Set<Pair<Int, Int>> =
        hashes.indices
            .map { it to java.lang.Long.bitCount(hashes[it] xor hash) }
            .filter { it.second <= radius }
            .toSet()

    private fun hashes(size: Int, random: Random): LongArray {
        val hashes = LongArray(size) { random.nextLong() }
        // Near and exact copies so every radius has answers.
        for (i in 0 until size / 5) {
            hashes[size - 1 - i] = hashes[i] xor (1L shl random.nextInt(64)) xor (1L shl random.nextInt(64))
        }
        hashes[1] = hashes[0]
        return hashes
    }

    @Test
    fun `matches brute force for every planned and queried radius`() {
        val random = Random(5)
        for (size in listOf(10, 6_000)) {
            val hashes = hashes(size, random)
            for (planned in listOf(0, 6, 10, 14, 30)) {
                val index = HammingIndex(hashes, planned)
                for (radius in listOf(0, 1, 3, 6, 10, 14, 19, 40, 64)) {
                    repeat(10) { query ->
                        val hash = if (query % 2 == 0) hashes[random.nextInt(size)] else random.nextLong()
                        val found = neighbours(index, hash, radius)
                        assertEquals(found.size, found.toSet().size, "each hash is reported once")
                        assertEquals(bruteForce(hashes, hash, radius), found.toSet(), "size $size, planned $planned, radius $radius")
                    }
                }
            }
        }
    }

    @Test
    fun `negative radius finds nothing`() {
        val index = HammingIndex(LongArray(3_000) { it.toLong() }, 10)
        assertEquals(emptyList(), neighbours(index, 0L, -1))
        assertEquals(emptyList(), neighbours(HammingIndex(LongArray(0), 10), 0L, 64))
    }
}
