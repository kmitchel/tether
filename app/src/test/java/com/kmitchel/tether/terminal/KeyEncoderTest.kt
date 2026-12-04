package com.kmitchel.tether.terminal

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class KeyEncoderTest {

    @Test
    fun `encodes ctrl combinations`() {
        assertArrayEquals(byteArrayOf(0x03), KeyEncoder.encodeText("c", ctrl = true))
        assertArrayEquals(byteArrayOf(0x04), KeyEncoder.encodeText("D", ctrl = true))
        assertArrayEquals(byteArrayOf(0x1B, 0x03), KeyEncoder.encodeText("c", ctrl = true, alt = true))
    }

    @Test
    fun `encodes alt prefix for regular text`() {
        assertArrayEquals(
            byteArrayOf(0x1B, 'x'.code.toByte()),
            KeyEncoder.encodeText("x", alt = true),
        )
    }

    @Test
    fun `encodes arrow keys in normal and application cursor mode`() {
        assertArrayEquals(
            "\u001B[A".toByteArray(Charsets.US_ASCII),
            KeyEncoder.encodeSpecialKey(KeyEncoder.SpecialKey.UP, applicationCursorKeys = false),
        )
        assertArrayEquals(
            "\u001BOA".toByteArray(Charsets.US_ASCII),
            KeyEncoder.encodeSpecialKey(KeyEncoder.SpecialKey.UP, applicationCursorKeys = true),
        )
        assertArrayEquals(
            "\u001B[1;5C".toByteArray(Charsets.US_ASCII),
            KeyEncoder.encodeSpecialKey(KeyEncoder.SpecialKey.RIGHT, ctrl = true),
        )
    }
}
