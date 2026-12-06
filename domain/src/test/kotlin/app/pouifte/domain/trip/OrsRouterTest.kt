package app.pouifte.domain.trip

import app.pouifte.domain.route.GeoPoint
import app.pouifte.domain.route.distanceM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** ORS route parsing, checked against a real Paris -> Berlin cycling-road answer. */
class OrsRouterTest {

    // Real answer from https://api.heigit.org/openrouteservice/v2/directions/cycling-road/geojson,
    // profile cycling-road, elevation, fetched 2026-12-05.
    private val routeFile = File("../spikes/04-routing/out/ors-cycling-road.geojson")

    @Test
    fun `parses the real Paris-Berlin route`() {
        assumeTrue(routeFile.isFile)
        val result = OrsRouter.parseRoute(routeFile.readText())
        assertEquals(1, result.legs.size)
        assertEquals(21012, result.pointCount)
        // Declared distance, from the fixture's properties.summary.distance.
        assertEquals(1086801.8, result.totalDistanceM, 2.0)
        // Geometric cross-check: the haversine length of the coordinates agrees to ~1.6 m.
        val leg = result.legs[0]
        var geometricM = 0.0
        for (i in 1 until leg.lats.size) {
            geometricM += distanceM(GeoPoint(leg.lats[i - 1], leg.lons[i - 1]), GeoPoint(leg.lats[i], leg.lons[i]))
        }
        assertEquals(1086803.36, geometricM, 2.0)
        // GeoJSON order is lon, lat, elevation.
        assertEquals(2.348424, leg.lons[0], 1e-12)
        assertEquals(48.853484, leg.lats[0], 1e-12)
        assertEquals(37.0, leg.elevations[0], 1e-12)
    }

    @Test
    fun `one leg per feature`() {
        val body = """
            {"type":"FeatureCollection","features":[
              {"type":"Feature","geometry":{"type":"LineString","coordinates":[[2.0,48.0,10.0],[2.1,48.0,11.0]]},
               "properties":{"summary":{"distance":11000.0}}},
              {"type":"Feature","geometry":{"type":"LineString","coordinates":[[2.1,48.0,11.0],[2.15,48.05,12.0],[2.2,48.1,13.0]]},
               "properties":{"summary":{"distance":9000.5}}}
            ]}
        """.trimIndent()
        val result = OrsRouter.parseRoute(body)
        assertEquals(2, result.legs.size)
        assertEquals(5, result.pointCount)
        assertEquals(20000.5, result.totalDistanceM, 1e-9)
        assertEquals(2.0, result.legs[0].lons[0], 1e-12)
        assertEquals(48.1, result.legs[1].lats[2], 1e-12)
        assertEquals(13.0, result.legs[1].elevations[2], 1e-12)
    }

    @Test
    fun `bad json throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) { OrsRouter.parseRoute("<html>gateway timeout</html>") }
        assertThrows(IllegalArgumentException::class.java) { OrsRouter.parseRoute("""{"type":"FeatureCollection"}""") }
        assertThrows(IllegalArgumentException::class.java) {
            OrsRouter.parseRoute("""{"features":[{"geometry":{"type":"LineString","coordinates":[]}}]}""")
        }
    }
}
