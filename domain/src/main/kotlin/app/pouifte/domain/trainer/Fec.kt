package app.pouifte.domain.trainer

/**
 * ANT+ FE-C (Fitness Equipment) codec for the Tacx-style "FE-C over BLE" tunnel:
 * each FE-C ANT message is carried as a raw 13-byte ANT frame on a BLE characteristic.
 *
 * Frame layout (13 bytes):
 * [0xA4 sync, 0x09 length, msgId, channel, d0..d7 (8-byte data page), checksum]
 * checksum = XOR of ALL 12 preceding bytes INCLUDING the 0xA4 sync byte.
 */
object Fec {
    const val ACKNOWLEDGED_DATA: Int = 0x4F
    const val DEFAULT_CHANNEL: Int = 0x05

    private const val SYNC: Int = 0xA4
    private const val MESSAGE_LENGTH: Int = 13
    private const val PAYLOAD_LENGTH: Int = 0x09

    /** Wraps an 8-byte data page into a 13-byte ANT message with XOR checksum. */
    fun encode(page: ByteArray, channel: Int = DEFAULT_CHANNEL, msgId: Int = ACKNOWLEDGED_DATA): ByteArray {
        require(page.size == 8) { "FE-C data page must be 8 bytes, got ${page.size}" }
        val out = ByteArray(MESSAGE_LENGTH)
        out[0] = SYNC.toByte()
        out[1] = PAYLOAD_LENGTH.toByte()
        out[2] = msgId.toByte()
        out[3] = channel.toByte()
        page.copyInto(out, destinationOffset = 4)
        var checksum = 0
        for (i in 0 until MESSAGE_LENGTH - 1) checksum = checksum xor out[i].toInt() and 0xFF
        out[12] = checksum.toByte()
        return out
    }

    /** Returns null if size != 13, first byte != 0xA4, length byte != 0x09, or checksum mismatch. */
    fun decode(bytes: ByteArray): FecFrame? {
        if (bytes.size != MESSAGE_LENGTH) return null
        if (bytes.u8At(0) != SYNC) return null
        if (bytes.u8At(1) != PAYLOAD_LENGTH) return null
        var checksum = 0
        for (i in 0 until MESSAGE_LENGTH - 1) checksum = checksum xor bytes.u8At(i)
        if (checksum != bytes.u8At(12)) return null
        val page = bytes.copyOfRange(4, 12)
        return FecFrame(msgId = bytes.u8At(2), channel = bytes.u8At(3), page = page)
    }

    /**
     * Page 51 (0x33) Track Resistance.
     * grade raw = round((gradePercent + 200) / 0.01) as uint16, clamped to 0..40000.
     * crr byte: 0xFF when crr == null (trainer default), else round(crr / 0.00005) clamped 0..254.
     */
    fun trackResistance(gradePercent: Double, crr: Double? = null): ByteArray {
        val gradeRaw = Math.round((gradePercent + 200.0) / 0.01).toInt().coerceIn(0, 40000)
        val crrByte = crr?.let { Math.round(it / 0.00005).toInt().coerceIn(0, 254) } ?: 0xFF
        return byteArrayOf(
            0x33,
            0xFF.toByte(),
            0xFF.toByte(),
            0xFF.toByte(),
            0xFF.toByte(),
            (gradeRaw and 0xFF).toByte(),
            ((gradeRaw shr 8) and 0xFF).toByte(),
            crrByte.toByte(),
        )
    }

    /**
     * Page 49 (0x31) Target Power: the trainer holds this power whatever the cadence (ERG mode).
     * Bytes 1..5 reserved (0xFF), bytes 6..7 = target power in 0.25 W units, uint16 LE.
     */
    fun targetPower(watts: Int): ByteArray {
        val raw = (watts.coerceIn(0, 4000) * 4)
        return byteArrayOf(
            0x31,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            (raw and 0xFF).toByte(),
            ((raw shr 8) and 0xFF).toByte(),
        )
    }

    /** Page 70 (0x46) Request Data Page. */
    fun requestDataPage(requestedPage: Int): ByteArray = byteArrayOf(
        0x46,
        0xFF.toByte(),
        0xFF.toByte(),
        0xFF.toByte(),
        0xFF.toByte(),
        0x80.toByte(),
        requestedPage.toByte(),
        0x01,
    )
}

data class FecFrame(val msgId: Int, val channel: Int, val page: ByteArray) {
    val pageNumber: Int get() = page[0].toInt() and 0xFF
}

sealed class FecPage {
    /** Page 16 (0x10) General FE Data. */
    data class GeneralFeData(
        val equipmentType: Int,
        val elapsedTimeS: Double,
        val distanceM: Int,
        val speedMps: Double?,
        val heartRate: Int?,
        val feState: Int,
    ) : FecPage()

    /** Page 25 (0x19) Specific Trainer Data. */
    data class SpecificTrainerData(
        val eventCount: Int,
        val cadenceRpm: Int?,
        val accumulatedPowerW: Int,
        val powerW: Int?,
        val trainerStatus: Int,
        val targetPowerFlags: Int,
        val feState: Int,
    ) : FecPage()

    /** Page 71 (0x47) Command Status. */
    data class CommandStatus(
        val lastCommand: Int,
        val sequence: Int,
        val status: Int,
        val data: ByteArray,
    ) : FecPage()

    /** Page 51 (0x33) Track Resistance echoed back by the trainer. */
    data class TrackResistance(val gradePercent: Double, val crr: Double?) : FecPage()

    /** Any other page, raw. */
    data class Other(val pageNumber: Int, val page: ByteArray) : FecPage()
}

fun parseFecPage(page: ByteArray): FecPage? {
    if (page.size != 8) return null
    return when (page.u8At(0)) {
        0x10 -> FecPage.GeneralFeData(
            equipmentType = page.u8At(1),
            elapsedTimeS = page.u8At(2) * 0.25,
            distanceM = page.u8At(3),
            speedMps = page.u16LeAt(4).takeIf { it != 0xFFFF }?.let { it * 0.001 },
            heartRate = page.u8At(6).takeIf { it != 0xFF },
            // high nibble: bits 0-2 FE state, bit 3 lap toggle; low nibble: capabilities
            feState = (page.u8At(7) shr 4) and 0x07,
        )
        0x19 -> FecPage.SpecificTrainerData(
            eventCount = page.u8At(1),
            cadenceRpm = page.u8At(2).takeIf { it != 0xFF },
            accumulatedPowerW = page.u16LeAt(3),
            powerW = page.u16LeAt(5).let { raw ->
                val power = (raw and 0x0FFF)
                power.takeIf { it != 0xFFF }
            },
            // d6 high nibble: bit0 power calibration required, bit1 resistance calibration required,
            // bit2 user configuration required
            trainerStatus = (page.u8At(6) shr 4) and 0x0F,
            targetPowerFlags = page.u8At(7) and 0x07,
            feState = (page.u8At(7) shr 4) and 0x07,
        )
        0x47 -> FecPage.CommandStatus(
            lastCommand = page.u8At(1),
            sequence = page.u8At(2),
            status = page.u8At(3),
            data = page.copyOfRange(4, 8),
        )
        0x33 -> FecPage.TrackResistance(
            gradePercent = page.u16LeAt(5) * 0.01 - 200.0,
            crr = page.u8At(7).takeIf { it != 0xFF }?.let { it * 0.00005 },
        )
        else -> FecPage.Other(pageNumber = page.u8At(0), page = page)
    }
}
