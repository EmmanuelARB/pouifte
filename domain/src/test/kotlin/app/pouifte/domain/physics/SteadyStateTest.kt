package app.pouifte.domain.physics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reference values computed independently by the supervisor (rider 1.78 m / 75 kg, bike 10 kg, HOODS). */
class SteadyStateTest {
    private val model = RideModel(Rider(75.0, 1.78), Bike(10.0), Position.HOODS)

    @Test
    fun `frontal area matches Bassett 1999 reference`() {
        assertEquals(0.3392, frontalAreaM2(Rider(75.0, 1.78)), 0.0005)
    }

    @Test
    fun `aero drag area matches reference`() {
        assertEquals(0.2375, dragAreaM2(Rider(75.0, 1.78), Position.AERO), 0.0005)
    }

    @Test
    fun `drag area is drag coefficient times frontal area`() {
        val a = frontalAreaM2(Rider(75.0, 1.78))
        assertEquals(Position.AERO.dragCoefficient * a, dragAreaM2(Rider(75.0, 1.78), Position.AERO), 1e-12)
    }

    @Test
    fun `reference steady speeds in km_h`() {
        val cases = listOf(
            200.0 to 0.0 to 33.60,
            200.0 to 5.0 to 14.85,
            200.0 to 10.0 to 8.24,
            100.0 to 0.0 to 25.76,
            0.0 to -5.0 to 48.87,
            300.0 to -2.0 to 47.45,
        )
        for ((key, expectedKmh) in cases) {
            val (powerW, gradePercent) = key
            assertEquals(
                "power=$powerW grade=$gradePercent",
                expectedKmh,
                model.steadySpeedMps(powerW, gradePercent) * 3.6,
                0.05,
            )
        }
    }

    @Test
    fun `steady power inverts steady speed`() {
        val cases = listOf(
            0.0 to 0.0, 50.0 to 3.0, 100.0 to -5.0, 150.0 to 8.0,
            200.0 to 0.0, 250.0 to -2.0, 300.0 to 12.0, 400.0 to -8.0,
        )
        for ((powerW, gradePercent) in cases) {
            val v = model.steadySpeedMps(powerW, gradePercent)
            assertEquals(
                "power=$powerW grade=$gradePercent",
                powerW,
                model.steadyPowerW(v, gradePercent),
                0.01,
            )
        }
    }

    @Test
    fun `low power on steep climb gives a positive slow speed`() {
        val v = model.steadySpeedMps(30.0, 20.0)
        assertTrue("expected positive speed, got $v", v > 0.0)
        assertTrue(v * 3.6 < 5.0)
    }

    @Test
    fun `zero power uphill gives zero speed`() {
        assertEquals(0.0, model.steadySpeedMps(0.0, 5.0), 0.0)
    }

    @Test
    fun `total mass is rider plus bike`() {
        assertEquals(85.0, model.totalMassKg, 0.0)
    }
}
