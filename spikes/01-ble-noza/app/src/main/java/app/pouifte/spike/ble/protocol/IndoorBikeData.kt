package app.pouifte.spike.ble.protocol

/**
 * Decoded Indoor Bike Data characteristic (FTMS, Bluetooth UUID 0x2AD2).
 *
 * All multi-byte fields are little-endian. Optional fields are null when the
 * corresponding flag bit is unset (or, for speed, when the "More Data" bit is set).
 *
 * Field units / resolutions:
 * - [speedKmh]: instantaneous speed in km/h (uint16, 0.01 km/h resolution).
 * - [averageSpeedKmh]: average speed in km/h (uint16, 0.01 km/h resolution).
 * - [cadenceRpm]: instantaneous cadence in rpm (uint16, 0.5 rpm resolution).
 * - [averageCadenceRpm]: average cadence in rpm (uint16, 0.5 rpm resolution).
 * - [totalDistanceMetres]: total distance in metres (uint24).
 * - [resistanceLevel]: resistance level, unitless. Per the current GATT spec
 *   it is uint8 (1 octet); some legacy FTMS firmwares send it as sint16
 *   (2 octets) — disambiguated from the total payload length.
 * - [powerWatts]: instantaneous power in watts (sint16).
 * - [averagePowerWatts]: average power in watts (sint16).
 * - [totalEnergyKcal]: total expended energy in kcal (uint16).
 * - [energyPerHourKcal]: energy expenditure rate in kcal/h (uint16).
 * - [energyPerMinuteKcal]: energy expenditure rate in kcal/min (uint8).
 * - [heartRateBpm]: heart rate in beats per minute (uint8).
 * - [metabolicEquivalent]: metabolic equivalent (uint8, 0.1 resolution).
 * - [elapsedTimeSeconds]: elapsed time in seconds (uint16).
 * - [remainingTimeSeconds]: remaining time in seconds (uint16).
 */
data class IndoorBikeData(
    val speedKmh: Double? = null,
    val averageSpeedKmh: Double? = null,
    val cadenceRpm: Double? = null,
    val averageCadenceRpm: Double? = null,
    val totalDistanceMetres: Long? = null,
    val resistanceLevel: Int? = null,
    val powerWatts: Int? = null,
    val averagePowerWatts: Int? = null,
    val totalEnergyKcal: Int? = null,
    val energyPerHourKcal: Int? = null,
    val energyPerMinuteKcal: Int? = null,
    val heartRateBpm: Int? = null,
    val metabolicEquivalent: Double? = null,
    val elapsedTimeSeconds: Int? = null,
    val remainingTimeSeconds: Int? = null
)

private const val FLAG_AVERAGE_SPEED = 0x0002
private const val FLAG_INSTANTANEOUS_CADENCE = 0x0004
private const val FLAG_AVERAGE_CADENCE = 0x0008
private const val FLAG_TOTAL_DISTANCE = 0x0010
private const val FLAG_RESISTANCE_LEVEL = 0x0020
private const val FLAG_INSTANTANEOUS_POWER = 0x0040
private const val FLAG_AVERAGE_POWER = 0x0080
private const val FLAG_EXPENDED_ENERGY = 0x0100
private const val FLAG_HEART_RATE = 0x0200
private const val FLAG_METABOLIC_EQUIVALENT = 0x0400
private const val FLAG_ELAPSED_TIME = 0x0800
private const val FLAG_REMAINING_TIME = 0x1000

private const val FLAG_MORE_DATA = 0x0001 // 0 means instantaneous speed present

/**
 * Parses an Indoor Bike Data payload (FTMS, UUID 0x2AD2).
 *
 * Note the inverted logic of bit 0 ("More Data"): instantaneous speed is present
 * when bit 0 is 0.
 *
 * Resistance Level (bit 5) is uint8 (1 octet) in the current GATT specification,
 * but some legacy FTMS firmwares send it as sint16 (2 octets). When bit 5 is set
 * the expected total payload length is computed assuming 1 octet; if the actual
 * array length equals that, resistance is read as uint8, if it is exactly one
 * byte longer, as sint16; any other length returns null. Without bit 5, a payload
 * at least as long as the flags announce is accepted and trailing bytes are ignored.
 */
