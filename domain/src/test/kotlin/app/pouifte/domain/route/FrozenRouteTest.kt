package app.pouifte.domain.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrozenRouteTest {

    /** 10 km straight north along a meridian, 101 vertices 100 m apart, elevation 0 -> 500 m. */
    private fun meridianRoute(): FrozenRoute {
        val stepDeg = Math.toDegrees(100.0 / 6_371_008.8)
        val lats = DoubleArray(101) { it * stepDeg }
        val lons = DoubleArray(101) { 0.0 }
        val eles = DoubleArray(101) { it * 5.0 }
        return FrozenRoute(lats, lons, eles)
    }

    @Test
    fun `length of 10 km meridian route is about 10 000 m`() {
        val route = meridianRoute()
        assertTrue("length was ${route.lengthM}", Math.abs(route.lengthM - 10_000.0) <= 10.0)
    }

    @Test
    fun `positionAt half-way is about 5 km from start`() {
        val route = meridianRoute()
        val mid = route.positionAt(5000.0)
        val start = route.positionAt(0.0)
        val fromStart = distanceM(start, mid)
        assertTrue("mid was $fromStart from start", Math.abs(fromStart - 5_000.0) <= 1.0)
    }

    @Test
    fun `heading on a northbound meridian route is 0`() {
        val route = meridianRoute()
        for (d in listOf(0.0, 1234.0, 5000.0, 9_999.0)) {
            assertEquals("heading at d=$d", 0.0, route.headingAt(d), 1e-6)
        }
    }

    @Test
    fun `profile has 201 samples every 50 m`() {
        val profile = meridianRoute().profile
        assertEquals(50.0, profile.stepM, 0.0)
        assertEquals(201, profile.elevationsM.size)
        assertEquals(10_000.0, profile.lengthM, 1e-6)
    }

    @Test
    fun `grade is about 5 percent including at both ends`() {
        val profile = meridianRoute().profile
        assertEquals(5.0, profile.gradeAt(5000.0), 0.05)
        assertEquals(5.0, profile.gradeAt(0.0), 0.05)
        assertEquals(5.0, profile.gradeAt(profile.lengthM), 0.05)
    }

    @Test
    fun `ascent is 500 m and descent 0`() {
        val profile = meridianRoute().profile
        assertTrue("ascent was ${profile.ascentM}", Math.abs(profile.ascentM - 500.0) <= 1.0)
        assertTrue("descent was ${profile.descentM}", Math.abs(profile.descentM) <= 1.0)
    }

    @Test
    fun `positionAt clamps outside 0 and length`() {
        val route = meridianRoute()
        val first = route.positionAt(0.0)
        val clampedLow = route.positionAt(-100.0)
        assertEquals(first.lat, clampedLow.lat, 0.0)
        assertEquals(first.lon, clampedLow.lon, 0.0)
        val last = route.positionAt(route.lengthM)
        val clampedHigh = route.positionAt(route.lengthM + 100.0)
        assertEquals(last.lat, clampedHigh.lat, 0.0)
        assertEquals(last.lon, clampedHigh.lon, 0.0)
    }

    @Test
    fun `route with consecutive duplicate points has no NaN anywhere`() {
        val stepDeg = Math.toDegrees(100.0 / 6_371_008.8)
        val lats = doubleArrayOf(0.0, stepDeg, stepDeg, 2 * stepDeg, 3 * stepDeg)
        val lons = DoubleArray(5) { 0.0 }
        val eles = doubleArrayOf(0.0, 5.0, 5.0, 10.0, 15.0)
        val route = FrozenRoute(lats, lons, eles)
        assertTrue(route.lengthM.isFinite())
        var d = 0.0
        while (d <= route.lengthM) {
            val p = route.positionAt(d)
            assertFalse("NaN lat at d=$d", p.lat.isNaN())
            assertFalse("NaN lon at d=$d", p.lon.isNaN())
            assertTrue("NaN heading at d=$d", route.headingAt(d).isFinite())
            assertTrue("NaN elevation at d=$d", route.rawElevationAt(d).isFinite())
            d += 25.0
        }
        assertTrue(route.profile.elevationsM.all { it.isFinite() })
        // On a duplicate vertex, heading still resolves to the next real segment (north = 0).
        assertEquals(0.0, route.headingAt(route.cumulativeDistanceM(1)), 1e-6)
    }

    @Test
    fun `cumulativeDistanceM matches segment sums`() {
        val route = meridianRoute()
        assertEquals(0.0, route.cumulativeDistanceM(0), 0.0)
        for (i in 1 until route.pointCount) {
            assertTrue(route.cumulativeDistanceM(i) > route.cumulativeDistanceM(i - 1))
        }
        assertEquals(route.lengthM, route.cumulativeDistanceM(route.pointCount - 1), 1e-9)
    }

    @Test
    fun `constructor rejects mismatched or too small arrays`() {
        try {
            FrozenRoute(doubleArrayOf(0.0), doubleArrayOf(0.0), doubleArrayOf(0.0))
            throw AssertionError("expected IllegalArgumentException for single point")
        } catch (expected: IllegalArgumentException) {
        }
        try {
            FrozenRoute(doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0), doubleArrayOf(0.0, 1.0))
            throw AssertionError("expected IllegalArgumentException for mismatched sizes")
        } catch (expected: IllegalArgumentException) {
        }
    }
}
