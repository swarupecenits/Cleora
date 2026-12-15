package com.swarupchanda.cleora.domain.util

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class ByteFormatTest {
    private fun format(bytes: Long) = ByteFormat.format(bytes, Locale.US)

    @Test
    fun `bytes below one kilobyte`() {
        assertEquals("0 B", format(0))
        assertEquals("512 B", format(512))
        assertEquals("999 B", format(999))
    }

    @Test
    fun `negative sizes are treated as zero`() {
        assertEquals("0 B", format(-1))
        assertEquals("0 B", format(Long.MIN_VALUE))
    }

    @Test
    fun `decimal units with one decimal below 100`() {
        assertEquals("1 KB", format(1_000))
        assertEquals("1.5 KB", format(1_500))
        assertEquals("12.3 MB", format(12_300_000))
        assertEquals("99.9 MB", format(99_940_000))
        assertEquals("1.4 GB", format(1_400_000_000))
        assertEquals("2 GB", format(2_000_000_000))
        assertEquals("1.2 TB", format(1_200_000_000_000))
    }

    @Test
    fun `no decimals from 100`() {
        assertEquals("100 MB", format(99_960_000))
        assertEquals("100 MB", format(100_000_000))
        assertEquals("256 GB", format(256_000_000_000))
        assertEquals("512 GB", format(512_400_000_000))
    }

    @Test
    fun `rounding up to the next unit`() {
        assertEquals("1 MB", format(999_999))
        assertEquals("1 GB", format(999_600_000))
        assertEquals("999 KB", format(999_400))
    }

    @Test
    fun `terabytes are the largest unit`() {
        assertEquals("1500 TB", format(1_500_000_000_000_000))
        assertEquals("9223372 TB", format(Long.MAX_VALUE))
    }

    @Test
    fun `split returns number and unit`() {
        assertEquals("1.4" to "GB", ByteFormat.split(1_400_000_000, Locale.US))
        assertEquals("512" to "B", ByteFormat.split(512, Locale.US))
    }

    @Test
    fun `uses the locale decimal separator`() {
        assertEquals("1,4 GB", ByteFormat.format(1_400_000_000, Locale.GERMANY))
        assertEquals("2 GB", ByteFormat.format(2_000_000_000, Locale.GERMANY))
    }
}
