package app.pouifte.domain.fit

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class FitCrcTest {
    /** Independent bit-by-bit CRC-16, reflected polynomial 0xA001, init 0 (CRC-16/ARC). */
    private fun bitwiseCrc(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): Int {
        var crc = 0
        for (i in from until to) {
            crc = crc xor (bytes[i].toInt() and 0xFF)
            repeat(8) {
                crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1
            }
        }
        return crc and 0xFFFF
    }

    @Test
    fun `agrees with bit-by-bit CRC-16 on small arrays`() {
        val arrays = listOf(
            ByteArray(0),
            byteArrayOf(0x00),
            byteArrayOf(0xFF.toByte()),
            byteArrayOf(0x0E.toByte(), 0x20, 0x27, 0x52),
            "123456789".toByteArray(Charsets.US_ASCII),
            byteArrayOf(0x2E, 0x46, 0x49, 0x54)
        )
        for (a in arrays) {
            assertEquals(bitwiseCrc(a), FitCrc.compute(a))
        }
    }

    @Test
    fun `agrees with bit-by-bit CRC-16 on 1000 pseudo-random bytes`() {
        val rnd = Random(42)
        val bytes = ByteArray(1000)
        rnd.nextBytes(bytes)
        assertEquals(bitwiseCrc(bytes), FitCrc.compute(bytes))
    }

    @Test
    fun `range variant agrees with bit-by-bit CRC-16 on sub-range`() {
        val rnd = Random(7)
        val bytes = ByteArray(300)
        rnd.nextBytes(bytes)
        assertEquals(bitwiseCrc(bytes, 10, 250), FitCrc.compute(bytes, 10, 250))
    }

    @Test
    fun `known CRC-16 ARC check value for 123456789`() {
        assertEquals(0xBB3D, FitCrc.compute("123456789".toByteArray(Charsets.US_ASCII)))
    }
}
