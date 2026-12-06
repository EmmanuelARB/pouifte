package app.pouifte.domain.physics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedIntegratorTest {
    private val model = RideModel(Rider(75.0, 1.78), Bike(10.0), Position.HOODS)
    private val steady200Flat = model.steadySpeedMps(200.0, 0.0)

    @Test
    fun `from rest 200 W on the flat converges to the steady speed in 120 s`() {
        val integrator = SpeedIntegrator(model)
        repeat(1200) { integrator.step(200.0, 0.0, 0.1) }
        assertEquals(steady200Flat, integrator.speedMps, steady200Flat * 0.005)
    }

    @Test
    fun `distance over the last 10 s matches the steady speed`() {
        val integrator = SpeedIntegrator(model)
        repeat(1100) { integrator.step(200.0, 0.0, 0.1) }
        var last10Distance = 0.0
        repeat(100) { last10Distance += integrator.step(200.0, 0.0, 0.1) }
        assertEquals(steady200Flat * 10.0, last10Distance, steady200Flat * 0.1)
    }

    @Test
    fun `one 2 s step equals twenty 0_1 s steps within 1 percent`() {
        val long = SpeedIntegrator(model)
        val longDistance = long.step(200.0, 0.0, 2.0)
        val short = SpeedIntegrator(model)
        var shortDistance = 0.0
        repeat(20) { shortDistance += short.step(200.0, 0.0, 0.1) }
        assertEquals(shortDistance, longDistance, shortDistance * 0.01)
    }

    @Test
    fun `zero power uphill from 30 km_h decelerates monotonically to exactly zero`() {
        val integrator = SpeedIntegrator(model, 30.0 / 3.6)
        var previous = integrator.speedMps
        var reachedZero = false
        repeat(1200) {
            integrator.step(0.0, 5.0, 0.1)
            val v = integrator.speedMps
            assertTrue("speed increased from $previous to $v", v <= previous)
            assertTrue("speed went negative: $v", v >= 0.0)
            if (v == 0.0) reachedZero = true
            previous = v
        }
        assertEquals(0.0, integrator.speedMps, 0.0)
        assertTrue("never reached exactly 0", reachedZero)
    }

    @Test
    fun `zero power downhill from rest reaches the coasting speed`() {
        val coasting = model.steadySpeedMps(0.0, -5.0)
        assertTrue(coasting > 0.0)
        val integrator = SpeedIntegrator(model)
        repeat(1200) { integrator.step(0.0, -5.0, 0.1) }
        assertTrue(
            "speed ${integrator.speedMps} below 95 % of coasting speed $coasting",
            integrator.speedMps >= 0.95 * coasting,
        )
    }

    @Test
    fun `low power downhill from rest also starts moving`() {
        val integrator = SpeedIntegrator(model)
        repeat(1200) { integrator.step(50.0, -5.0, 0.1) }
        val target = model.steadySpeedMps(50.0, -5.0)
        assertTrue(
            "speed ${integrator.speedMps} below 95 % of steady speed $target",
            integrator.speedMps >= 0.95 * target,
        )
    }

    @Test
    fun `zero power on the flat from rest stays at rest`() {
        val integrator = SpeedIntegrator(model)
        repeat(100) { integrator.step(0.0, 0.0, 0.1) }
        assertEquals(0.0, integrator.speedMps, 0.0)
    }
}
