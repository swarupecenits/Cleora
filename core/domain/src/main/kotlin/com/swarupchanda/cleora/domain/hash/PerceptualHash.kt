package com.swarupchanda.cleora.domain.hash

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** 64-bit perceptual image hashes computed from small grayscale samples. */
object PerceptualHash {
    /** Width and height of the luma sample [pHash] expects. */
    const val SAMPLE_SIZE = 32

    private const val HASH_SIZE = 8
    private const val PIXELS = SAMPLE_SIZE * SAMPLE_SIZE
    private const val D_HASH_WIDTH = HASH_SIZE + 1

    // Coefficients near the median of a flat image differ only by rounding noise; treat them as equal.
    private const val EPSILON = 1e-6

    // cos((2x + 1) * u * PI / 2N) for the 8 lowest frequencies u, the only ones the hash keeps.
    private val COSINES = DoubleArray(HASH_SIZE * SAMPLE_SIZE) { index ->
        val u = index / SAMPLE_SIZE
        val x = index % SAMPLE_SIZE
        cos((2 * x + 1) * u * PI / (2 * SAMPLE_SIZE))
    }

    /** ITU-R BT.601 luma (0..255) of an ARGB color; alpha is ignored. */
    fun lumaOf(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114 + 500) / 1000
    }

    fun lumaFromArgb(pixels: IntArray): IntArray = IntArray(pixels.size) { lumaOf(pixels[it]) }

    /**
     * DCT-based hash of a [SAMPLE_SIZE] x [SAMPLE_SIZE] row-major luma sample. Bit `v * 8 + u` is set when
     * DCT coefficient (v, u) of the top-left 8x8 block is above the median of that block's AC coefficients.
     */
    fun pHash(luma: IntArray): Long {
        require(luma.size == PIXELS) { "Expected $PIXELS luma values, got ${luma.size}" }
        // Separable 2-D DCT-II: transform rows first, then columns, keeping only the 8 lowest frequencies.
        val rows = DoubleArray(SAMPLE_SIZE * HASH_SIZE)
        for (y in 0 until SAMPLE_SIZE) {
            val rowStart = y * SAMPLE_SIZE
            for (u in 0 until HASH_SIZE) {
                val cosStart = u * SAMPLE_SIZE
                var sum = 0.0
                for (x in 0 until SAMPLE_SIZE) sum += luma[rowStart + x] * COSINES[cosStart + x]
                rows[y * HASH_SIZE + u] = sum
            }
        }
        val coefficients = DoubleArray(HASH_SIZE * HASH_SIZE)
        for (v in 0 until HASH_SIZE) {
            val cosStart = v * SAMPLE_SIZE
            for (u in 0 until HASH_SIZE) {
                var sum = 0.0
                for (y in 0 until SAMPLE_SIZE) sum += COSINES[cosStart + y] * rows[y * HASH_SIZE + u]
                coefficients[v * HASH_SIZE + u] = sum
            }
        }
        val ac = coefficients.copyOfRange(1, coefficients.size)
        ac.sort()
        val median = ac[ac.size / 2]
        var hash = 0L
        for (i in coefficients.indices) {
            if (coefficients[i] > median + EPSILON) hash = hash or (1L shl i)
        }
        return hash
    }

    /** Gradient hash of a 9 x 8 row-major luma sample: bit set when a pixel is brighter than its right neighbour. */
    fun dHash(luma9x8: IntArray): Long {
        require(luma9x8.size == D_HASH_WIDTH * HASH_SIZE) { "Expected ${D_HASH_WIDTH * HASH_SIZE} luma values, got ${luma9x8.size}" }
        var hash = 0L
        var bit = 0
        for (row in 0 until HASH_SIZE) {
            val rowStart = row * D_HASH_WIDTH
            for (column in 0 until HASH_SIZE) {
                if (luma9x8[rowStart + column] > luma9x8[rowStart + column + 1]) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    fun hamming(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** 0..100, where 100 means identical hashes. */
    fun similarityPercent(a: Long, b: Long): Int = ((64 - hamming(a, b)) * 100 / 64.0).roundToInt()
}
