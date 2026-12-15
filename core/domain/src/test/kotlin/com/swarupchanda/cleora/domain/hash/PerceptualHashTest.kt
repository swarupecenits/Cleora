package com.swarupchanda.cleora.domain.hash

import java.util.Random
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PerceptualHashTest {
    private val renderSize = 128
    private val size = PerceptualHash.SAMPLE_SIZE

    @Test
    fun `luma follows BT601 weights and ignores alpha`() {
        assertEquals(255, PerceptualHash.lumaOf(0xFFFFFFFF.toInt()))
        assertEquals(255, PerceptualHash.lumaOf(0x00FFFFFF))
        assertEquals(0, PerceptualHash.lumaOf(0xFF000000.toInt()))
        assertEquals(76, PerceptualHash.lumaOf(0xFFFF0000.toInt()))
        assertEquals(150, PerceptualHash.lumaOf(0xFF00FF00.toInt()))
        assertEquals(29, PerceptualHash.lumaOf(0xFF0000FF.toInt()))
        assertEquals(
            listOf(255, 0, 128),
            PerceptualHash.lumaFromArgb(intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF808080.toInt())).toList(),
        )
    }

    @Test
    fun `hamming distance and similarity`() {
        assertEquals(0, PerceptualHash.hamming(0x1234L, 0x1234L))
        assertEquals(64, PerceptualHash.hamming(0L, -1L))
        assertEquals(3, PerceptualHash.hamming(0b1011L, 0L))
        assertEquals(100, PerceptualHash.similarityPercent(42L, 42L))
        assertEquals(0, PerceptualHash.similarityPercent(0L, -1L))
        assertEquals(98, PerceptualHash.similarityPercent(0L, 1L))
        assertEquals(50, PerceptualHash.similarityPercent(0L, 0xFFFFFFFFL))
        assertEquals(84, PerceptualHash.similarityPercent(0L, 0x3FFL))
    }

    @Test
    fun `identical images have identical hashes`() {
        for (scene in scenes) {
            val luma = sample(scene)
            assertEquals(PerceptualHash.pHash(luma), PerceptualHash.pHash(luma.copyOf()))
        }
    }

    @Test
    fun `flat images only set the DC bit`() {
        assertEquals(1L, PerceptualHash.pHash(IntArray(size * size) { 128 }))
        assertEquals(0L, PerceptualHash.pHash(IntArray(size * size)))
    }

    @Test
    fun `half of the AC bits are set`() {
        for (scene in scenes) {
            val hash = PerceptualHash.pHash(sample(scene))
            assertEquals(31, java.lang.Long.bitCount(hash ushr 1), "AC bits above the median")
            assertEquals(1L, hash and 1L, "DC bit")
        }
    }

    @Test
    fun `brightness and contrast changes keep hashes close`() {
        for (scene in scenes) {
            val original = PerceptualHash.pHash(sample(scene))
            val brighter = PerceptualHash.pHash(sample(scene) { it * 1.1 + 12 })
            val darker = PerceptualHash.pHash(sample(scene) { it * 0.85 - 10 })
            assertTrue(PerceptualHash.hamming(original, brighter) <= 6, "brighter: ${PerceptualHash.hamming(original, brighter)}")
            assertTrue(PerceptualHash.hamming(original, darker) <= 6, "darker: ${PerceptualHash.hamming(original, darker)}")
        }
    }

    @Test
    fun `small noise keeps hashes close`() {
        for (scene in scenes) {
            val original = PerceptualHash.pHash(sample(scene))
            for (seed in 1L..10L) {
                val random = Random(seed)
                val noisy = PerceptualHash.pHash(sample(scene) { it + random.nextGaussian() * 8 })
                assertTrue(PerceptualHash.hamming(original, noisy) <= 6, "noise: ${PerceptualHash.hamming(original, noisy)}")
            }
        }
    }

    @Test
    fun `slight blur keeps hashes close`() {
        for (scene in scenes) {
            val original = PerceptualHash.pHash(sample(scene))
            val blurred = PerceptualHash.pHash(downsample(boxBlur(render(scene), radius = 2)))
            assertTrue(PerceptualHash.hamming(original, blurred) <= 6, "blur: ${PerceptualHash.hamming(original, blurred)}")
        }
    }

    @Test
    fun `unrelated images are far apart`() {
        val hashes = scenes.map { PerceptualHash.pHash(sample(it)) }
        for (i in hashes.indices) {
            for (j in i + 1 until hashes.size) {
                val distance = PerceptualHash.hamming(hashes[i], hashes[j])
                assertTrue(distance >= 20, "scenes $i and $j are only $distance apart")
            }
        }
    }

    @Test
    fun `pHash requires a full sample`() {
        assertFailsWith<IllegalArgumentException> { PerceptualHash.pHash(IntArray(31 * 32)) }
    }

    @Test
    fun `dHash compares horizontal neighbours`() {
        val falling = IntArray(72) { 255 - (it % 9) * 20 }
        val rising = IntArray(72) { (it % 9) * 20 }
        assertEquals(-1L, PerceptualHash.dHash(falling))
        assertEquals(0L, PerceptualHash.dHash(rising))
        // Only row 2, column 3 is brighter than its right neighbour.
        val single = IntArray(72) { (it % 9) * 20 }.also { it[2 * 9 + 3] = 250 }
        assertEquals(1L shl (2 * 8 + 3), PerceptualHash.dHash(single))
        assertFailsWith<IllegalArgumentException> { PerceptualHash.dHash(IntArray(64)) }
    }

    @Test
    fun `dHash tolerates brightness changes`() {
        for (scene in scenes) {
            val original = PerceptualHash.dHash(sample9x8(scene))
            val brighter = PerceptualHash.dHash(sample9x8(scene) { it * 1.1 + 12 })
            assertTrue(PerceptualHash.hamming(original, brighter) <= 6)
        }
    }

    // --- Synthetic scenes, rendered at 128x128 and area-averaged like a decoded thumbnail. ---

    private val scenes: List<(Double, Double) -> Double> = listOf(
        // Diagonal gradient with a bright disc and a dark bar.
        { x, y ->
            var v = 40 + 120 * (x + y) / 2
            if (hypot(x - 0.3, y - 0.4) < 0.18) v = 235.0
            if (x in 0.55..0.9 && y in 0.65..0.8) v = 15.0
            v
        },
        // Sky over a dark horizon with a sun.
        { x, y ->
            var v = if (y < 0.55 + 0.08 * sin(x * 2 * PI)) 200 - 80 * y else 50 + 30 * x
            if (hypot(x - 0.75, y - 0.2) < 0.1) v = 255.0
            v
        },
        // Portrait-like: dark background, bright oval slightly left of the centre.
        { x, y ->
            val dx = (x - 0.44) / 0.28
            val dy = (y - 0.45) / 0.38
            if (dx * dx + dy * dy < 1) 210 - 60 * y + 20 * x else 30 + 20 * y + 25 * x
        },
        // Document-like: white page with dark text lines.
        { x, y ->
            val line = ((y - 0.1) / 0.08).toInt()
            val inText = y in 0.1..0.85 && ((y - 0.1) % 0.08) < 0.035 && x in 0.1..(0.9 - (line % 3) * 0.15)
            if (inText) 40.0 else 245.0
        },
        // Diagonal stripes over a gradient, with a dark disc.
        { x, y ->
            if (hypot(x - 0.65, y - 0.3) < 0.15) 20.0 else 100 + 60 * sin((x * 2 + y * 1.3) * 2 * PI) + 60 * x * y
        },
        // Coarse random blocks (fixed seed).
        run {
            val random = Random(42)
            val blocks = Array(5) { DoubleArray(5) { 20 + random.nextDouble() * 215 } };
            { x: Double, y: Double -> blocks[(y * 5).toInt().coerceAtMost(4)][(x * 5).toInt().coerceAtMost(4)] }
        },
    )

    private fun render(scene: (Double, Double) -> Double, transform: (Double) -> Double = { it }): DoubleArray =
        DoubleArray(renderSize * renderSize) { index ->
            val x = (index % renderSize + 0.5) / renderSize
            val y = (index / renderSize + 0.5) / renderSize
            transform(scene(x, y)).coerceIn(0.0, 255.0)
        }

    private fun downsample(image: DoubleArray, width: Int = size, height: Int = size): IntArray {
        val luma = IntArray(width * height)
        for (ty in 0 until height) {
            for (tx in 0 until width) {
                val x0 = tx * renderSize / width
                val x1 = (tx + 1) * renderSize / width
                val y0 = ty * renderSize / height
                val y1 = (ty + 1) * renderSize / height
                var sum = 0.0
                for (y in y0 until y1) for (x in x0 until x1) sum += image[y * renderSize + x]
                luma[ty * width + tx] = (sum / ((x1 - x0) * (y1 - y0))).roundToInt().coerceIn(0, 255)
            }
        }
        return luma
    }

    private fun sample(scene: (Double, Double) -> Double, transform: (Double) -> Double = { it }): IntArray =
        downsample(render(scene, transform))

    private fun sample9x8(scene: (Double, Double) -> Double, transform: (Double) -> Double = { it }): IntArray =
        downsample(render(scene, transform), width = 9, height = 8)

    private fun boxBlur(image: DoubleArray, radius: Int): DoubleArray {
        val out = DoubleArray(image.size)
        for (y in 0 until renderSize) {
            for (x in 0 until renderSize) {
                var sum = 0.0
                var count = 0
                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        val sx = x + dx
                        val sy = y + dy
                        if (sx in 0 until renderSize && sy in 0 until renderSize) {
                            sum += image[sy * renderSize + sx]
                            count++
                        }
                    }
                }
                out[y * renderSize + x] = sum / count
            }
        }
        return out
    }
}
