package app.pouifte.spike.ble.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CyclingPowerMeasurementTest {

    private fun u16(value: Int): ByteArray =
        byteArrayOf((value and 0xFF).toByte(), ((value shr 8) and 0xFF).toByte())

    private fun s16(value: Int): ByteArray = u16(value and 0xFFFF)

    private fun u32(value: Long): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte()
    )

    @Test
    fun minimalMeasurement_flagsZero_powerOnly() {
        val parsed = parseCyclingPowerMeasurement(byteArrayOf(0x00, 0x00) + s16(150))
        assertNotNull(parsed)
        assertEquals(150, parsed!!.power)
        assertNull(parsed.pedalBalancePercent)
        assertNull(parsed.accumulatedTorque)
        assertNull(parsed.wheelRevs)
        assertNull(parsed.wheelEventTime)
        assertNull(parsed.crankRevs)
        assertNull(parsed.crankEventTime)
        assertNull(parsed.accumulatedEnergyKj)
    }

    @Test
    fun negativePower_decodesSignedSint16() {
        val parsed = parseCyclingPowerMeasurement(byteArrayOf(0x00, 0x00) + s16(-75))
        assertEquals(-75, parsed!!.power)
    }

    @Test
    fun pedalBalanceAndAccumulatedTorque_bits0And2_convertNaturalUnits() {
        // flags = bit0 | bit2 = 0x0005; balance raw 200 -> 100.0 %; torque raw 64 -> 2.0 N·m
        val parsed = parseCyclingPowerMeasurement(
            byteArrayOf(0x05, 0x00) + s16(200) + byteArrayOf(200.toByte()) + u16(64)
        )
        assertEquals(100.0, parsed!!.pedalBalancePercent!!, 1e-9)
        assertEquals(2.0, parsed.accumulatedTorque!!, 1e-9)
    }

    @Test
    fun crankData_bit5_parsesCrankRevsAndEventTime() {
        // flags = bit5 = 0x0020; crank revs 1234, event time 4096 (4.0 s at 1/1024 s)
        val parsed = parseCyclingPowerMeasurement(
            byteArrayOf(0x20, 0x00) + s16(100) + u16(1234) + u16(4096)
        )
        assertEquals(1234, parsed!!.crankRevs)
        assertEquals(4096, parsed.crankEventTime)
        assertNull(parsed.wheelRevs)
    }

    @Test
    fun wheelAndCrankData_bits4And5_fieldOrderIsWheelThenCrank() {
        // flags = bit4 | bit5 = 0x0030; wheel revs 100000, wheel time 2048, crank revs 50, crank time 1024
        val parsed = parseCyclingPowerMeasurement(
            byteArrayOf(0x30, 0x00) + s16(100) +
                u32(100000L) + u16(2048) + u16(50) + u16(1024)
        )
        assertEquals(100000L, parsed!!.wheelRevs)
        assertEquals(2048, parsed.wheelEventTime)
        assertEquals(50, parsed.crankRevs)
        assertEquals(1024, parsed.crankEventTime)
    }

    @Test
    fun accumulatedEnergy_bit11_parsesKilojoules() {
        // flags = bit11 = 0x0800; energy 250 kJ
        val parsed = parseCyclingPowerMeasurement(byteArrayOf(0x00, 0x08) + s16(100) + u16(250))
        assertEquals(250, parsed!!.accumulatedEnergyKj)
    }

    @Test
    fun truncatedArray_shorterThanFlagsAndPower_returnsNull() {
        assertNull(parseCyclingPowerMeasurement(byteArrayOf(0x00, 0x00, 0x64)))
        assertNull(parseCyclingPowerMeasurement(byteArrayOf(0x00)))
        assertNull(parseCyclingPowerMeasurement(ByteArray(0)))
    }

    @Test
    fun truncatedArray_flagsAnnounceCrankDataButBytesMissing_returnsNull() {
        // bit5 set but no crank bytes after flags + power
        assertNull(parseCyclingPowerMeasurement(byteArrayOf(0x20, 0x00) + s16(100)))
    }

    @Test
    fun truncatedArray_flagsAnnounceEnergyAfterSkippedFields_returnsNull() {
        // bits 4|5|11 = 0x0830: wheel + crank + energy, wheel block truncated
        assertNull(
            parseCyclingPowerMeasurement(
                byteArrayOf(0x30, 0x08) + s16(100) + u32(1L) + u16(2) + u16(3)
            )
        )
    }

    @Test
    fun cadence_betweenSamples_normalDelta_computesRpm() {
        // 1 revolution in 1024 ticks (1 s) -> 60 rpm
        assertEquals(60.0, cadenceRpm(100, 1024, 101, 2048)!!, 1e-9)
    }

    @Test
    fun cadence_bothCountersRollOver_handles65536Wrap() {
        // revs: 3 - 65530 -> delta 9; time: 1256 - 65000 -> delta 1792 ticks = 1.75 s
        // rpm = 9 / 1.75 * 60
        assertEquals(308.57142857142856, cadenceRpm(65530, 65000, 3, 1256)!!, 1e-9)
    }

    @Test
    fun cadence_zeroTimeDelta_returnsNull() {
        assertNull(cadenceRpm(100, 1024, 105, 1024))
    }
}
