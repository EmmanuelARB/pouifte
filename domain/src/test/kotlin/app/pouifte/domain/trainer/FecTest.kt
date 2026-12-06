package app.pouifte.domain.trainer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FecTest {

    // Real frames captured from the Xplova Noza S trainer.
    private val page81Frame = byteArrayOf(
        0xA4.toByte(), 0x09, 0x4F.toByte(), 0x00,
        0x51.toByte(), 0xFF.toByte(), 0x86.toByte(), 0x01, 0x31.toByte(), 0x51.toByte(), 0x84.toByte(), 0x2F.toByte(),
        0x00,
    )
    private val page25Frame = byteArrayOf(
        0xA4.toByte(), 0x09, 0x4F.toByte(), 0x00,
        0x19, 0xC4.toByte(), 0xFF.toByte(), 0xF7.toByte(), 0x08, 0x5E.toByte(), 0x30, 0x30,
        0x61.toByte(),
    )
    private val page16Frame = byteArrayOf(
        0xA4.toByte(), 0x09, 0x4F.toByte(), 0x00,
        0x10, 0x19, 0x95.toByte(), 0x00, 0x00, 0x00, 0xFF.toByte(), 0x34,
        0xB5.toByte(),
    )
    private val page80Frame = byteArrayOf(
        0xA4.toByte(), 0x09, 0x4F.toByte(), 0x00,
        0x50.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x01, 0x2D.toByte(), 0x00, 0x12, 0x00,
        0x8C.toByte(),
    )

    // --- decode: real frames ---

    @Test
    fun decode_realPage81Frame_checksumAndHeaderValid() {
        val frame = Fec.decode(page81Frame)
        assertNotNull(frame)
        assertEquals(0x4F, frame!!.msgId)
        assertEquals(0x00, frame.channel)
        assertEquals(81, frame.pageNumber)
    }

    @Test
    fun decode_realPage25Frame_checksumAndHeaderValid() {
        val frame = Fec.decode(page25Frame)
        assertNotNull(frame)
        assertEquals(0x4F, frame!!.msgId)
        assertEquals(0x00, frame.channel)
        assertEquals(25, frame.pageNumber)
    }

    @Test
    fun decode_realPage16Frame_checksumAndHeaderValid() {
        val frame = Fec.decode(page16Frame)
        assertNotNull(frame)
        assertEquals(0x4F, frame!!.msgId)
        assertEquals(0x00, frame.channel)
        assertEquals(16, frame.pageNumber)
    }

    @Test
    fun decode_realPage80Frame_checksumAndHeaderValid() {
        val frame = Fec.decode(page80Frame)
        assertNotNull(frame)
        assertEquals(0x4F, frame!!.msgId)
        assertEquals(0x00, frame.channel)
        assertEquals(80, frame.pageNumber)
    }

    // --- decode: rejects ---

    @Test
    fun decode_rejectsBadChecksum() {
        val corrupt = page16Frame.copyOf().also { it[5] = (it[5].toInt() xor 0x01).toByte() }
        assertNull(Fec.decode(corrupt))
    }

    @Test
    fun decode_rejectsWrongSync() {
        val wrongSync = page25Frame.copyOf().also { it[0] = 0xA5.toByte() }
        assertNull(Fec.decode(wrongSync))
    }

    @Test
    fun decode_rejectsWrongLengthByte() {
        val wrongLen = page81Frame.copyOf().also { it[1] = 0x08 }
        assertNull(Fec.decode(wrongLen))
    }

    @Test
    fun decode_rejectsWrongSize() {
        assertNull(Fec.decode(ByteArray(12)))
        assertNull(Fec.decode(ByteArray(14)))
    }

    // --- page 25: Specific Trainer Data ---

    @Test
    fun parsePage25_realFrame() {
        val parsed = parseFecPage(Fec.decode(page25Frame)!!.page)
        assertTrue(parsed is FecPage.SpecificTrainerData)
        val page = parsed as FecPage.SpecificTrainerData
        assertNull(page.cadenceRpm)
        assertEquals(0x08F7, page.accumulatedPowerW)
        assertEquals(2295, page.accumulatedPowerW)
        assertEquals(94, page.powerW)
        assertEquals(3, page.trainerStatus)
        assertEquals(3, page.feState)
        assertEquals(0, page.targetPowerFlags)
    }

    // --- page 16: General FE Data ---

    @Test
    fun parsePage16_realFrame() {
        val parsed = parseFecPage(Fec.decode(page16Frame)!!.page)
        assertTrue(parsed is FecPage.GeneralFeData)
        val page = parsed as FecPage.GeneralFeData
        assertEquals(25, page.equipmentType)
        assertEquals(37.25, page.elapsedTimeS, 1e-9)
        assertEquals(0, page.distanceM)
        assertEquals(0.0, page.speedMps!!, 1e-9)
        assertNull(page.heartRate)
        assertEquals(3, page.feState)
    }

    // --- trackResistance ---

    @Test
    fun trackResistance_zeroGrade() {
        val page = Fec.trackResistance(0.0)
        assertTrue(page.contentEquals(byteArrayOf(0x33, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x20, 0x4E, 0xFF.toByte())))
    }

    @Test
    fun trackResistance_positiveAndNegativeGrades() {
        // +5 % -> raw 20500 = 0x5014; -5 % -> raw 19500 = 0x4C2C
        val plus5 = Fec.trackResistance(5.0)
        assertEquals(0x14, plus5[5].toInt() and 0xFF)
        assertEquals(0x50, plus5[6].toInt() and 0xFF)
        val minus5 = Fec.trackResistance(-5.0)
        assertEquals(0x2C, minus5[5].toInt() and 0xFF)
        assertEquals(0x4C, minus5[6].toInt() and 0xFF)
    }

    @Test
    fun trackResistance_clampsGradeTo40000() {
        val page = Fec.trackResistance(300.0)
        val raw = page[5].toInt() and 0xFF or ((page[6].toInt() and 0xFF) shl 8)
        assertEquals(40000, raw)
    }

    @Test
    fun trackResistance_clampsLowGradeToZero() {
        val page = Fec.trackResistance(-300.0)
        val raw = page[5].toInt() and 0xFF or ((page[6].toInt() and 0xFF) shl 8)
        assertEquals(0, raw)
    }

    @Test
    fun trackResistance_crr() {
        // 0.004 / 0.00005 = 80
        val withCrr = Fec.trackResistance(2.0, crr = 0.004)
        assertEquals(80, withCrr[7].toInt() and 0xFF)
        // null -> 0xFF (trainer default)
        val withoutCrr = Fec.trackResistance(2.0)
        assertEquals(0xFF, withoutCrr[7].toInt() and 0xFF)
    }

    // --- encode ---

    @Test
    fun encode_trackResistancePage_fullFrameRoundTrips() {
        val frame = Fec.encode(Fec.trackResistance(0.0))
        assertEquals(13, frame.size)
        assertEquals(0xA4.toByte(), frame[0])
        assertEquals(0x09, frame[1].toInt() and 0xFF)
        assertEquals(0x4F, frame[2].toInt() and 0xFF)
        assertEquals(0x05, frame[3].toInt() and 0xFF)
        assertEquals(0x33, frame[4].toInt() and 0xFF)
        val decoded = Fec.decode(frame)
        assertNotNull(decoded)
        assertTrue(decoded!!.page.contentEquals(Fec.trackResistance(0.0)))
    }

    @Test
    fun encode_rejectsWrongPageSize() {
        try {
            Fec.encode(ByteArray(7))
            assertFalse("expected IllegalArgumentException", true)
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    // --- requestDataPage ---

    @Test
    fun requestDataPage_71() {
        val page = Fec.requestDataPage(71)
        assertTrue(page.contentEquals(byteArrayOf(0x46, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x80.toByte(), 0x47, 0x01)))
    }

    // --- page 71: Command Status ---

    @Test
    fun parsePage71_commandStatus() {
        val parsed = parseFecPage(byteArrayOf(0x47, 0x33, 0x05, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0x20, 0x4E))
        assertTrue(parsed is FecPage.CommandStatus)
        val page = parsed as FecPage.CommandStatus
        assertEquals(0x33, page.lastCommand)
        assertEquals(5, page.sequence)
        assertEquals(0, page.status)
        assertTrue(page.data.contentEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0x20, 0x4E)))
    }

    // --- page 51 echo: Track Resistance ---

    @Test
    fun parsePage51_echo() {
        val parsed = parseFecPage(byteArrayOf(0x33, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x34, 0x52, 0xFF.toByte()))
        assertTrue(parsed is FecPage.TrackResistance)
        val page = parsed as FecPage.TrackResistance
        // 0x5234 = 21044 -> 21044 * 0.01 - 200 = 10.44
        assertEquals(21044 * 0.01 - 200.0, page.gradePercent, 1e-9)
        assertNull(page.crr)
    }

    // --- parseFecPage guards ---

    @Test
    fun parseFecPage_wrongSizeReturnsNull() {
        assertNull(parseFecPage(ByteArray(7)))
        assertNull(parseFecPage(ByteArray(9)))
    }

    @Test
    fun parseFecPage_unknownPageReturnsOther() {
        val raw = byteArrayOf(0x50.toByte(), 1, 2, 3, 4, 5, 6, 7)
        val parsed = parseFecPage(raw)
        assertTrue(parsed is FecPage.Other)
        assertEquals(80, (parsed as FecPage.Other).pageNumber)
    }

    // --- targetPower ---

    @Test
    fun targetPower_200W() {
        // 200 W = 800 quarter-watts = 0x0320.
        val page = Fec.targetPower(200)
        org.junit.Assert.assertArrayEquals(
            byteArrayOf(0x31, -1, -1, -1, -1, -1, 0x20, 0x03),
            page,
        )
    }

    @Test
    fun targetPower_isClamped() {
        val page = Fec.targetPower(-5)
        org.junit.Assert.assertEquals(0, page[6].toInt())
        org.junit.Assert.assertEquals(0, page[7].toInt())
    }
}
