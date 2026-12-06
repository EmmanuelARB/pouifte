package app.pouifte.domain.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TileCoverTest {

    @Test
    fun `tiny square inside one z14 tile gives that tile and its 14 ancestors`() {
        val (z, x, y) = Triple(14, 8192, 5432)
        val n = (1L shl z).toDouble()
        val lon = (x + 0.5) / n * 360.0 - 180.0
        val lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1.0 - 2.0 * (y + 0.5) / n))))
        val square = listOf(
            listOf(
                listOf(
                    LonLat(lon - 1e-5, lat - 1e-5), LonLat(lon + 1e-5, lat - 1e-5),
                    LonLat(lon + 1e-5, lat + 1e-5), LonLat(lon - 1e-5, lat + 1e-5),
                    LonLat(lon - 1e-5, lat - 1e-5),
                )
            )
        )
        val cover = coverTiles(square, 14)
        assertEquals("expected tile + 14 ancestors", 15, cover.size)
        assertTrue(cover.contains(zxyToTileId(z, x, y)))
        var cx = x.toLong()
        var cy = y.toLong()
        for (zoom in z downTo 1) {
            assertTrue("missing ancestor z=$zoom", cover.contains(zxyToTileId(zoom, cx.toInt(), cy.toInt())))
            cx /= 2
            cy /= 2
        }
    }

    @Test
    fun `square straddling the corner of four z10 tiles gives those four`() {
        val square = listOf(
            listOf(
                listOf(
                    LonLat(-0.0005, -0.0005), LonLat(0.0005, -0.0005),
                    LonLat(0.0005, 0.0005), LonLat(-0.0005, 0.0005),
                    LonLat(-0.0005, -0.0005),
                )
            )
        )
        val cover = coverTiles(square, 10)
        val expected = setOf(
            Triple(10, 511, 511), Triple(10, 512, 511),
            Triple(10, 511, 512), Triple(10, 512, 512),
        )
        val atZoom = cover.map { tileIdToZxy(it) }.filter { it.first == 10 }.toSet()
        assertEquals(expected, atZoom)
        // No tile of any zoom without its parent.
        for (id in cover) {
            val (z, x, y) = tileIdToZxy(id)
            if (z > 0) {
                assertTrue("z=$z x=$x y=$y missing parent", cover.contains(zxyToTileId(z - 1, x / 2, y / 2)))
            }
        }
    }

    @Test
    fun `reads multipolygon feature collections`() {
        val file = File.createTempFile("cover-test", ".geojson")
        file.writeText(
            """{"type":"FeatureCollection","features":[""" +
                """{"type":"Feature","properties":{},"geometry":{"type":"MultiPolygon","coordinates":[""" +
                """[[[1.0,2.0],[3.0,2.0],[3.0,4.0],[1.0,4.0],[1.0,2.0]]],""" +
                """[[[5.0,6.0],[7.0,6.0],[7.0,8.0],[5.0,8.0],[5.0,6.0]]]]}},""" +
                """{"type":"Feature","properties":{},"geometry":{"type":"Polygon","coordinates":""" +
                """[[[10.0,10.0],[11.0,10.0],[11.0,11.0],[10.0,11.0],[10.0,10.0]]]}}]}"""
        )
        try {
            val polygons = readMultiPolygonGeoJson(file)
            assertEquals(3, polygons.size)
            assertEquals(1, polygons[0].size)
            assertEquals(LonLat(1.0, 2.0), polygons[0][0][0])
            assertEquals(LonLat(5.0, 6.0), polygons[1][0][0])
            assertEquals(LonLat(10.0, 10.0), polygons[2][0][0])
        } finally {
            file.delete()
        }
    }
}
