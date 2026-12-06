package app.pouifte.domain.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FitActivityWriterTest {
    // ------------------------------------------------------------------
    // Minimal FIT reader, test-side only, to decode what the writer wrote.
    // ------------------------------------------------------------------

    private class FieldDef(val number: Int, val size: Int, val baseType: Int)

    private class MsgDef(val globalNumber: Int, val fields: List<FieldDef>)

    private class Msg(val globalNumber: Int, val values: Map<Int, Long>) {
        fun value(field: Int): Long =
            values[field] ?: throw AssertionError("field $field missing in message $globalNumber")

        fun signed16(field: Int): Int = value(field).toShort().toInt()

        fun signed32(field: Int): Long = (value(field) shl 32) shr 32
    }

    private class ParsedFit(val data: ByteArray) {
        val defs = HashMap<Int, MsgDef>()
        val messages = ArrayList<Msg>()

        fun parse() {
            var pos = 14 // skip header, validated separately
            val end = data.size - 2 // exclude trailing file CRC
            while (pos < end) {
                val header = data[pos++].toInt() and 0xFF
                assertEquals("compressed-timestamp records are not expected", 0, header and 0x80)
                val local = header and 0x0F
                if (header and 0x40 != 0) {
                    pos++ // reserved
                    pos++ // architecture
                    val global = u16(pos).also { pos += 2 }
                    val fieldCount = data[pos++].toInt() and 0xFF
                    val fields = ArrayList<FieldDef>(fieldCount)
                    repeat(fieldCount) {
                        val number = data[pos++].toInt() and 0xFF
                        val size = data[pos++].toInt() and 0xFF
                        val baseType = data[pos++].toInt() and 0xFF
                        fields.add(FieldDef(number, size, baseType))
                    }
                    defs[local] = MsgDef(global, fields)
                } else {
                    val def = defs[local]
                        ?: throw AssertionError("data message with local $local before its definition")
                    val values = HashMap<Int, Long>()
                    for (f in def.fields) {
                        var raw = 0L
                        for (i in 0 until f.size) {
                            raw = raw or ((data[pos + i].toLong() and 0xFF) shl (8 * i))
                        }
                        pos += f.size
                        values[f.number] = raw
                    }
                    messages.add(Msg(def.globalNumber, values))
                }
            }
            assertEquals("reader consumed all bytes except trailing CRC", end, pos)
        }

        private fun u16(at: Int): Int =
            (data[at].toInt() and 0xFF) or ((data[at + 1].toInt() and 0xFF) shl 8)

        fun msgs(global: Int): List<Msg> = messages.filter { it.globalNumber == global }
        fun single(global: Int): Msg = msgs(global).single()
    }

    private fun parse(file: ByteArray): ParsedFit {
        // Header checks
        assertEquals(14, file[0].toInt())
        assertEquals(0x20, file[1].toInt())
        assertEquals(21223, (file[2].toInt() and 0xFF) or ((file[3].toInt() and 0xFF) shl 8))
        val dataSize = u32le(file, 4)
        assertEquals("data size = file length - 16", (file.size - 16).toLong(), dataSize)
        assertEquals(".FIT", String(file, 8, 4, Charsets.US_ASCII))
        val headerCrc = (file[12].toInt() and 0xFF) or ((file[13].toInt() and 0xFF) shl 8)
        assertEquals("header CRC valid", headerCrc, FitCrc.compute(file, 0, 12))
        assertEquals("whole-file CRC is 0", 0, FitCrc.compute(file))
        return ParsedFit(file).also { it.parse() }
    }

    private fun u32le(bytes: ByteArray, at: Int): Long {
        var v = 0L
        for (i in 0 until 4) v = v or ((bytes[at + i].toLong() and 0xFF) shl (8 * i))
        return v
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private val START: Instant = Instant.parse("2024-05-01T10:00:00Z")
    private val FIT_START = START.epochSecond - 631065600L

    private fun summary(end: Instant) = FitSummary(
        start = START,
        end = end,
        timerTimeS = 3.0,
        distanceM = 11.0,
        avgPowerW = 255,
        maxPowerW = 260,
        avgSpeedMps = 5.5,
        maxSpeedMps = 5.6,
        ascentM = 12.0
    )

    private fun threeSamples(): List<FitSample> = listOf(
        FitSample(
            timestamp = START, powerW = 250, cadenceRpm = 90,
            speedMps = 5.5, distanceM = 0.0, gradePercent = 1.5,
            altitudeM = 100.0, lat = 48.8566, lon = 2.3522
        ),
        FitSample(
            timestamp = START.plusSeconds(1), powerW = 260, cadenceRpm = 91,
            speedMps = 5.6, distanceM = 5.5, gradePercent = -2.0,
            altitudeM = 100.4, lat = 48.8570, lon = 2.3530
        ),
        FitSample(
            timestamp = START.plusSeconds(2), powerW = null, cadenceRpm = 92,
            speedMps = 5.4, distanceM = 11.0, gradePercent = null,
            altitudeM = 100.8, lat = 48.8574, lon = 2.3538
        )
    )

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    @Test
    fun `header is well formed and whole file CRC is zero`() {
        val file = FitActivityWriter.write(threeSamples(), summary(START.plusSeconds(3)))
        parse(file) // assertions live in parse()
    }

    @Test
    fun `message order and record count follow the spec`() {
        val parsed = parse(FitActivityWriter.write(threeSamples(), summary(START.plusSeconds(3))))
        val expectedGlobals = listOf(0, 21, 20, 20, 20, 21, 19, 18, 34)
        assertEquals(expectedGlobals, parsed.messages.map { it.globalNumber })
        assertEquals(3, parsed.msgs(20).size)
    }

    @Test
    fun `record values are encoded with expected scaling`() {
        val parsed = parse(FitActivityWriter.write(threeSamples(), summary(START.plusSeconds(3))))
        val records = parsed.msgs(20)

        val expectedLat = Math.round(48.8566 * 2147483648.0 / 180.0)
        val expectedLon = Math.round(2.3522 * 2147483648.0 / 180.0)

        val r0 = records[0]
        assertEquals(FIT_START, r0.value(253))
        assertEquals(expectedLat, r0.signed32(0))
        assertEquals(expectedLon, r0.signed32(1))
        assertEquals((100.0 + 500.0) * 5.0, r0.value(2).toDouble(), 0.0) // 3000
        assertEquals(90, r0.value(4))
        assertEquals(0L, r0.value(5)) // distance 0 m -> 0
        assertEquals(5500, r0.value(6)) // 5.5 m/s * 1000
        assertEquals(250, r0.value(7))
        assertEquals(150, r0.signed16(9)) // grade 1.5 % * 100

        val r1 = records[1]
        assertEquals(FIT_START + 1, r1.value(253))
        assertEquals(550, r1.value(5)) // 5.5 m * 100
        assertEquals(5600, r1.value(6))
        assertEquals(260, r1.value(7))
        assertEquals(-200, r1.signed16(9)) // grade -2.0 % * 100, signed
        assertEquals((100.4 + 500.0) * 5.0, r1.value(2).toDouble(), 0.0) // 3002

        val r2 = records[2]
        assertEquals(FIT_START + 2, r2.value(253))
        assertEquals(0xFFFF, r2.value(7).toInt()) // null power -> invalid
        assertEquals(0x7FFF, r2.signed16(9)) // null grade -> invalid
        assertEquals(1100, r2.value(5)) // 11.0 m * 100
        assertEquals((100.8 + 500.0) * 5.0, r2.value(2).toDouble(), 0.0) // 3004
    }

    @Test
    fun `event messages bracket the records`() {
        val parsed = parse(FitActivityWriter.write(threeSamples(), summary(START.plusSeconds(3))))
        val events = parsed.msgs(21)
        assertEquals(2, events.size)
        assertEquals(0, events[0].value(0)) // timer
        assertEquals(0, events[0].value(1)) // start
        assertEquals(4, events[1].value(1)) // stop_all
        assertEquals(FIT_START + 3, events[1].value(253))
    }

    @Test
    fun `lap message carries the summary`() {
        val parsed = parse(FitActivityWriter.write(threeSamples(), summary(START.plusSeconds(3))))
        val lap = parsed.single(19)
        assertEquals(0, lap.value(254)) // message_index
        assertEquals(FIT_START + 3, lap.value(253))
        assertEquals(9, lap.value(0)) // event lap
        assertEquals(1, lap.value(1)) // event_type stop
        assertEquals(FIT_START, lap.value(2)) // start_time
        assertEquals(3000, lap.value(7)) // elapsed 3 s * 1000
        assertEquals(3000, lap.value(8)) // timer time 3 s * 1000
        assertEquals(1100, lap.value(9)) // 11 m * 100
        assertEquals(255, lap.value(19)) // avg_power
        assertEquals(260, lap.value(20)) // max_power
        assertEquals(12, lap.value(21)) // total_ascent
        assertEquals(2, lap.value(25)) // sport cycling
    }

    @Test
    fun `session message carries sport, sub sport and totals`() {
        val parsed = parse(FitActivityWriter.write(threeSamples(), summary(START.plusSeconds(3))))
        val session = parsed.single(18)
        assertEquals(0, session.value(254)) // message_index
        assertEquals(FIT_START + 3, session.value(253))
        assertEquals(8, session.value(0)) // event session
        assertEquals(1, session.value(1)) // event_type stop
        assertEquals(FIT_START, session.value(2)) // start_time
        assertEquals(2, session.value(5)) // sport cycling
        assertEquals(58, session.value(6)) // sub_sport virtual_activity
        assertEquals(3000, session.value(7)) // total_elapsed_time
        assertEquals(3000, session.value(8)) // total_timer_time
        assertEquals(1100, session.value(9)) // total_distance
        assertEquals(5500, session.value(14)) // avg_speed 5.5 * 1000
        assertEquals(5600, session.value(15)) // max_speed 5.6 * 1000
        assertEquals(255, session.value(20)) // avg_power
        assertEquals(260, session.value(21)) // max_power
        assertEquals(12, session.value(22)) // total_ascent
        assertEquals(0, session.value(25)) // first_lap_index
        assertEquals(1, session.value(26)) // num_laps
    }

    @Test
    fun `activity message closes the file`() {
        val parsed = parse(FitActivityWriter.write(threeSamples(), summary(START.plusSeconds(3))))
        val activity = parsed.single(34)
        assertEquals(FIT_START + 3, activity.value(253))
        assertEquals(3000, activity.value(0)) // total_timer_time
        assertEquals(1, activity.value(1)) // num_sessions
        assertEquals(0, activity.value(2)) // type manual
        assertEquals(26, activity.value(3)) // event activity
        assertEquals(1, activity.value(4)) // event_type stop
    }

    @Test
    fun `out-of-range power is clamped and low altitude becomes invalid`() {
        val samples = listOf(
            FitSample(
                timestamp = START, powerW = 70000, cadenceRpm = 300,
                speedMps = 200.0, distanceM = 1e7, gradePercent = 500.0,
                altitudeM = -600.0, lat = 90.0, lon = 180.0
            )
        )
        val end = START.plusSeconds(1)
        val parsed = parse(
            FitActivityWriter.write(
                samples,
                FitSummary(START, end, 1.0, 1.0, 70000, 70000, 200.0, 200.0, 1e5)
            )
        )
        val r = parsed.single(20)
        assertEquals(65534, r.value(7)) // power clamped below invalid 0xFFFF
        assertEquals(254, r.value(4)) // cadence clamped below invalid 0xFF
        assertEquals(0xFFFF, r.value(2).toInt()) // altitude below -500 m -> invalid
        assertEquals(1073741824L, r.signed32(0)) // lat 90 deg -> 2^30 semicircles
        assertEquals(2147483646L, r.signed32(1)) // lon 180 deg clamped to sint32 max valid
    }

    @Test
    fun `encodes 3600 samples under 1 second and under 150 KB`() {
        val samples = (0 until 3600).map { i ->
            FitSample(
                timestamp = START.plusSeconds(i.toLong()),
                powerW = 200 + (i % 100),
                cadenceRpm = 85 + (i % 15),
                speedMps = 5.0 + (i % 30) / 100.0,
                distanceM = i * 5.5,
                gradePercent = if (i % 2 == 0) 0.5 else null,
                altitudeM = 100.0 + (i % 50) / 10.0,
                lat = 48.8566,
                lon = 2.3522
            )
        }
        val end = START.plusSeconds(3600)
        val s = FitSummary(START, end, 3600.0, 3600 * 5.5, 250, 299, 5.5, 5.3, 42.0)

        val t0 = System.nanoTime()
        val file = FitActivityWriter.write(samples, s)
        val elapsedNs = System.nanoTime() - t0

        assertTrue("encoding took ${elapsedNs / 1e6} ms, expected < 1000 ms", elapsedNs < 1_000_000_000)
        assertTrue("file is ${file.size} bytes, expected < 150000", file.size < 150_000)
        assertEquals(0, FitCrc.compute(file))
    }
}
