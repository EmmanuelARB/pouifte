package app.pouifte.domain.cadence

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull

class CscMeasurementTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun crankOnly() {
        val s = parseCscMeasurement(bytes(0x02, 0x10, 0x00, 0x00, 0x04))!!
        assertNull(s.wheelRevolutions)
        assertEquals(CrankData(16, 1024), s.crank)
    }

    @Test
    fun wheelAndCrank() {
        val s = parseCscMeasurement(bytes(0x03, 1, 0, 0, 0, 0x00, 0x08, 5, 0, 6, 0))!!
        assertEquals(1L, s.wheelRevolutions)
        assertEquals(2048, s.wheelEventTime)
        assertEquals(CrankData(5, 6), s.crank)
    }

    @Test
    fun wheelOnlyHasNoCrank() {
        assertNull(parseCscMeasurement(bytes(0x01, 1, 0, 0, 0, 0, 0))!!.crank)
    }

    @Test
    fun truncatedIsNull() {
        assertNull(parseCscMeasurement(bytes(0x02, 1, 0)))
        assertNull(parseCscMeasurement(bytes(0x03, 1, 0, 0, 0, 0, 0)))
        assertNull(parseCscMeasurement(ByteArray(0)))
    }

    @Test
    fun ninetyRpm() {
        val c = CadenceCalculator()
        assertNull(c.update(CrankData(100, 0)))
        // 3 revolutions in 2 s (2048 ticks) = 90 rpm.
        assertEquals(90, c.update(CrankData(103, 2048)))
    }

    @Test
    fun repeatedEventTimeMeansNoNewEvent() {
        val c = CadenceCalculator()
        c.update(CrankData(10, 100))
        assertNull(c.update(CrankData(10, 100)))
    }

    @Test
    fun countersWrap() {
        val c = CadenceCalculator()
        c.update(CrankData(65535, 65000))
        // 1 rev, 1024 ticks later, both counters wrapped: 60 rpm.
        assertEquals(60, c.update(CrankData(0, (65000 + 1024) and 0xFFFF)))
    }

    @Test
    fun noRevolutionBetweenEventsIsZero() {
        val c = CadenceCalculator()
        c.update(CrankData(10, 0))
        assertEquals(0, c.update(CrankData(10, 1024)))
    }

    @Test
    fun implausibleValueIsDropped() {
        val c = CadenceCalculator()
        c.update(CrankData(0, 0))
        assertNull(c.update(CrankData(40, 1024)))
        assertNotNull(c.update(CrankData(41, 2048)))
    }
}
