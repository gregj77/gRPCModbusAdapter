package com.gcs.gRPCModbusAdapter.functions.utils

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

internal class ByteArrayUtilsKtTest {

    @Test
    fun `(int) can convert valid byte array to int`() {

        val bytes = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val result = bytes.toInt(0)
        assertThat(result).isEqualTo(0x01020304)
    }

    @Test
    fun `(int) convert valid byte array with negative start index will throw`() {

        val bytes = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        assertThrows<IllegalArgumentException> { bytes.toInt(-1) }
    }

    @Test
    fun `(int) convert of too small byte array with valid start index will throw`() {

        val bytes = byteArrayOf(0x01, 0x02, 0x03)
        assertThrows<IllegalArgumentException> { bytes.toInt(1) }
    }

    @Test
    fun `(int) convert of valid byte array with too far start index will throw`() {

        val bytes = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05)
        assertThrows<IllegalArgumentException> { bytes.toInt(2) }
    }

    @Test
    fun `(short) can convert valid byte array to short`() {

        val bytes = byteArrayOf(0x01, 0x02)
        val result = bytes.toShort(0)
        assertThat(result).isEqualTo(0x0102)
    }

    @Test
    fun `(short) convert valid byte array with negative start index will throw`() {

        val bytes = byteArrayOf(0x01, 0x02)
        assertThrows<IllegalArgumentException> { bytes.toShort(-1) }
    }

    @Test
    fun `(short) convert of too small byte array with valid start index will throw`() {

        val bytes = byteArrayOf(0x01, 0x02)
        assertThrows<IllegalArgumentException> { bytes.toShort(1) }
    }

    @Test
    fun `(short) convert of valid byte array with too far start index will throw`() {

        val bytes = byteArrayOf(0x01, 0x02)
        assertThrows<IllegalArgumentException> { bytes.toInt(2) }
    }

    @Test
    fun `(uint16) can convert valid byte array to unsigned int`() {

        val bytes = byteArrayOf(0xC0.toByte(), 0x03)
        assertThat(bytes.toUInt16(0)).isEqualTo(0xC003)
    }

    @Test
    fun `(uint16) convert valid byte array with negative start index will throw`() {

        val bytes = byteArrayOf(0x01, 0x02)
        assertThrows<IllegalArgumentException> { bytes.toUInt16(-1) }
    }

    @Test
    fun `(uint16) convert of too small byte array with valid start index will throw`() {

        val bytes = byteArrayOf(0x01)
        assertThrows<IllegalArgumentException> { bytes.toUInt16(0) }
    }

    @Test
    fun `(hex) can convert byte array to spaced hex string`() {

        val bytes = byteArrayOf(0x4D, 0x10, 0x00, 0xC8.toByte())
        assertThat(bytes.toHexString()).isEqualTo("4d 10 00 c8")
    }
}