fun parseIndoorBikeData(bytes: ByteArray): IndoorBikeData? {
    if (bytes.size < 2) return null // flags(2)
    val flags = bytes.u16LeAt(0)

    // Expected total payload length assuming Resistance Level is 1 octet (uint8).
    var expectedLength = 2 + (if (flags and FLAG_MORE_DATA == 0) 2 else 0)
    if (flags and FLAG_AVERAGE_SPEED != 0) expectedLength += 2
    if (flags and FLAG_INSTANTANEOUS_CADENCE != 0) expectedLength += 2
    if (flags and FLAG_AVERAGE_CADENCE != 0) expectedLength += 2
    if (flags and FLAG_TOTAL_DISTANCE != 0) expectedLength += 3
    if (flags and FLAG_RESISTANCE_LEVEL != 0) expectedLength += 1
    if (flags and FLAG_INSTANTANEOUS_POWER != 0) expectedLength += 2
    if (flags and FLAG_AVERAGE_POWER != 0) expectedLength += 2
    if (flags and FLAG_EXPENDED_ENERGY != 0) expectedLength += 5
    if (flags and FLAG_HEART_RATE != 0) expectedLength += 1
    if (flags and FLAG_METABOLIC_EQUIVALENT != 0) expectedLength += 1
    if (flags and FLAG_ELAPSED_TIME != 0) expectedLength += 2
    if (flags and FLAG_REMAINING_TIME != 0) expectedLength += 2

    // The length trick is only needed (and only trusted) when Resistance Level is present.
    // Otherwise a longer payload is tolerated: the extra bytes are ignored.
    val resistanceSize = if (flags and FLAG_RESISTANCE_LEVEL == 0) {
        if (bytes.size < expectedLength) return null
        0
    } else {
        when (bytes.size) {
            expectedLength -> 1
            expectedLength + 1 -> 2 // legacy firmware: Resistance Level sent as sint16
            else -> return null
        }
    }

    var offset = 2

    var speedKmh: Double? = null
    if (flags and FLAG_MORE_DATA == 0) { // "More Data" bit: 0 means instantaneous speed present
        if (offset + 2 > bytes.size) return null
        speedKmh = bytes.u16LeAt(offset) / 100.0
        offset += 2
    }

    var averageSpeedKmh: Double? = null
    if (flags and FLAG_AVERAGE_SPEED != 0) {
        if (offset + 2 > bytes.size) return null
        averageSpeedKmh = bytes.u16LeAt(offset) / 100.0
        offset += 2
    }

    var cadenceRpm: Double? = null
    if (flags and FLAG_INSTANTANEOUS_CADENCE != 0) {
        if (offset + 2 > bytes.size) return null
        cadenceRpm = bytes.u16LeAt(offset) * 0.5
        offset += 2
    }

    var averageCadenceRpm: Double? = null
    if (flags and FLAG_AVERAGE_CADENCE != 0) {
        if (offset + 2 > bytes.size) return null
        averageCadenceRpm = bytes.u16LeAt(offset) * 0.5
        offset += 2
    }

    var totalDistanceMetres: Long? = null
    if (flags and FLAG_TOTAL_DISTANCE != 0) {
        if (offset + 3 > bytes.size) return null
        totalDistanceMetres = bytes.u24LeAt(offset)
        offset += 3
    }

    var resistanceLevel: Int? = null
    if (flags and FLAG_RESISTANCE_LEVEL != 0) {
        resistanceLevel =
            if (resistanceSize == 1) bytes.u8At(offset) else bytes.s16LeAt(offset)
        offset += resistanceSize
    }

    var powerWatts: Int? = null
    if (flags and FLAG_INSTANTANEOUS_POWER != 0) {
        if (offset + 2 > bytes.size) return null
        powerWatts = bytes.s16LeAt(offset)
        offset += 2
    }

    var averagePowerWatts: Int? = null
    if (flags and FLAG_AVERAGE_POWER != 0) {
        if (offset + 2 > bytes.size) return null
        averagePowerWatts = bytes.s16LeAt(offset)
        offset += 2
    }

    var totalEnergyKcal: Int? = null
    var energyPerHourKcal: Int? = null
    var energyPerMinuteKcal: Int? = null
    if (flags and FLAG_EXPENDED_ENERGY != 0) {
        if (offset + 5 > bytes.size) return null
        totalEnergyKcal = bytes.u16LeAt(offset)
        energyPerHourKcal = bytes.u16LeAt(offset + 2)
        energyPerMinuteKcal = bytes.u8At(offset + 4)
        offset += 5
    }

    var heartRateBpm: Int? = null
    if (flags and FLAG_HEART_RATE != 0) {
        if (offset + 1 > bytes.size) return null
        heartRateBpm = bytes.u8At(offset)
        offset += 1
    }

    var metabolicEquivalent: Double? = null
    if (flags and FLAG_METABOLIC_EQUIVALENT != 0) {
        if (offset + 1 > bytes.size) return null
        metabolicEquivalent = bytes.u8At(offset) * 0.1
        offset += 1
    }

    var elapsedTimeSeconds: Int? = null
    if (flags and FLAG_ELAPSED_TIME != 0) {
        if (offset + 2 > bytes.size) return null
        elapsedTimeSeconds = bytes.u16LeAt(offset)
        offset += 2
    }

    var remainingTimeSeconds: Int? = null
    if (flags and FLAG_REMAINING_TIME != 0) {
        if (offset + 2 > bytes.size) return null
        remainingTimeSeconds = bytes.u16LeAt(offset)
    }

    return IndoorBikeData(
        speedKmh = speedKmh,
        averageSpeedKmh = averageSpeedKmh,
        cadenceRpm = cadenceRpm,
        averageCadenceRpm = averageCadenceRpm,
        totalDistanceMetres = totalDistanceMetres,
        resistanceLevel = resistanceLevel,
        powerWatts = powerWatts,
        averagePowerWatts = averagePowerWatts,
        totalEnergyKcal = totalEnergyKcal,
        energyPerHourKcal = energyPerHourKcal,
        energyPerMinuteKcal = energyPerMinuteKcal,
        heartRateBpm = heartRateBpm,
        metabolicEquivalent = metabolicEquivalent,
        elapsedTimeSeconds = elapsedTimeSeconds,
        remainingTimeSeconds = remainingTimeSeconds
    )
}
