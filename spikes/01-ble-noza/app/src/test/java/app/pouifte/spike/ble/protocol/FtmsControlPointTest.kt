package app.pouifte.spike.ble.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FtmsControlPointTest {

    @Test
    fun simpleCommands_encodeExactBytes() {
        assertTrue(FtmsControlPoint.requestControl().contentEquals(byteArrayOf(0x00)))
        assertTrue(FtmsControlPoint.reset().contentEquals(byteArrayOf(0x01)))
        assertTrue(FtmsControlPoint.startOrResume().contentEquals(byteArrayOf(0x07)))
        assertTrue(FtmsControlPoint.stop().contentEquals(byteArrayOf(0x08, 0x01)))
        assertTrue(FtmsControlPoint.pause().contentEquals(byteArrayOf(0x08, 0x02)))
    }

    @Test
    fun simulationCommand_plus5_5Percent_encodesExactSevenBytes() {
        // wind 0, grade 5.5 % -> 550, crr 0.004 -> 40, cw 0.51 -> 51
        val bytes = FtmsControlPoint.setIndoorBikeSimulation(gradePercent = 5.5)
        assertEquals(7, bytes.size)
        assertTrue(bytes.contentEquals(byteArrayOf(0x11, 0x00, 0x00, 0x26, 0x02, 0x28, 0x33)))
    }

    @Test
    fun simulationCommand_minus3Percent_withNegativeWind_encodesExactSevenBytes() {
        // wind -2.5 m/s -> -2500 (0xF63C LE 3C F6); grade -3 % -> -300 (0xFED4 LE D4 FE)
        val bytes = FtmsControlPoint.setIndoorBikeSimulation(
            gradePercent = -3.0,
            windSpeedMps = -2.5,
            crr = 0.004,
            cwKgPerM = 0.51
        )
        assertTrue(bytes.contentEquals(byteArrayOf(0x11, 0x3C, 0xF6.toByte(), 0xD4.toByte(), 0xFE.toByte(), 0x28, 0x33)))
    }

    @Test
    fun simulationCommand_gradeAboveSint16Max_isClamped() {
        // 400 % -> 40000 -> clamped to 32767 (0x7FFF)
        val bytes = FtmsControlPoint.setIndoorBikeSimulation(gradePercent = 400.0)
        assertTrue(bytes.contentEquals(byteArrayOf(0x11, 0x00, 0x00, 0xFF.toByte(), 0x7F, 0x28, 0x33)))
    }

    @Test
    fun simulationCommand_gradeBelowSint16Min_isClamped() {
        // -400 % -> -40000 -> clamped to -32768 (0x8000)
        val bytes = FtmsControlPoint.setIndoorBikeSimulation(gradePercent = -400.0)
        assertTrue(bytes.contentEquals(byteArrayOf(0x11, 0x00, 0x00, 0x00, 0x80.toByte(), 0x28, 0x33)))
    }

    @Test
    fun simulationCommand_crrAboveUint8Max_isClamped() {
        // crr 1.0 -> 10000 -> clamped to 255
        val bytes = FtmsControlPoint.setIndoorBikeSimulation(gradePercent = 0.0, crr = 1.0)
        assertTrue(bytes.contentEquals(byteArrayOf(0x11, 0x00, 0x00, 0x00, 0x00, 0x0FF.toByte(), 0x33)))
    }

    @Test
    fun response_success_isParsed() {
        val response = parseControlPointResponse(byteArrayOf(0x80.toByte(), 0x11, 0x01))
        assertEquals(ControlPointResponse.Success(0x11), response)
    }

    @Test
    fun response_controlNotPermitted_isParsed() {
        val response = parseControlPointResponse(byteArrayOf(0x80.toByte(), 0x04, 0x05))
        assertEquals(ControlPointResponse.ControlNotPermitted(0x04), response)
    }

    @Test
    fun response_unrecognizedResultCode_mapsToUnknown() {
        val response = parseControlPointResponse(byteArrayOf(0x80.toByte(), 0x00, 0x7F))
        assertEquals(ControlPointResponse.Unknown(0x00, 0x7F), response)
    }

    @Test
    fun response_badFirstByte_returnsNull() {
        assertNull(parseControlPointResponse(byteArrayOf(0x00, 0x04, 0x01)))
        assertNull(parseControlPointResponse(byteArrayOf(0x81.toByte(), 0x04, 0x01)))
    }

    @Test
    fun response_tooShort_returnsNull() {
        assertNull(parseControlPointResponse(byteArrayOf(0x80.toByte(), 0x11)))
        assertNull(parseControlPointResponse(byteArrayOf(0x80.toByte())))
        assertNull(parseControlPointResponse(ByteArray(0)))
    }
}
