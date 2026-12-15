package com.swarupchanda.cleora.domain.util

object Hex {
    private val DIGITS = "0123456789abcdef".toCharArray()

    /** Lower-case hexadecimal representation of [bytes]. */
    fun encode(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val value = bytes[i].toInt() and 0xFF
            out[i * 2] = DIGITS[value ushr 4]
            out[i * 2 + 1] = DIGITS[value and 0x0F]
        }
        return String(out)
    }
}
