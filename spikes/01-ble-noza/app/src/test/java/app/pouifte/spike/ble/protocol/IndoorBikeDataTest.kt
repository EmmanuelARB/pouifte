package app.pouifte.spike.ble.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IndoorBikeDataTest {

    private fun u16(value: Int): ByteArray =
        byteArrayOf((value and 0xFF).toByte(), ((value shr 8) and 0xFF).toByte())

    private fun s16(value: Int): ByteArray = u16(value and 0xFFFF)

    private fun u24(value: Long): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte()
    )

    @Test
    fun speedPresent_bit0Zero() {
        // flags = 0x0000 -> speed present; raw 3000 -> 30.0 km/h
        val parsed = parseIndoorBikeData(byteArrayOf(0x00, 0x00) + u16(3000))
        assertNotNull(parsed)
        assertEquals(30.0, parsed!!.speedKmh!!, 1e-9)
        assertNull(parsed.averageSpeedKmh)
        assertNull(parsed.powerWatts)
    }

    @Test
    fun speedAbsent_bit0One_butPowerStillParsed() {
        // flags = bit0 | bit6 = 0x0041 -> no speed field; power 250 W
        val parsed = parseIndoorBikeData(byteArrayOf(0x41, 0x00) + s16(250))
        assertNull(parsed!!.speedKmh)
        assertEquals(250, parsed.powerWatts)
    }

    @Test
    fun cadenceAndPower_bits2And6_convertNaturalUnits() {
        // flags = bit0 | bit2 | bit6 = 0x0045 (bit0 set -> no speed field);
        // cadence raw 122 -> 61.0 rpm; power 250 W
        val parsed = parseIndoorBikeData(byteArrayOf(0x45, 0x00) + u16(122) + s16(250))
        assertEquals(61.0, parsed!!.cadenceRpm!!, 1e-9)
        assertEquals(250, parsed.powerWatts)
        assertNull(parsed.averageCadenceRpm)
    }

    @Test
    fun totalDistance_bit4_decodesUint24() {
        // flags = bit0 | bit4 = 0x0011 (bit0 set -> no speed field); distance 1,000,000 m = 0x0F4240
        val parsed = parseIndoorBikeData(byteArrayOf(0x11, 0x00) + u24(1000000L))
        assertEquals(1000000L, parsed!!.totalDistanceMetres)
        assertNull(parsed.speedKmh)
    }

    @Test
    fun energyHeartRateAndTimers_decodeAllOptionalFields() {
        // flags = bits 0|8|9|10|11|12 = 0x1F01 (bit0 set -> no speed field)
        val parsed = parseIndoorBikeData(
            byteArrayOf(0x01, 0x1F) +
                u16(500) + // total energy kcal
                u16(600) + // energy per hour kcal
                byteArrayOf(12.toByte()) + // energy per minute kcal
                byteArrayOf(150.toByte()) + // heart rate bpm
                byteArrayOf(85.toByte()) + // MET raw -> 8.5
                u16(3600) + // elapsed s
                u16(600) // remaining s
        )
        assertEquals(500, parsed!!.totalEnergyKcal)
        assertEquals(600, parsed.energyPerHourKcal)
        assertEquals(12, parsed.energyPerMinuteKcal)
        assertEquals(150, parsed.heartRateBpm)
        assertEquals(8.5, parsed.metabolicEquivalent!!, 1e-9)
        assertEquals(3600, parsed.elapsedTimeSeconds)
        assertEquals(600, parsed.remainingTimeSeconds)
    }

    @Test
    fun resistance_uint8OneOctet_followedByPower_isParsedCorrectly() {
        // flags = bit0 | bit5 | bit6 = 0x0061; expected length 2+1+2 = 5 -> uint8 resistance
        val parsed = parseIndoorBikeData(byteArrayOf(0x61, 0x00, 0x07) + s16(250))
        assertEquals(7, parsed!!.resistanceLevel)
        assertEquals(250, parsed.powerWatts)
    }

    @Test
    fun withoutResistance_trailingByte_isIgnored() {
        // flags = bit0 | bit6 = 0x0041: power only, plus one unexpected trailing byte
        val parsed = parseIndoorBikeData(byteArrayOf(0x41, 0x00) + s16(180) + byteArrayOf(0x00))
        assertEquals(180, parsed!!.powerWatts)
        assertEquals(null, parsed.resistanceLevel)
    }

    @Test
    fun resistance_legacySint16TwoOctets_followedByPower_isParsedCorrectly() {
        // flags = 0x0061; expected length 5, actual 6 -> legacy sint16 resistance
        val parsed = parseIndoorBikeData(byteArrayOf(0x61, 0x00) + s16(-4) + s16(250))
        assertEquals(-4, parsed!!.resistanceLevel)
        assertEquals(250, parsed.powerWatts)
    }

    @Test
    fun negativeResistanceAndPower_decodeSigned() {
        // flags = bit5 | bit6 = 0x0060, bit0=0 so speed present; expected length
        // (uint8 resistance) = 2+2+1+2 = 7, actual 8 -> legacy sint16 resistance
        val parsed = parseIndoorBikeData(
            byteArrayOf(0x60, 0x00) + u16(3000) + s16(-4) + s16(-25)
        )
        assertEquals(-4, parsed!!.resistanceLevel)
        assertEquals(-25, parsed.powerWatts)
    }

    @Test
    fun truncatedArray_lengthMatchesNeitherExpectedNorLegacyVariant_returnsNull() {
        // flags = 0x0061 expects 5 bytes (uint8 resistance) or 6 (sint16); 4 bytes -> null
        assertNull(parseIndoorBikeData(byteArrayOf(0x61, 0x00, 0x07) + byteArrayOf(0xFA.toByte())))
    }

    @Test
    fun truncatedArray_flagsAnnounceDistanceButBytesMissing_returnsNull() {
        assertNull(parseIndoorBikeData(byteArrayOf(0x10, 0x00)))
        assertNull(parseIndoorBikeData(byteArrayOf(0x00, 0x00, 0xB8.toByte()))) // speed truncated
        assertNull(parseIndoorBikeData(ByteArray(0)))
    }
}
