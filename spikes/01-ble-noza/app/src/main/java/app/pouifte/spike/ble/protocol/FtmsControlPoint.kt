package app.pouifte.spike.ble.protocol

import kotlin.math.round

/**
 * Encoders for the Fitness Machine Control Point characteristic (UUID 0x2AD9),
 * plus the parser for its response (response op code 0x80).
 */
object FtmsControlPoint {
    fun requestControl(): ByteArray = byteArrayOf(0x00)

    fun reset(): ByteArray = byteArrayOf(0x01)

    fun startOrResume(): ByteArray = byteArrayOf(0x07)

    fun stop(): ByteArray = byteArrayOf(0x08, 0x01)

    fun pause(): ByteArray = byteArrayOf(0x08, 0x02)

    /**
     * Set Indoor Bike Simulation Parameters (op code 0x11).
     * Payload: wind sint16 (0.001 m/s), grade sint16 (0.01 %), crr uint8
     * (0.0001), cw uint8 (0.01 kg/m) -> 7 bytes total.
     * Values are rounded to nearest and clamped to the sint16 / uint8 range.
     */
    fun setIndoorBikeSimulation(
        gradePercent: Double,
        windSpeedMps: Double = 0.0,
        crr: Double = 0.004,
        cwKgPerM: Double = 0.51
    ): ByteArray {
        val windRaw = clampSint16(round(windSpeedMps / 0.001).toLong())
        val gradeRaw = clampSint16(round(gradePercent / 0.01).toLong())
        val crrRaw = clampUint8(round(crr / 0.0001).toLong())
        val cwRaw = clampUint8(round(cwKgPerM / 0.01).toLong())
        return byteArrayOf(
            0x11,
            (windRaw.toInt() and 0xFF).toByte(),
            ((windRaw.toInt() shr 8) and 0xFF).toByte(),
            (gradeRaw.toInt() and 0xFF).toByte(),
            ((gradeRaw.toInt() shr 8) and 0xFF).toByte(),
            crrRaw.toByte(),
            cwRaw.toByte()
        )
    }

    private fun clampSint16(value: Long): Long = value.coerceIn(-32768, 32767)

    private fun clampUint8(value: Long): Long = value.coerceIn(0, 255)
}

/**
 * Parsed response to a Fitness Machine Control Point write
 * (format: 0x80, request op code, result code, ...).
 */
sealed class ControlPointResponse {
    abstract val requestOpCode: Int

    /** Result code 0x01. */
    data class Success(override val requestOpCode: Int) : ControlPointResponse()

    /** Result code 0x02. */
    data class OpCodeNotSupported(override val requestOpCode: Int) : ControlPointResponse()

    /** Result code 0x03. */
    data class InvalidParameter(override val requestOpCode: Int) : ControlPointResponse()

    /** Result code 0x04. */
    data class OperationFailed(override val requestOpCode: Int) : ControlPointResponse()

    /** Result code 0x05. */
    data class ControlNotPermitted(override val requestOpCode: Int) : ControlPointResponse()

    /** Any unrecognised result code. */
    data class Unknown(override val requestOpCode: Int, val resultCode: Int) : ControlPointResponse()
}

/**
 * Parses a Fitness Machine Control Point response.
 * Returns null when the first byte is not 0x80 or the array is shorter than 3 bytes.
 */
fun parseControlPointResponse(bytes: ByteArray): ControlPointResponse? {
    if (bytes.size < 3) return null
    if (bytes[0] != 0x80.toByte()) return null
    val requestOpCode = bytes.u8At(1)
    val resultCode = bytes.u8At(2)
    return when (resultCode) {
        0x01 -> ControlPointResponse.Success(requestOpCode)
        0x02 -> ControlPointResponse.OpCodeNotSupported(requestOpCode)
        0x03 -> ControlPointResponse.InvalidParameter(requestOpCode)
        0x04 -> ControlPointResponse.OperationFailed(requestOpCode)
        0x05 -> ControlPointResponse.ControlNotPermitted(requestOpCode)
        else -> ControlPointResponse.Unknown(requestOpCode, resultCode)
    }
}
