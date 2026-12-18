package app.pouifte.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChartsTest {
    @Test
    fun touchSelectsTheNearestSample() {
        assertEquals(0, chartIndexAt(0f, 100f, 11))
        assertEquals(2, chartIndexAt(19f, 100f, 11))
        assertEquals(5, chartIndexAt(50f, 100f, 11))
        assertEquals(8, chartIndexAt(81f, 100f, 11))
        assertEquals(10, chartIndexAt(100f, 100f, 11))
    }

    @Test
    fun dragOutsideTheChartClampsToItsEnds() {
        assertEquals(0, chartIndexAt(-20f, 100f, 11))
        assertEquals(10, chartIndexAt(120f, 100f, 11))
    }

    @Test
    fun invalidGeometryDoesNotSelectAnything() {
        assertNull(chartIndexAt(10f, 0f, 11))
        assertNull(chartIndexAt(10f, 100f, 1))
        assertNull(chartIndexAt(Float.NaN, 100f, 11))
        assertNull(chartIndexAt(10f, Float.POSITIVE_INFINITY, 11))
    }
}
