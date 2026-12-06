package app.pouifte.domain.imagery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for the equirectangular 360° panorama forward crop window. */
class PanoCropTest {

    private val EPS = 1e-9

    @Test
    fun `heading equal to camera centres the window`() {
        val crop = panoForwardCrop(cameraDeg = 30.0, headingDeg = 30.0)
        assertEquals(0.375, crop.startX, EPS)
        assertEquals(0.25, crop.widthX, EPS)
        assertEquals(0.25, crop.startY, EPS)
        assertEquals(0.5, crop.heightY, EPS)
    }

    @Test
    fun `default fov is 90 degrees`() {
        assertEquals(90.0 / 360.0, panoForwardCrop(0.0, 0.0).widthX, EPS)
        assertEquals(45.0 / 360.0, panoForwardCrop(0.0, 0.0, fovDeg = 45.0).widthX, EPS)
    }

    /** Centre of the window as a fraction in [0, 1), taking wrap-around into account. */
    private fun centreFrac(crop: PanoCrop): Double = (crop.startX + crop.widthX / 2.0) % 1.0

    @Test
    fun `heading camera plus 90 is centred on 0_75`() {
        val crop = panoForwardCrop(cameraDeg = 30.0, headingDeg = 120.0)
        assertEquals(0.75, centreFrac(crop), EPS)
        assertEquals(0.625, crop.startX, EPS)
    }

    @Test
    fun `heading camera minus 170 wraps around the right edge`() {
        val crop = panoForwardCrop(cameraDeg = 30.0, headingDeg = 30.0 - 170.0)
        assertEquals(10.0 / 360.0, centreFrac(crop), 1e-9)
        assertTrue("start ${crop.startX} should be > 0.9", crop.startX > 0.9)
        assertTrue("window should wrap", crop.startX + crop.widthX > 1.0)
    }

    @Test
    fun `start is always in 0 to 1`() {
        var heading = -1080.0
        while (heading <= 1080.0) {
            for (fov in listOf(30.0, 90.0, 180.0, 359.0)) {
                val crop = panoForwardCrop(cameraDeg = 37.5, headingDeg = heading, fovDeg = fov)
                assertTrue("start ${crop.startX}", crop.startX >= 0.0 && crop.startX < 1.0)
                assertTrue("width ${crop.widthX}", crop.widthX in 0.0..1.0)
            }
            heading += 7.0
        }
    }

    @Test
    fun `window centre column looks along the heading`() {
        // Fraction of the width that looks at headingDeg: (heading - camera + 180) mod 360 / 360.
        for (delta in listOf(-180.0, -90.0, -10.0, 0.0, 45.0, 179.0)) {
            val crop = panoForwardCrop(cameraDeg = 10.0, headingDeg = 10.0 + delta)
            val centreAngleFrac = ((delta + 180.0) % 360.0 + 360.0) % 360.0 / 360.0
            assertEquals(centreAngleFrac, centreFrac(crop), 1e-9)
        }
    }
}
