package app.pouifte.spike.ble.protocol

/**
 * Decoded Cycling Power Measurement characteristic (Bluetooth UUID 0x2A63).
 *
 * All multi-byte fields are little-endian. Optional fields are null when the
 * corresponding flag bit is unset.
 *
 * Field units / resolutions:
 * - [power]: instantaneous power in watts (sint16, 1 W resolution; always present).
 * - [pedalBalancePercent]: pedal power balance in percent (uint8, 0.5 % resolution).
 * - [accumulatedTorque]: accumulated torque in newton-metres (uint16, 1/32 N·m resolution).
 * - [wheelRevs]: cumulative wheel revolutions (uint32, read unsigned).
 * - [wheelEventTime]: raw uint16 wheel event time, 1/2048 s resolution.
 * - [crankRevs]: cumulative crank revolutions (uint16).
 * - [crankEventTime]: raw uint16 crank event time, 1/1024 s resolution.
 * - [accumulatedEnergyKj]: accumulated energy in kilojoules (uint16, 1 kJ resolution).
 */
data class CyclingPowerMeasurement(
    val power: Int,
    val pedalBalancePercent: Double? = null,
    val accumulatedTorque: Double? = null,
    val wheelRevs: Long? = null,
    val wheelEventTime: Int? = null,
    val crankRevs: Int? = null,
    val crankEventTime: Int? = null,
    val accumulatedEnergyKj: Int? = null
)

private const val FLAG_PEDAL_BALANCE = 0x0001
private const val FLAG_ACCUMULATED_TORQUE = 0x0004
private const val FLAG_WHEEL_REVOLUTION_DATA = 0x0010
private const val FLAG_CRANK_REVOLUTION_DATA = 0x0020
private const val FLAG_EXTREME_FORCE_MAGNITUDES = 0x0040
private const val FLAG_EXTREME_TORQUE_MAGNITUDES = 0x0080
private const val FLAG_EXTREME_ANGLES = 0x0100
private const val FLAG_TOP_DEAD_SPOT_ANGLE = 0x0200
private const val FLAG_BOTTOM_DEAD_SPOT_ANGLE = 0x0400
private const val FLAG_ACCUMULATED_ENERGY = 0x0800

/**
 * Parses a Cycling Power Measurement payload (UUID 0x2A63).
 *
 * Returns null when the array is too short for the fields announced by the flags.
 * Fields present in the spec but not exposed by [CyclingPowerMeasurement]
 * (extreme force/torque magnitudes, extreme angles, dead spot angles) are
 * skipped: their byte counts still advance the cursor.
 */
fun parseCyclingPowerMeasurement(bytes: ByteArray): CyclingPowerMeasurement? {
    if (bytes.size < 4) return null // flags(2) + instantaneous power(2)
    val flags = bytes.u16LeAt(0)
    var offset = 2
    val power = bytes.s16LeAt(offset)
    offset += 2

    var pedalBalancePercent: Double? = null
    if (flags and FLAG_PEDAL_BALANCE != 0) {
        if (offset + 1 > bytes.size) return null
        pedalBalancePercent = bytes.u8At(offset) * 0.5
        offset += 1
    }

    var accumulatedTorque: Double? = null
    if (flags and FLAG_ACCUMULATED_TORQUE != 0) {
        if (offset + 2 > bytes.size) return null
        accumulatedTorque = bytes.u16LeAt(offset) / 32.0
        offset += 2
    }

    var wheelRevs: Long? = null
    var wheelEventTime: Int? = null
    if (flags and FLAG_WHEEL_REVOLUTION_DATA != 0) {
        if (offset + 6 > bytes.size) return null
        wheelRevs = bytes.u32LeAt(offset)
        wheelEventTime = bytes.u16LeAt(offset + 4)
        offset += 6
    }

    var crankRevs: Int? = null
    var crankEventTime: Int? = null
    if (flags and FLAG_CRANK_REVOLUTION_DATA != 0) {
        if (offset + 4 > bytes.size) return null
        crankRevs = bytes.u16LeAt(offset)
        crankEventTime = bytes.u16LeAt(offset + 2)
        offset += 4
    }

    val skipped = (if (flags and FLAG_EXTREME_FORCE_MAGNITUDES != 0) 4 else 0) + // max + min sint16
        (if (flags and FLAG_EXTREME_TORQUE_MAGNITUDES != 0) 4 else 0) + // max + min sint16
        (if (flags and FLAG_EXTREME_ANGLES != 0) 3 else 0) + // two packed uint12, not decoded
        (if (flags and FLAG_TOP_DEAD_SPOT_ANGLE != 0) 2 else 0) +
        (if (flags and FLAG_BOTTOM_DEAD_SPOT_ANGLE != 0) 2 else 0)
    if (offset + skipped > bytes.size) return null
    offset += skipped

    var accumulatedEnergyKj: Int? = null
    if (flags and FLAG_ACCUMULATED_ENERGY != 0) {
        if (offset + 2 > bytes.size) return null
        accumulatedEnergyKj = bytes.u16LeAt(offset)
    }

    return CyclingPowerMeasurement(
        power = power,
        pedalBalancePercent = pedalBalancePercent,
        accumulatedTorque = accumulatedTorque,
        wheelRevs = wheelRevs,
        wheelEventTime = wheelEventTime,
        crankRevs = crankRevs,
        crankEventTime = crankEventTime,
        accumulatedEnergyKj = accumulatedEnergyKj
    )
}

/**
 * Crank cadence in rpm between two crank revolution samples (raw uint16 counters,
 * event time at 1/1024 s resolution). Handles uint16 rollover of BOTH the
 * revolution counter and the event time counter (mod 65536). Returns null when
 * the time delta is 0 (no time elapsed, cadence undefined).
 */
fun cadenceRpm(prevRevs: Int, prevTime: Int, revs: Int, time: Int): Double? {
    val revDelta = (revs - prevRevs + 65536) % 65536
    val timeDelta = (time - prevTime + 65536) % 65536
    if (timeDelta == 0) return null
    val seconds = timeDelta / 1024.0
    return revDelta * 60.0 / seconds
}
