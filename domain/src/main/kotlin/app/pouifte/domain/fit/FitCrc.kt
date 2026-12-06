package app.pouifte.domain.fit

/**
 * Garmin FIT CRC-16, computed nibble by nibble (low nibble first) with the
 * table given in the FIT SDK. Start value is 0.
 */
internal object FitCrc {
    private val TABLE = intArrayOf(
        0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
        0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400
    )

    fun compute(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): Int {
        var crc = 0
        for (i in from until to) {
            val b = bytes[i].toInt() and 0xFF
            crc = step(crc, TABLE[crc and 0xF], b and 0xF)
            crc = step(crc, TABLE[crc and 0xF], (b shr 4) and 0xF)
        }
        return crc and 0xFFFF
    }

    private fun step(crc: Int, tmp: Int, nibble: Int): Int =
        (((crc shr 4) and 0x0FFF) xor tmp xor TABLE[nibble]) and 0xFFFF
}
