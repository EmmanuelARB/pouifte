package app.pouifte.domain.physics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyTest {
    @Test
    fun `1000 kJ of work burns about 996 kcal`() {
        val kcal = Energy.kcalFromWorkKj(1000.0)
        assertTrue("expected 995..997 but was $kcal", kcal in 995.0..997.0)
    }

    @Test
    fun `zero work burns zero kcal`() {
        assertEquals(0.0, Energy.kcalFromWorkKj(0.0), 0.0)
    }

    @Test
    fun `negative work is clamped to zero`() {
        assertEquals(0.0, Energy.kcalFromWorkKj(-42.0), 0.0)
    }
}
