package com.swarupchanda.cleora.domain.util

/** Media durations as "0:42", "12:05" or "1:02:03". */
object DurationFormat {
    fun format(millis: Long): String {
        val totalSeconds = millis.coerceAtLeast(0) / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return buildString(8) {
            if (hours > 0) {
                append(hours).append(':')
                if (minutes < 10) append('0')
            }
            append(minutes).append(':')
            if (seconds < 10) append('0')
            append(seconds)
        }
    }
}
