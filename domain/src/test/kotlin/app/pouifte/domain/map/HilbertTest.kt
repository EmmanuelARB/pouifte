package app.pouifte.domain.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HilbertTest {
    private val specVectors = listOf(
        Triple(0, 0, 0) to 0L,
        Triple(1, 0, 0) to 1L,
        Triple(1, 0, 1) to 2L,
        Triple(1, 1, 1) to 3L,
        Triple(1, 1, 0) to 4L,
        Triple(2, 0, 0) to 5L,
        Triple(12, 3423, 1763) to 19078479L,
    )

    @Test
    fun `spec test vectors for zxyToTileId`() {
        for ((zxy, expected) in specVectors) {
            assertEquals("zxy=$zxy", expected, zxyToTileId(zxy.first, zxy.second, zxy.third))
        }
    }

    @Test
    fun `spec test vectors for tileIdToZxy`() {
        for ((zxy, expected) in specVectors) {
            assertEquals("tileId=$expected", zxy, tileIdToZxy(expected))
        }
    }

    @Test
    fun `round trip every tile of zooms 0 to 7`() {
        for (z in 0..7) {
            val side = 1 shl z
            for (x in 0 until side) {
                for (y in 0 until side) {
                    val tileId = zxyToTileId(z, x, y)
                    assertEquals("z=$z x=$x y=$y", Triple(z, x, y), tileIdToZxy(tileId))
                }
            }
        }
    }

    @Test
    fun `round trip a few zoom 15 and zoom 20 tiles`() {
        val samples = listOf(
            Triple(15, 16384, 11184),
            Triple(15, 0, 0),
            Triple(15, 32767, 32767),
            Triple(20, 524288, 393216),
            Triple(20, 1048575, 1048575),
            Triple(20, 0, 0),
        )
        for ((z, x, y) in samples) {
            val tileId = zxyToTileId(z, x, y)
            assertTrue(tileId > 0)
            assertEquals("z=$z x=$x y=$y", Triple(z, x, y), tileIdToZxy(tileId))
        }
    }
}
