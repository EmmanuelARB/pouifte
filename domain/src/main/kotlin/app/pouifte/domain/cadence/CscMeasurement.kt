package app.pouifte.domain.cadence

/** Cumulative crank counters of a BLE Cycling Speed and Cadence Measurement (0x2A5B). */
data class CrankData(
    /** Cumulative crank revolutions, uint16, wraps. */
    val revolutions: Int,
    /** Time of the last crank event, in 1/1024 s, uint16, wraps. */
    val eventTime: Int,
)

data class CscSample(
    /** Cumulative wheel revolutions (uint32) and last wheel event time (1/1024 s), or null. */
    val wheelRevolutions: Long?,
    val wheelEventTime: Int?,
    val crank: CrankData?,
)

/**
 * Parses a CSC Measurement. Flags: bit 0 = wheel data (uint32 revs + uint16 time), bit 1 = crank
 * data (uint16 revs + uint16 time). Returns null when the payload is shorter than its flags say.
 */
fun parseCscMeasurement(bytes: ByteArray): CscSample? {
    if (bytes.isEmpty()) return null
    val flags = bytes[0].toInt() and 0xFF
    var i = 1
    fun u8(o: Int) = bytes[o].toInt() and 0xFF
    fun u16(o: Int) = u8(o) or (u8(o + 1) shl 8)
    var wheelRevs: Long? = null
    var wheelTime: Int? = null
    var crank: CrankData? = null
    if (flags and 0x01 != 0) {
        if (bytes.size < i + 6) return null
        wheelRevs = u16(i).toLong() or (u16(i + 2).toLong() shl 16)
        wheelTime = u16(i + 4)
        i += 6
    }
    if (flags and 0x02 != 0) {
        if (bytes.size < i + 4) return null
        crank = CrankData(u16(i), u16(i + 2))
    }
    return CscSample(wheelRevs, wheelTime, crank)
}

/**
 * Turns successive crank counters into rpm. The sensor repeats the last event time while the
 * cranks are still, so an unchanged event time means "no new event": [update] returns null and
 * the caller decides when silence means zero (see [STILL_AFTER_MS]).
 */
class CadenceCalculator(private val maxRpm: Int = 250) {
    private var previous: CrankData? = null

    /** rpm for the interval ending at [crank], or null when there is no new event or the value is implausible. */
    fun update(crank: CrankData): Int? {
        val prev = previous
        previous = crank
        if (prev == null) return null
        val dT = (crank.eventTime - prev.eventTime) and 0xFFFF
        if (dT == 0) return null
        val dRevs = (crank.revolutions - prev.revolutions) and 0xFFFF
        val rpm = dRevs * 60.0 * 1024.0 / dT
        return if (rpm > maxRpm) null else rpm.toInt()
    }

    fun reset() {
        previous = null
    }

    companion object {
        /** No new crank event for this long: the rider is not pedalling. */
        const val STILL_AFTER_MS = 2_500L
    }
}
