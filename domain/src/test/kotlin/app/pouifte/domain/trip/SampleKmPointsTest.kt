package app.pouifte.domain.trip

import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.distanceM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kilometre sampling of a route, on a synthetic ~10.5 km straight eastward route along the equator. */
class SampleKmPointsTest {

    /** Degrees of longitude per metre at the equator (spherical Earth, same radius as GeoMath). */
    private val degLonPerM = 360.0 / (2.0 * Math.PI * 6_371_008.8)

    /** ~10.5 km route: 10 501 vertices spaced ~1 m apart, heading due east (90°) everywhere. */
    private fun route(): FrozenRoute {
        val n = 10_501
        return FrozenRoute(DoubleArray(n), DoubleArray(n) { it * degLonPerM }, DoubleArray(n))
    }

    @Test
    fun `eleven samples for a 10-5 km route at 1 km steps`() {
        val samples = sampleKmPoints(route(), 0.0, 1.0)
        assertEquals(11, samples.size)
        assertEquals((0..10).toList(), samples.map { it.kmIndex })
        for (i in 1 until samples.size) {
            assertEquals(1000.0, distanceM(samples[i - 1].point, samples[i].point), 1.0)
        }
        // Eastward along the equator: every heading is due east.
        assertTrue("headings ${samples.map { it.headingDeg }}", samples.all { Math.abs(it.headingDeg - 90.0) < 1e-6 })
    }

    @Test
    fun `startProgressM shifts the km indices, clamped at the route end`() {
        val samples = sampleKmPoints(route(), 5000.0, 1.0)
        assertEquals(6, samples.size)
        assertEquals((5..10).toList(), samples.map { it.kmIndex })
    }
}
