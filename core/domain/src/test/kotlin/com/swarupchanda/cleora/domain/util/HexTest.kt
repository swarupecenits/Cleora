package com.swarupchanda.cleora.domain.util

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals

class HexTest {
    @Test
    fun `encodes lower-case with leading zeros`() {
        assertEquals("", Hex.encode(ByteArray(0)))
        assertEquals("000fa0ff7f80", Hex.encode(byteArrayOf(0x00, 0x0F, 0xA0.toByte(), 0xFF.toByte(), 0x7F, 0x80.toByte())))
    }

    @Test
    fun `encodes a SHA-256 digest`() {
        val digest = MessageDigest.getInstance("SHA-256").digest("abc".toByteArray())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Hex.encode(digest))
    }
}
