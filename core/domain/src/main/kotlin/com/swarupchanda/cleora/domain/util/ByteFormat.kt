package com.swarupchanda.cleora.domain.util

import java.util.Locale

/** Decimal (1000-based) byte sizes, matching how Android Settings reports storage. */
object ByteFormat {
    private val UNITS = arrayOf("KB", "MB", "GB", "TB")

    fun format(bytes: Long, locale: Locale = Locale.getDefault()): String {
        val (number, unit) = split(bytes, locale)
        return "$number $unit"
    }

    /** Number and unit separately, e.g. ("1.4", "GB"), for UIs that style them differently. */
    fun split(bytes: Long, locale: Locale = Locale.getDefault()): Pair<String, String> {
        val value = bytes.coerceAtLeast(0)
        if (value < 1000) return String.format(locale, "%d", value) to "B"
        var unit = 0
        var divisor = 1000.0
        while (true) {
            val scaled = value / divisor
            if (scaled < 99.95) {
                val tenths = Math.round(scaled * 10)
                val text = if (tenths % 10 == 0L) {
                    String.format(locale, "%d", tenths / 10)
                } else {
                    String.format(locale, "%.1f", tenths / 10.0)
                }
                return text to UNITS[unit]
            }
            val whole = Math.round(scaled)
            if (whole >= 1000 && unit < UNITS.lastIndex) {
                unit++
                divisor *= 1000.0
                continue
            }
            return String.format(locale, "%d", whole) to UNITS[unit]
        }
    }
}
