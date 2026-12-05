package app.pouifte.spike.ble.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitnessMachineStatusTest {

    @Test
    fun status_0x12_simulationParametersChanged_decodesNaturalUnits() {
        // wind raw 1000 -> 1.0 m/s; grade raw 550 -> 5.5 %; crr raw 40 -> 0.004; cw raw 51 -> 0.51
        val status = parseFitnessMachineStatus(
            byteArrayOf(0x12, 0xE8.toByte(), 0x03, 0x26, 0x02, 0x28, 0x33)
        )
        assertTrue(status is FitnessMachineStatus.SimulationParametersChanged)
        status as FitnessMachineStatus.SimulationParametersChanged
        assertEquals(0x12, status.opCode)
        assertEquals(1.0, status.windSpeedMps, 1e-9)
        assertEquals(5.5, status.gradePercent, 1e-9)
        assertEquals(0.004, status.crr, 1e-9)
        assertEquals(0.51, status.cwKgPerM, 1e-9)
    }

    @Test
    fun status_0x12_withNegativeWindAndGrade_decodesSigned() {
        val status = parseFitnessMachineStatus(
            byteArrayOf(0x12, 0x3C, 0xF6.toByte(), 0xD4.toByte(), 0xFE.toByte(), 0x28, 0x33)
        )
        status as FitnessMachineStatus.SimulationParametersChanged
        assertEquals(-2.5, status.windSpeedMps, 1e-9)
        assertEquals(-3.0, status.gradePercent, 1e-9)
    }

    @Test
    fun status_0x12_truncated_returnsNull() {
        assertNull(parseFitnessMachineStatus(byteArrayOf(0x12, 0xE8.toByte(), 0x03, 0x26, 0x02, 0x28)))
        assertNull(parseFitnessMachineStatus(byteArrayOf(0x12)))
    }

    @Test
    fun status_0xFF_controlPermissionLost_hasNoParams() {
        val status = parseFitnessMachineStatus(byteArrayOf(0xFF.toByte()))
        assertEquals(FitnessMachineStatus.ControlPermissionLost, status)
        assertEquals(0xFF, status!!.opCode)
    }

    @Test
    fun status_otherOpcode_keepsRawParams() {
        val status = parseFitnessMachineStatus(byteArrayOf(0x02, 0x01, 0x02))
        assertTrue(status is FitnessMachineStatus.Other)
        status as FitnessMachineStatus.Other
        assertEquals(0x02, status.opCode)
        assertTrue(status.params.contentEquals(byteArrayOf(0x01, 0x02)))
    }

    @Test
    fun status_emptyArray_returnsNull() {
        assertNull(parseFitnessMachineStatus(ByteArray(0)))
    }
}
