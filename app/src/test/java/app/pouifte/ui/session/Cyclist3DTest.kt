package app.pouifte.ui.session

import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Cyclist3DTest {
    private val hip = Vec3(0.09, 0.97, -0.10)

    @Test
    fun boneLengthsAreKeptAtEveryCrankAngle() {
        for (deg in 0 until 360 step 15) {
            val foot = pedalPosition(Math.toRadians(deg.toDouble()), 1.0)
            val knee = kneePosition(hip, foot)
            assertEquals("thigh at $deg", 0.43, (knee - hip).length(), 0.005)
            val shin = (foot - knee).length()
            // Fully stretched legs are clamped, so the shin is only exact when the foot is reachable.
            if ((foot - hip).length() < 0.85) assertEquals("shin at $deg", 0.43, shin, 0.005)
            assertTrue("knee forward of the hip-foot line at $deg", knee.z >= hip.z - 0.01)
        }
    }

    @Test
    fun legsAreHalfATurnApart() {
        val a = pedalPosition(0.3, 1.0)
        val b = pedalPosition(0.3 + PI, -1.0)
        assertEquals(a.y - 0.28, -(b.y - 0.28), 1e-9)
    }

    @Test
    fun figureHasBothSexesAndStaysAboveGround() {
        for (female in listOf(false, true)) {
            val limbs = cyclistLimbs(1.0, female)
            assertTrue(limbs.size > 50)
            assertTrue(limbs.all { it.a.y > -0.01 && it.b.y > -0.01 })
        }
        // The female figure has a ponytail, the male one does not.
        assertEquals(1, cyclistLimbs(0.0, true).size - cyclistLimbs(0.0, false).size)
    }
}
