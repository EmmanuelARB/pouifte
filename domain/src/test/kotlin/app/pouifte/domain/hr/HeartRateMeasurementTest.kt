package app.pouifte.domain.hr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartRateMeasurementTest {
    @Test
    fun `uint8 heart rate with no optional fields`() {
        val sample = parseHeartRateMeasurement(byteArrayOf(0x00, 72))
        assertEquals(HeartRateSample(bpm = 72, sensorContact = null, energyExpendedKj = null, rrIntervalsMs = emptyList()), sample)
    }

    @Test
    fun `uint16 little-endian heart rate`() {
        val sample = parseHeartRateMeasurement(byteArrayOf(0x01, 0x2C, 0x01))
        assertEquals(300, sample?.bpm)
        assertNull(sample?.sensorContact)
        assertNull(sample?.energyExpendedKj)
        assertTrue(sample?.rrIntervalsMs?.isEmpty() == true)
    }

    @Test
    fun `contact status 3 means contact detected`() {
        val sample = parseHeartRateMeasurement(byteArrayOf(0x06, 72))
        assertEquals(true, sample?.sensorContact)
    }

    @Test
    fun `contact status 2 means supported but no contact`() {
        val sample = parseHeartRateMeasurement(byteArrayOf(0x04, 72))
        assertEquals(false, sample?.sensorContact)
    }

    @Test
    fun `energy expended present as uint16 little-endian kJ`() {
        val sample = parseHeartRateMeasurement(byteArrayOf(0x08, 72, 0x2C, 0x01))
        assertEquals(300, sample?.energyExpendedKj)
        assertEquals(72, sample?.bpm)
    }

    @Test
    fun `two RR intervals converted to milliseconds`() {
        // raw 1024 (1/1024 s units) -> 1000.0 ms, raw 512 -> 500.0 ms
        val sample = parseHeartRateMeasurement(byteArrayOf(0x10, 72, 0x00, 0x04, 0x00, 0x02))
        assertEquals(listOf(1000.0, 500.0), sample?.rrIntervalsMs)
    }

    @Test
    fun `truncated uint16 heart rate returns null`() {
        assertNull(parseHeartRateMeasurement(byteArrayOf(0x01, 0x2C)))
    }

    @Test
    fun `flags announce RR intervals but payload is too short`() {
        assertNull(parseHeartRateMeasurement(byteArrayOf(0x10, 72)))
    }

    @Test
    fun `empty payload returns null`() {
        assertNull(parseHeartRateMeasurement(ByteArray(0)))
    }
}
