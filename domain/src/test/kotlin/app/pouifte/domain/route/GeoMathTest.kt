package app.pouifte.domain.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoMathTest {

    @Test
    fun `Paris to Berlin is about 878 km`() {
        val paris = GeoPoint(48.8566, 2.3522)
        val berlin = GeoPoint(52.5200, 13.4050)
        val d = distanceM(paris, berlin)
        assertTrue("distance was $d", d in 877_000.0..880_000.0)
    }

    @Test
    fun `due north bearing is 0`() {
        val a = GeoPoint(48.0, 2.0)
        val b = GeoPoint(49.0, 2.0)
        assertEquals(0.0, bearingDeg(a, b), 1e-6)
    }

    @Test
    fun `due east at the equator is 90`() {
        val a = GeoPoint(0.0, 2.0)
        val b = GeoPoint(0.0, 3.0)
        assertEquals(90.0, bearingDeg(a, b), 1e-6)
    }
}
