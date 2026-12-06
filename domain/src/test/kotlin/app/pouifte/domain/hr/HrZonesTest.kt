package app.pouifte.domain.hr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HrZonesTest {
    private val maxHr = 190

    @Test
    fun `zone boundaries are rounded percentages of maxHr`() {
        val zs = HrZones.zones(maxHr)
        assertEquals(5, zs.size)
        assertEquals(95, zs[0].minBpm)
        assertEquals(114, zs[1].minBpm)
        assertEquals(133, zs[2].minBpm)
        assertEquals(152, zs[3].minBpm)
        assertEquals(171, zs[4].minBpm)
        assertEquals(190, zs[4].maxBpm)
    }

    @Test
    fun `labels and indices are Z1 to Z5`() {
        val zs = HrZones.zones(maxHr)
        zs.forEachIndexed { i, zone ->
            assertEquals(i + 1, zone.index)
            assertEquals("Z${i + 1}", zone.label)
        }
    }

    @Test
    fun `zoneFor just below 50 percent is null`() {
        assertNull(HrZones.zoneFor(94, maxHr))
    }

    @Test
    fun `zoneFor at Z1 lower bound returns Z1`() {
        assertEquals(1, HrZones.zoneFor(95, maxHr)?.index)
    }

    @Test
    fun `zoneFor 170 is Z4`() {
        assertEquals(4, HrZones.zoneFor(170, maxHr)?.index)
    }

    @Test
    fun `zoneFor 171 is Z5`() {
        assertEquals(5, HrZones.zoneFor(171, maxHr)?.index)
    }

    @Test
    fun `values above maxHr still belong to Z5`() {
        assertEquals(5, HrZones.zoneFor(250, maxHr)?.index)
    }

    @Test
    fun `non-positive maxHr yields empty zones and null zone`() {
        assertEquals(emptyList<HrZone>(), HrZones.zones(0))
        assertNull(HrZones.zoneFor(100, 0))
    }

    @Test
    fun `timeInZones ignores null and out-of-zone samples`() {
        val seconds = HrZones.timeInZones(listOf(100, null, 150, 200, 60), maxHr)
        assertEquals(mapOf(1 to 1, 3 to 1, 5 to 1), seconds)
    }
}
