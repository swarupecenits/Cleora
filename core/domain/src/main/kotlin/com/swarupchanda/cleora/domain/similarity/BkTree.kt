package com.swarupchanda.cleora.domain.similarity

/**
 * Burkhard-Keller tree over 64-bit hashes with the Hamming metric. Items with identical hashes share
 * a node. Nodes live in flat arrays and both insertion and search are iterative, so deep trees cannot
 * overflow the stack.
 */
class BkTree<T>(private val hashOf: (T) -> Long) {
    private var nodeHashes = LongArray(INITIAL_CAPACITY)
    private var edgeDistances = IntArray(INITIAL_CAPACITY)
    private var firstChild = IntArray(INITIAL_CAPACITY)
    private var nextSibling = IntArray(INITIAL_CAPACITY)
    private var firstItem = IntArray(INITIAL_CAPACITY)
    private var lastItem = IntArray(INITIAL_CAPACITY)
    private var nodeCount = 0

    private val items = ArrayList<T>()
    private var nextItem = IntArray(INITIAL_CAPACITY)

    val size: Int get() = items.size

    fun add(item: T) {
        val hash = hashOf(item)
        val itemIndex = items.size
        items.add(item)
        if (itemIndex == nextItem.size) nextItem = nextItem.copyOf(itemIndex * 2)
        nextItem[itemIndex] = NONE

        if (nodeCount == 0) {
            newNode(hash, 0, itemIndex)
            return
        }
        var node = 0
        while (true) {
            val distance = java.lang.Long.bitCount(hash xor nodeHashes[node])
            if (distance == 0) {
                nextItem[lastItem[node]] = itemIndex
                lastItem[node] = itemIndex
                return
            }
            var child = firstChild[node]
            while (child != NONE && edgeDistances[child] != distance) child = nextSibling[child]
            if (child == NONE) {
                val created = newNode(hash, distance, itemIndex)
                nextSibling[created] = firstChild[node]
                firstChild[node] = created
                return
            }
            node = child
        }
    }

    /** Items whose hash is within [maxDistance] of [hash], paired with their distance, nearest first. */
    fun search(hash: Long, maxDistance: Int): List<Pair<T, Int>> {
        if (nodeCount == 0 || maxDistance < 0) return emptyList()
        val result = ArrayList<Pair<T, Int>>()
        var stack = IntArray(32)
        var top = 0
        stack[top++] = 0
        while (top > 0) {
            val node = stack[--top]
            val distance = java.lang.Long.bitCount(hash xor nodeHashes[node])
            if (distance <= maxDistance) {
                var item = firstItem[node]
                while (item != NONE) {
                    result.add(items[item] to distance)
                    item = nextItem[item]
                }
            }
            // Triangle inequality: only subtrees whose edge is within maxDistance of distance can match.
            val low = distance - maxDistance
            val high = distance + maxDistance
            var child = firstChild[node]
            while (child != NONE) {
                val edge = edgeDistances[child]
                if (edge in low..high) {
                    if (top == stack.size) stack = stack.copyOf(top * 2)
                    stack[top++] = child
                }
                child = nextSibling[child]
            }
        }
        result.sortBy { it.second }
        return result
    }

    private fun newNode(hash: Long, edgeDistance: Int, itemIndex: Int): Int {
        if (nodeCount == nodeHashes.size) grow()
        val node = nodeCount++
        nodeHashes[node] = hash
        edgeDistances[node] = edgeDistance
        firstChild[node] = NONE
        nextSibling[node] = NONE
        firstItem[node] = itemIndex
        lastItem[node] = itemIndex
        return node
    }

    private fun grow() {
        val capacity = nodeHashes.size * 2
        nodeHashes = nodeHashes.copyOf(capacity)
        edgeDistances = edgeDistances.copyOf(capacity)
        firstChild = firstChild.copyOf(capacity)
        nextSibling = nextSibling.copyOf(capacity)
        firstItem = firstItem.copyOf(capacity)
        lastItem = lastItem.copyOf(capacity)
    }

    private companion object {
        const val INITIAL_CAPACITY = 16
        const val NONE = -1
    }
}
