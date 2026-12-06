package app.pouifte.domain.fit

import java.time.Duration

private const val FIT_EPOCH_OFFSET_S = 631065600L

private const val MSG_FILE_ID = 0
private const val MSG_LAP = 19
private const val MSG_RECORD = 20
private const val MSG_SESSION = 18
private const val MSG_EVENT = 21
private const val MSG_ACTIVITY = 34

private const val PROFILE_VERSION = 21223

// Base type identifiers (FIT profile 21.223.0).
private object BaseType {
    const val ENUM = 0x00
    const val UINT8 = 0x02
    const val SINT16 = 0x83
    const val UINT16 = 0x84
    const val SINT32 = 0x85
    const val UINT32 = 0x86
    const val UINT32Z = 0x8C
}

/** Field entry of a definition message: field number, size in bytes, base type byte. */
internal class FitField(val number: Int, val size: Int, val baseType: Int)

internal class FitBuffer(initialCapacity: Int = 64 * 1024) {
    private val out = java.io.ByteArrayOutputStream(initialCapacity)

    val size: Int get() = out.size()

    fun byte(v: Int) = out.write(v and 0xFF)

    fun bytes(v: ByteArray) = out.write(v, 0, v.size)

    fun u16(v: Int) {
        byte(v)
        byte(v shr 8)
    }

    fun u32(v: Long) {
        byte(v.toInt())
        byte((v shr 8).toInt())
        byte((v shr 16).toInt())
        byte((v shr 24).toInt())
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}

object FitActivityWriter {
    // Local message numbers 0..5, one definition per global message.
    private const val LOCAL_FILE_ID = 0
    private const val LOCAL_EVENT = 1
    private const val LOCAL_RECORD = 2
    private const val LOCAL_LAP = 3
    private const val LOCAL_SESSION = 4
    private const val LOCAL_ACTIVITY = 5

    private val FILE_ID_FIELDS = listOf(
        FitField(0, 1, BaseType.ENUM), // type
        FitField(1, 2, BaseType.UINT16), // manufacturer
        FitField(2, 2, BaseType.UINT16), // product
        FitField(3, 4, BaseType.UINT32Z), // serial_number
        FitField(4, 4, BaseType.UINT32) // time_created
    )

    private val EVENT_FIELDS = listOf(
        FitField(253, 4, BaseType.UINT32), // timestamp
        FitField(0, 1, BaseType.ENUM), // event
        FitField(1, 1, BaseType.ENUM) // event_type
    )

    private val RECORD_FIELDS = listOf(
        FitField(253, 4, BaseType.UINT32), // timestamp
        FitField(0, 4, BaseType.SINT32), // position_lat
        FitField(1, 4, BaseType.SINT32), // position_long
        FitField(2, 2, BaseType.UINT16), // altitude
        FitField(3, 1, BaseType.UINT8), // heart_rate
        FitField(4, 1, BaseType.UINT8), // cadence
        FitField(5, 4, BaseType.UINT32), // distance
        FitField(6, 2, BaseType.UINT16), // speed
        FitField(7, 2, BaseType.UINT16), // power
        FitField(9, 2, BaseType.SINT16) // grade
    )

    private val LAP_FIELDS = listOf(
        FitField(254, 2, BaseType.UINT16), // message_index
        FitField(253, 4, BaseType.UINT32), // timestamp
        FitField(0, 1, BaseType.ENUM), // event
        FitField(1, 1, BaseType.ENUM), // event_type
        FitField(2, 4, BaseType.UINT32), // start_time
        FitField(7, 4, BaseType.UINT32), // total_elapsed_time
        FitField(8, 4, BaseType.UINT32), // total_timer_time
        FitField(9, 4, BaseType.UINT32), // total_distance
        FitField(19, 2, BaseType.UINT16), // avg_power
        FitField(20, 2, BaseType.UINT16), // max_power
        FitField(21, 2, BaseType.UINT16), // total_ascent
        FitField(25, 1, BaseType.ENUM) // sport
    )

    private val SESSION_FIELDS = listOf(
        FitField(254, 2, BaseType.UINT16), // message_index
        FitField(253, 4, BaseType.UINT32), // timestamp
        FitField(0, 1, BaseType.ENUM), // event
        FitField(1, 1, BaseType.ENUM), // event_type
        FitField(2, 4, BaseType.UINT32), // start_time
        FitField(5, 1, BaseType.ENUM), // sport
        FitField(6, 1, BaseType.ENUM), // sub_sport
        FitField(7, 4, BaseType.UINT32), // total_elapsed_time
        FitField(8, 4, BaseType.UINT32), // total_timer_time
        FitField(9, 4, BaseType.UINT32), // total_distance
        FitField(14, 2, BaseType.UINT16), // avg_speed
        FitField(15, 2, BaseType.UINT16), // max_speed
        FitField(11, 2, BaseType.UINT16), // total_calories
        FitField(16, 1, BaseType.UINT8), // avg_heart_rate
        FitField(17, 1, BaseType.UINT8), // max_heart_rate
        FitField(18, 1, BaseType.UINT8), // avg_cadence
        FitField(19, 1, BaseType.UINT8), // max_cadence
        FitField(20, 2, BaseType.UINT16), // avg_power
        FitField(21, 2, BaseType.UINT16), // max_power
        FitField(22, 2, BaseType.UINT16), // total_ascent
        FitField(25, 2, BaseType.UINT16), // first_lap_index
        FitField(26, 2, BaseType.UINT16) // num_laps
    )

