package app.pouifte.spike.ble.protocol

/**
 * Decoded Fitness Machine Status characteristic (UUID 0x2ADA).
 *
 * Only op codes relevant to the indoor bike simulation flow are decoded;
 * everything else is surfaced as [FitnessMachineStatus.Other] with raw params.
 */
sealed class FitnessMachineStatus {
    abstract val opCode: Int

    /** Op code 0x12: Indoor Bike Simulation Parameters Changed. */
    data class SimulationParametersChanged(
        override val opCode: Int,
        val windSpeedMps: Double, // sint16, 0.001 m/s resolution
        val gradePercent: Double, // sint16, 0.01 % resolution
        val crr: Double,          // uint8, 0.0001 resolution
        val cwKgPerM: Double      // uint8, 0.01 kg/m resolution
    ) : FitnessMachineStatus()

    /** Op code 0xFF: Control Permission Lost, no parameters. */
    object ControlPermissionLost : FitnessMachineStatus() {
        override val opCode: Int = 0xFF
    }

    /** Any other op code, with the raw remaining bytes. */
    data class Other(
        override val opCode: Int,
        val params: ByteArray
    ) : FitnessMachineStatus()
}

/**
 * Parses a Fitness Machine Status payload (UUID 0x2ADA).
 *
 * Returns null when the array is empty, or when op code 0x12 is announced but
 * its 6 parameter bytes are missing.
 */
fun parseFitnessMachineStatus(bytes: ByteArray): FitnessMachineStatus? {
    if (bytes.isEmpty()) return null
    val opCode = bytes.u8At(0)
    return when (opCode) {
        0x12 -> {
            if (bytes.size < 7) return null // opCode(1) + wind(2) + grade(2) + crr(1) + cw(1)
            FitnessMachineStatus.SimulationParametersChanged(
                opCode = opCode,
                windSpeedMps = bytes.s16LeAt(1) * 0.001,
                gradePercent = bytes.s16LeAt(3) * 0.01,
                crr = bytes.u8At(5) * 0.0001,
                cwKgPerM = bytes.u8At(6) * 0.01
            )
        }
        0xFF -> FitnessMachineStatus.ControlPermissionLost
        else -> FitnessMachineStatus.Other(opCode, bytes.copyOfRange(1, bytes.size))
    }
}
