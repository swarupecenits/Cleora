package com.swarupchanda.cleora.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals

class DurationFormatTest {
    @Test
    fun `minutes and seconds`() {
        assertEquals("0:00", DurationFormat.format(0))
        assertEquals("0:00", DurationFormat.format(999))
        assertEquals("0:42", DurationFormat.format(42_000))
        assertEquals("0:42", DurationFormat.format(42_999))
        assertEquals("1:00", DurationFormat.format(60_000))
        assertEquals("12:05", DurationFormat.format(725_000))
        assertEquals("59:59", DurationFormat.format(3_599_000))
    }

    @Test
    fun `hours pad minutes and seconds`() {
        assertEquals("1:00:00", DurationFormat.format(3_600_000))
        assertEquals("1:02:03", DurationFormat.format(3_723_000))
        assertEquals("25:10:00", DurationFormat.format(90_600_000))
    }

    @Test
    fun `negative durations are zero`() {
        assertEquals("0:00", DurationFormat.format(-5_000))
    }
}