    private val ACTIVITY_FIELDS = listOf(
        FitField(253, 4, BaseType.UINT32), // timestamp
        FitField(0, 4, BaseType.UINT32), // total_timer_time
        FitField(1, 2, BaseType.UINT16), // num_sessions
        FitField(2, 1, BaseType.ENUM), // type
        FitField(3, 1, BaseType.ENUM), // event
        FitField(4, 1, BaseType.ENUM) // event_type
    )

    private const val SINT16_INVALID = 0x7FFF
    private const val UINT8_INVALID = 0xFF
    private const val UINT16_INVALID = 0xFFFF
    private const val SINT32_INVALID = 0x7FFFFFFFL
    private const val UINT32_MAX_VALID = 0xFFFFFFFEL
    private const val SINT16_MIN_VALID = -32768L
    private const val SINT16_MAX_VALID = 32766L

    fun write(samples: List<FitSample>, summary: FitSummary): ByteArray {
        val b = FitBuffer(16 * 1024 + samples.size * 32)
        val defWritten = BooleanArray(16)

        fun writeDefinition(localNum: Int, globalNum: Int, fields: List<FitField>) {
            if (defWritten[localNum]) return
            defWritten[localNum] = true
            b.byte(0x40 or localNum)
            b.byte(0x00) // reserved
            b.byte(0x00) // architecture: little-endian
            b.u16(globalNum)
            b.byte(fields.size)
            for (f in fields) {
                b.byte(f.number)
                b.byte(f.size)
                b.byte(f.baseType)
            }
        }

        val startFit = summary.start.epochSecond - FIT_EPOCH_OFFSET_S
        val endFit = summary.end.epochSecond - FIT_EPOCH_OFFSET_S
        val elapsedMs = Duration.between(summary.start, summary.end).toMillis().coerceIn(0, UINT32_MAX_VALID)
        val timerMs = Math.round(summary.timerTimeS * 1000.0).coerceIn(0, UINT32_MAX_VALID)
        val distanceCm = Math.round(summary.distanceM * 100.0).coerceIn(0, UINT32_MAX_VALID)
        val avgSpeed = Math.round(summary.avgSpeedMps * 1000.0).coerceIn(0, 65534L)
        val maxSpeed = Math.round(summary.maxSpeedMps * 1000.0).coerceIn(0, 65534L)
        val ascent = Math.round(summary.ascentM).coerceIn(0, 65534L)

        // file_id
        writeDefinition(LOCAL_FILE_ID, MSG_FILE_ID, FILE_ID_FIELDS)
        b.byte(LOCAL_FILE_ID)
        b.byte(4) // type: activity
        b.u16(255) // manufacturer: development
        b.u16(1) // product
        b.u32(1) // serial_number
        b.u32(startFit) // time_created

        // event: timer start
        writeDefinition(LOCAL_EVENT, MSG_EVENT, EVENT_FIELDS)
        b.byte(LOCAL_EVENT)
        b.u32(startFit)
        b.byte(0) // event: timer
        b.byte(0) // event_type: start

        // records
        writeDefinition(LOCAL_RECORD, MSG_RECORD, RECORD_FIELDS)
        for (s in samples) {
            b.byte(LOCAL_RECORD)
            b.u32(s.timestamp.epochSecond - FIT_EPOCH_OFFSET_S)
            val lat = s.lat
            if (lat == null) b.u32(SINT32_INVALID)
            else b.u32(semicircles(lat))
            val lon = s.lon
            if (lon == null) b.u32(SINT32_INVALID)
            else b.u32(semicircles(lon))
            val alt = s.altitudeM
            if (alt == null || alt < -500.0) b.u16(UINT16_INVALID)
            else b.u16(Math.round((alt + 500.0) * 5.0).coerceIn(0, 65534L).toInt())
            b.byte(s.heartRateBpm?.coerceIn(0, 254) ?: UINT8_INVALID)
            b.byte(s.cadenceRpm?.coerceIn(0, 254) ?: UINT8_INVALID)
            b.u32(Math.round(s.distanceM * 100.0).coerceIn(0, UINT32_MAX_VALID))
            b.u16(Math.round(s.speedMps * 1000.0).coerceIn(0, 65534L).toInt())
            b.u16(s.powerW?.coerceIn(0, 65534) ?: UINT16_INVALID)
            val grade = s.gradePercent
            if (grade == null) b.u16(SINT16_INVALID)
            else b.u16(Math.round(grade * 100.0).coerceIn(SINT16_MIN_VALID, SINT16_MAX_VALID).toInt())
        }

        // event: timer stop_all
        b.byte(LOCAL_EVENT)
        b.u32(endFit)
        b.byte(0) // event: timer
        b.byte(4) // event_type: stop_all

        // lap
        writeDefinition(LOCAL_LAP, MSG_LAP, LAP_FIELDS)
        b.byte(LOCAL_LAP)
        b.u16(0) // message_index
        b.u32(endFit)
        b.byte(9) // event: lap
        b.byte(1) // event_type: stop
        b.u32(startFit)
        b.u32(elapsedMs)
        b.u32(timerMs)
        b.u32(distanceCm)
        b.u16(summary.avgPowerW?.coerceIn(0, 65534) ?: UINT16_INVALID)
        b.u16(summary.maxPowerW?.coerceIn(0, 65534) ?: UINT16_INVALID)
        b.u16(ascent.toInt())
        b.byte(2) // sport: cycling

        // session
        writeDefinition(LOCAL_SESSION, MSG_SESSION, SESSION_FIELDS)
        b.byte(LOCAL_SESSION)
        b.u16(0) // message_index
        b.u32(endFit)
        b.byte(8) // event: session
        b.byte(1) // event_type: stop
        b.u32(startFit)
        b.byte(2) // sport: cycling
        b.byte(58) // sub_sport: virtual_activity
        b.u32(elapsedMs)
        b.u32(timerMs)
        b.u32(distanceCm)
        b.u16(avgSpeed.toInt())
        b.u16(maxSpeed.toInt())
        // Calories: absent (invalid) when the caller does not know it.
        b.u16(summary.caloriesKcal?.let { Math.round(it).coerceIn(0, 65534L).toInt() } ?: UINT16_INVALID)
        b.byte(summary.avgHeartRateBpm?.coerceIn(0, 254) ?: UINT8_INVALID)
        b.byte(summary.maxHeartRateBpm?.coerceIn(0, 254) ?: UINT8_INVALID)
        b.byte(summary.avgCadenceRpm?.coerceIn(0, 254) ?: UINT8_INVALID)
        b.byte(summary.maxCadenceRpm?.coerceIn(0, 254) ?: UINT8_INVALID)
        b.u16(summary.avgPowerW?.coerceIn(0, 65534) ?: UINT16_INVALID)
        b.u16(summary.maxPowerW?.coerceIn(0, 65534) ?: UINT16_INVALID)
        b.u16(ascent.toInt())
        b.u16(0) // first_lap_index
        b.u16(1) // num_laps

        // activity
        writeDefinition(LOCAL_ACTIVITY, MSG_ACTIVITY, ACTIVITY_FIELDS)
        b.byte(LOCAL_ACTIVITY)
        b.u32(endFit)
        b.u32(timerMs)
        b.u16(1) // num_sessions
        b.byte(0) // type: manual
        b.byte(26) // event: activity
        b.byte(1) // event_type: stop

        val body = b.toByteArray()

        // 14-byte header
        val header = ByteArray(14)
        header[0] = 14
        header[1] = 0x20 // protocol 2.0
        header[2] = (PROFILE_VERSION and 0xFF).toByte()
        header[3] = ((PROFILE_VERSION shr 8) and 0xFF).toByte()
        val dataSize = body.size
        header[4] = (dataSize and 0xFF).toByte()
        header[5] = ((dataSize shr 8) and 0xFF).toByte()
        header[6] = ((dataSize shr 16) and 0xFF).toByte()
        header[7] = ((dataSize shr 24) and 0xFF).toByte()
        header[8] = 0x2E // "."
        header[9] = 0x46 // "F"
        header[10] = 0x49 // "I"
        header[11] = 0x54 // "T"
        val headerCrc = FitCrc.compute(header, 0, 12)
        header[12] = (headerCrc and 0xFF).toByte()
        header[13] = ((headerCrc shr 8) and 0xFF).toByte()

        val file = header + body
        val fileCrc = FitCrc.compute(file)
        return file + byteOf(fileCrc and 0xFF) + byteOf((fileCrc shr 8) and 0xFF)
    }

    /** degrees -> semicircles, rounded, clamped to valid sint32 range (invalid excluded). */
    private fun semicircles(deg: Double): Long =
        Math.round(deg * 2147483648.0 / 180.0).coerceIn(-2147483648L, 2147483646L)

    private fun byteOf(v: Int): Byte = (v and 0xFF).toByte()
}
