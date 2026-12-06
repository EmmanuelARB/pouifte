package app.pouifte.domain.hr

data class HeartRateSample(
    val bpm: Int,
    /** null when the strap does not report contact detection. */
    val sensorContact: Boolean?,
    val energyExpendedKj: Int?,
    /** RR intervals in milliseconds (raw / 1024 * 1000). */
    val rrIntervalsMs: List<Double>,
)

/**
 * Parses a BLE Heart Rate Measurement (characteristic 0x2A37).
 *
 * Byte 0 = flags:
 *  - bit 0 set -> heart rate is uint16 little-endian, else uint8.
 *  - bits 1-2 = sensor contact status: 0 or 1 -> not supported (null),
 *    2 -> supported but no contact (false), 3 -> contact (true).
 *  - bit 3 set -> energy expended present, uint16 LE, unit kJ.
 *  - bit 4 set -> RR intervals present, uint16 LE each, unit 1/1024 s.
 *
 * Returns null when the payload is too short for the fields its flags announce.
 */
fun parseHeartRateMeasurement(bytes: ByteArray): HeartRateSample? {
    if (bytes.isEmpty()) return null
    val flags = bytes[0].toInt() and 0xFF
    var i = 1

    fun remaining() = bytes.size - i

    fun readUint16Le(): Int {
        val low = bytes[i].toInt() and 0xFF
        val high = bytes[i + 1].toInt() and 0xFF
        i += 2
        return low or (high shl 8)
    }

    val bpm: Int =
        if (flags and 0x01 != 0) {
            if (remaining() < 2) return null
            readUint16Le()
        } else {
            if (remaining() < 1) return null
            val v = bytes[i].toInt() and 0xFF
            i += 1
            v
        }

    val sensorContact: Boolean? =
        when ((flags shr 1) and 0x03) {
            0, 1 -> null
            2 -> false
            else -> true
        }

    val energyExpendedKj: Int? =
        if (flags and 0x08 != 0) {
            if (remaining() < 2) return null
            readUint16Le()
        } else {
            null
        }

    val rrIntervalsMs: List<Double> =
        if (flags and 0x10 != 0) {
            if (remaining() < 2 || remaining() % 2 != 0) return null
            val intervals = ArrayList<Double>(remaining() / 2)
            while (remaining() >= 2) {
                val raw = readUint16Le()
                intervals.add(raw / 1024.0 * 1000.0)
            }
            intervals
        } else {
            emptyList()
        }

    return HeartRateSample(bpm, sensorContact, energyExpendedKj, rrIntervalsMs)
}
