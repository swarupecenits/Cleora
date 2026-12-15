package com.swarupchanda.cleora.domain.similarity

/**
 * Multi-index hash table for radius queries over 64-bit hashes. The 64 bits are split into chunks and every
 * hash is filed under each chunk value; two hashes within distance r share at least one chunk within distance
 * r / chunks (pigeonhole), so a query only probes chunk values in that much smaller radius. Unlike a [BkTree],
 * whose pruning stops working once the radius is a noticeable fraction of 64 bits, this stays fast for
 * perceptual-hash radii. The chunk count is chosen for [plannedRadius] and the input size; when probing would
 * not beat a linear scan (small inputs, large radii) the index simply scans.
 */
internal class HammingIndex(private val hashes: LongArray, plannedRadius: Int) {
    private val chunkCount = chooseChunkCount(hashes.size, plannedRadius)
    private val plannedChunkRadius = if (chunkCount == 0) -1 else plannedRadius / chunkCount
    private val shifts = IntArray(chunkCount)
    private val widths = IntArray(chunkCount)
    private val chunkBits = LongArray(chunkCount)

    // Per chunk, buckets are stored contiguously: bucket k holds slots starts[k] until starts[k + 1], and each
    // slot keeps a copy of its hash so candidates are checked with sequential reads.
    private val bucketStarts: Array<IntArray>
    private val bucketIndices: Array<IntArray>
    private val bucketHashes: Array<LongArray>

    // Per chunk: probe masks ordered by bit count, and how many masks have at most k bits set.
    private val probeMasks: Array<IntArray>
    private val probeCounts: Array<IntArray>

    init {
        var shift = 0
        for (chunk in 0 until chunkCount) {
            shifts[chunk] = shift
            widths[chunk] = widthOf(chunk, chunkCount)
            chunkBits[chunk] = ((1L shl widths[chunk]) - 1) shl shift
            shift += widths[chunk]
        }
        bucketStarts = Array(chunkCount) { chunk ->
            val starts = IntArray((1 shl widths[chunk]) + 1)
            for (hash in hashes) starts[keyOf(hash, chunk) + 1]++
            for (key in 1 until starts.size) starts[key] += starts[key - 1]
            starts
        }
        bucketIndices = Array(chunkCount) { IntArray(hashes.size) }
        bucketHashes = Array(chunkCount) { LongArray(hashes.size) }
        for (chunk in 0 until chunkCount) {
            val nextSlot = bucketStarts[chunk].copyOf(bucketStarts[chunk].size - 1)
            for (index in hashes.indices) {
                val slot = nextSlot[keyOf(hashes[index], chunk)]++
                bucketIndices[chunk][slot] = index
                bucketHashes[chunk][slot] = hashes[index]
            }
        }
        val cache = HashMap<Int, Pair<IntArray, IntArray>>()
        val probes = Array(chunkCount) { cache.getOrPut(widths[it]) { masksUpTo(widths[it], plannedChunkRadius) } }
        probeMasks = Array(chunkCount) { probes[it].first }
        probeCounts = Array(chunkCount) { probes[it].second }
    }

    /** Calls [action] exactly once for every indexed hash within [maxDistance] of [hash]. */
    fun forEachWithin(hash: Long, maxDistance: Int, action: (index: Int, distance: Int) -> Unit) {
        if (maxDistance < 0) return
        val chunkRadius = if (chunkCount == 0) Int.MAX_VALUE else maxDistance / chunkCount
        if (chunkRadius > plannedChunkRadius) {
            for (index in hashes.indices) {
                val distance = java.lang.Long.bitCount(hash xor hashes[index])
                if (distance <= maxDistance) action(index, distance)
            }
            return
        }
        for (chunk in 0 until chunkCount) {
            val key = keyOf(hash, chunk)
            val starts = bucketStarts[chunk]
            val indices = bucketIndices[chunk]
            val values = bucketHashes[chunk]
            val masks = probeMasks[chunk]
            val probeCount = probeCounts[chunk][minOf(chunkRadius, widths[chunk])]
            for (probe in 0 until probeCount) {
                val bucket = key xor masks[probe]
                for (slot in starts[bucket] until starts[bucket + 1]) {
                    val difference = hash xor values[slot]
                    val distance = java.lang.Long.bitCount(difference)
                    if (distance <= maxDistance && isFirstMatchingChunk(difference, chunk, chunkRadius)) {
                        action(indices[slot], distance)
                    }
                }
            }
        }
    }

    // A match is reachable through every chunk within the chunk radius; report it only through the first.
    private fun isFirstMatchingChunk(difference: Long, chunk: Int, chunkRadius: Int): Boolean {
        for (earlier in 0 until chunk) {
            if (java.lang.Long.bitCount(difference and chunkBits[earlier]) <= chunkRadius) return false
        }
        return true
    }

    private fun keyOf(hash: Long, chunk: Int): Int = ((hash and chunkBits[chunk]) ushr shifts[chunk]).toInt()

    private companion object {
        const val MIN_INDEXED_SIZE = 256
        const val MIN_CHUNKS = 4 // keeps every chunk table at most 2^16 buckets
        const val MAX_CHUNKS = 16

        // Relative costs: probing a random bucket versus checking one hash read sequentially.
        const val PROBE_COST = 1.0
        const val CHECK_COST = 0.3

        fun widthOf(chunk: Int, chunkCount: Int): Int = 64 / chunkCount + if (chunk < 64 % chunkCount) 1 else 0

        /** Chunk count with the lowest estimated cost of one query per hash, or 0 when a linear scan is cheaper. */
        fun chooseChunkCount(size: Int, radius: Int): Int {
            if (size < MIN_INDEXED_SIZE || radius < 0) return 0
            var best = 0
            var bestCost = CHECK_COST * size * size
            for (chunkCount in MIN_CHUNKS..MAX_CHUNKS) {
                val chunkRadius = radius / chunkCount
                var cost = 0.0
                for (chunk in 0 until chunkCount) {
                    val buckets = (1 shl widthOf(chunk, chunkCount)).toDouble()
                    val probes = combinationsUpTo(widthOf(chunk, chunkCount), chunkRadius)
                    cost += size * probes * (PROBE_COST + CHECK_COST * size / buckets) + buckets + size
                }
                if (cost < bestCost) {
                    bestCost = cost
                    best = chunkCount
                }
            }
            return best
        }

        fun combinationsUpTo(n: Int, k: Int): Double {
            var total = 0.0
            var term = 1.0
            for (j in 0..minOf(k, n)) {
                if (j > 0) term = term * (n - j + 1) / j
                total += term
            }
            return total
        }

        /** [width]-bit masks with at most [radius] bits set, ordered by bit count, and prefix counts per bit count. */
        fun masksUpTo(width: Int, radius: Int): Pair<IntArray, IntArray> {
            val maxBits = minOf(radius, width)
            val masks = IntArray(combinationsUpTo(width, maxBits).toInt())
            val counts = IntArray(width + 1)
            var size = 1 // masks[0] = 0
            counts[0] = 1
            val limit = 1 shl width
            for (bits in 1..maxBits) {
                // Gosper's hack: every width-bit value with exactly `bits` bits set, in increasing order.
                var value = (1 shl bits) - 1
                while (value < limit) {
                    masks[size++] = value
                    val lowest = value and -value
                    val ripple = value + lowest
                    value = ripple or (((value xor ripple) ushr 2) / lowest)
                }
                counts[bits] = size
            }
            for (bits in maxBits + 1..width) counts[bits] = size
            return masks to counts
        }
    }
}
