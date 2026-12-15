package com.swarupchanda.cleora.domain.similarity

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BkTreeTest {
    private data class Entry(val name: String, val hash: Long)

    @Test
    fun `empty tree finds nothing`() {
        val tree = BkTree<Entry> { it.hash }
        assertEquals(0, tree.size)
        assertEquals(emptyList(), tree.search(0L, 64))
    }

    @Test
    fun `finds items within the distance, nearest first`() {
        val tree = BkTree<Entry> { it.hash }
        val a = Entry("a", 0b0000L)
        val b = Entry("b", 0b0001L)
        val c = Entry("c", 0b0111L)
        val d = Entry("d", 0b1111_1111L)
        listOf(d, c, b, a).forEach(tree::add)
        assertEquals(4, tree.size)
        assertEquals(listOf(a to 0, b to 1), tree.search(0L, 1))
        assertEquals(listOf(a to 0, b to 1, c to 3), tree.search(0L, 3))
        assertEquals(listOf(d to 0, c to 5), tree.search(0b1111_1111L, 5))
        assertEquals(emptyList(), tree.search(-1L, 10))
        assertEquals(emptyList(), tree.search(0L, -1))
    }

    @Test
    fun `duplicate hashes are all returned`() {
        val tree = BkTree<Entry> { it.hash }
        val copies = (1..5).map { Entry("copy$it", 0x0F0FL) }
        copies.forEach(tree::add)
        tree.add(Entry("other", 0x0F0EL))
        assertEquals(6, tree.size)
        assertEquals(copies.map { it to 0 }, tree.search(0x0F0FL, 0))
        assertEquals(6, tree.search(0x0F0FL, 1).size)
    }

    @Test
    fun `matches brute force on random hashes`() {
        val random = Random(1234)
        val entries = List(3_000) { Entry("e$it", random.nextLong()) }
        // Plant near neighbours so small radii have answers too.
        val planted = entries.take(200).mapIndexed { i, e -> Entry("p$i", e.hash xor (1L shl random.nextInt(64))) }
        val tree = BkTree<Entry> { it.hash }
        (entries + planted).forEach(tree::add)
        for (radius in listOf(0, 1, 4, 10, 18)) {
            repeat(25) {
                val query = if (it % 2 == 0) entries[random.nextInt(entries.size)].hash else random.nextLong()
                val expected = (entries + planted)
                    .map { e -> e to java.lang.Long.bitCount(e.hash xor query) }
                    .filter { (_, distance) -> distance <= radius }
                    .toSet()
                val actual = tree.search(query, radius)
                assertEquals(expected, actual.toSet(), "radius $radius")
                assertEquals(actual.size, actual.toSet().size, "no item is returned twice")
                assertTrue(actual.zipWithNext().all { (x, y) -> x.second <= y.second }, "sorted by distance")
            }
        }
    }

    @Test
    fun `chains of nodes are searched completely`() {
        // Single-bit hashes are all 2 apart, so each one becomes the child of the previous one.
        val tree = BkTree<Long> { it }
        repeat(200) { (0 until 64).forEach { bit -> tree.add(1L shl bit) } }
        assertEquals(64 * 200, tree.size)
        assertEquals(64 * 200, tree.search(1L, 2).size)
        assertEquals(List(200) { (1L shl 63) to 0 }, tree.search(1L shl 63, 0))
    }
}
