package app.pouifte.domain.map

import app.pouifte.domain.route.GeoPoint
import app.pouifte.domain.route.distanceM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.cos

/**
 * Ports of the validated Python tests in spikes/02-pmtiles/test_corridor.py, plus the reference
 * route cross-check against go-pmtiles (8642 tiles at zoom 14) and duplicate/single-point cases.
 * Edge distances are measured with [distanceM] from app.pouifte.domain.route.
 */
class CorridorTest {

    companion object {
        /** Same constant as corridor.py; used only to build test geometries. */
        private const val EARTH_RADIUS_M = 6_371_008.8

        /** Reference route produced by the spikes tooling; may be absent (CI, fresh clone). */
        private val REFERENCE_ROUTE =
            File("../spikes/04-routing/out/ors-cycling-road.geojson")

        private fun geo(p: LonLat) = GeoPoint(lat = p.lat, lon = p.lon)
    }

    // ---- test-only geometry helpers (ported from test_corridor.py) ----

    /** Port of test_corridor.py's point_in_polygon: ray casting, ring 0 only. */
    private fun pointInRing(pt: LonLat, ring: List<LonLat>): Boolean {
        var inside = false
        for (i in 0 until ring.size - 1) { // skip the repeated closing vertex
            val a = ring[i]
            val b = ring[i + 1]
            if ((a.lat > pt.lat) != (b.lat > pt.lat)) {
                val xCross = a.lon + (pt.lat - a.lat) * (b.lon - a.lon) / (b.lat - a.lat)
                if (pt.lon < xCross) inside = !inside
            }
        }
        return inside
    }

    private fun pointInPolygons(pt: LonLat, polygons: List<List<List<LonLat>>>): Boolean =
        polygons.any { pointInRing(pt, it[0]) }

    /** Port of test_corridor.py's shoelace: positive area = counter-clockwise ring. */
    private fun shoelaceArea(ring: List<LonLat>): Double {
        var sum = 0.0
        for (i in 0 until ring.size - 1) {
            val a = ring[i]
            val b = ring[i + 1]
            sum += a.lon * b.lat - b.lon * a.lat
        }
        return sum / 2.0
    }

    private fun assertNoNaN(polygons: List<List<List<LonLat>>>) {
        for (polygon in polygons) {
            for (ring in polygon) {
                for (pt in ring) {
                    assertTrue("NaN/Inf lon in ring", !pt.lon.isNaN() && !pt.lon.isInfinite())
                    assertTrue("NaN/Inf lat in ring", !pt.lat.isNaN() && !pt.lat.isInfinite())
                }
            }
        }
    }

    // ---- Ports of TestDouglasPeucker ----

    @Test
    fun `straight line simplifies to first and last indices`() {
        val n = 1000
        val points = (0 until n).map { LonLat(2.0 + 1.0 * it / (n - 1), 50.0) }
        val simplified = simplify(points, 300.0)
        assertEquals(listOf(0, n - 1), simplified)
    }

    @Test
    fun `L shape keeps the corner`() {
        val points = listOf(LonLat(2.0, 50.0), LonLat(2.05, 50.0), LonLat(2.05, 50.05))
        val simplified = simplify(points, 100.0)
        assertEquals(listOf(0, 1, 2), simplified)
    }

    @Test
    fun `off-line point kept with small tolerance and dropped with large tolerance`() {
        val dLatDeg = Math.toDegrees(200.0 / EARTH_RADIUS_M) // 200 m north
        val points = listOf(
            LonLat(2.0, 50.0),
            LonLat(2.05, 50.0 + dLatDeg),
            LonLat(2.1, 50.0),
        )
        val kept = simplify(points, 100.0)
        assertEquals(listOf(0, 1, 2), kept)
        val dropped = simplify(points, 300.0)
        assertEquals(listOf(0, 2), dropped)
    }

    // ---- Port of TestRectangle ----

    /** 10 km east-west segment at latitude 50 degrees. */
    private fun eastSegment(): List<LonLat> {
        val lat = 50.0
        val dLonDeg = Math.toDegrees(10_000.0 / (EARTH_RADIUS_M * cos(Math.toRadians(lat))))
        return listOf(LonLat(2.0, lat), LonLat(2.0 + dLonDeg, lat))
    }

    @Test
    fun `rectangle is closed counter-clockwise and extended widthM on each side and beyond ends`() {
        val points = eastSegment()
        val widthM = 5_000.0
        val polygons = corridorPolygons(points, widthM, 300.0)
        assertEquals(1, polygons.size)
        val ring = polygons[0][0]

        // Closed ring: first point repeated last.
        assertEquals(5, ring.size)
        assertEquals(ring[0], ring[4])

        // Counter-clockwise: positive shoelace area in lon/lat.
        assertTrue("expected counter-clockwise ring", shoelaceArea(ring) > 0.0)

        // North edge is widthM (+/-1%) north of the segment (distanceM).
        val northLat = ring.maxOf { it.lat }
        val northPts = ring.filter { it.lat == northLat }
        val northMid = LonLat(northPts.map { it.lon }.average(), northLat)
        val segmentMid = LonLat((points[0].lon + points[1].lon) / 2.0, points[0].lat)
        assertTrue(
            "north edge ${distanceM(geo(northMid), geo(segmentMid))} not within 1% of $widthM",
            abs(distanceM(geo(northMid), geo(segmentMid)) - widthM) <= widthM * 0.01,
        )

        // East edge is widthM (+/-1%) beyond the segment end (distanceM).
        val eastLon = ring.maxOf { it.lon }
        val eastPts = ring.filter { it.lon == eastLon }
        val eastMid = LonLat(eastLon, eastPts.map { it.lat }.average())
        assertTrue(
            "east edge ${distanceM(geo(eastMid), geo(points[1]))} not within 1% of $widthM",
            abs(distanceM(geo(eastMid), geo(points[1])) - widthM) <= widthM * 0.01,
        )
    }

    // ---- Port of TestCoverage ----

    @Test
    fun `zig-zag route is fully covered by its corridor`() {
        val n = 20
        val points = (0..n).map {
            LonLat(2.0 + 0.2 * it / n, 50.0 + if (it % 2 == 1) 0.01 else 0.0) // ~1.1 km zig-zag
        }
        val polygons = corridorPolygons(points, 500.0, 1.0)
        assertEquals("one rectangle per simplified segment", n, polygons.size)
        for (pt in points) {
            assertTrue("route point $pt not covered by any rectangle", pointInPolygons(pt, polygons))
        }
    }

    // ---- Reference route: Python parity + go-pmtiles cross-check ----

    /**
     * Extracts the reference route's coordinates without parsing the whole ORS file: the text
     * between "coordinates" and the first "]]", plus the closing bracket. ORS "extras" elsewhere
     * in the file also contain number triples, so they must not be read; the first "]]" ends the
     * route's coordinates array. Numbers are then read as lon/lat/elevation triples.
     */
    private fun loadReferenceRoute(): List<LonLat> {
        val text = REFERENCE_ROUTE.readText()
        val start = text.indexOf("\"coordinates\"") + "\"coordinates\"".length
        assertTrue("coordinates array not found", start > "\"coordinates\"".length)
        val end = text.indexOf("]]", start)
        assertTrue("end of coordinates array not found", end > start)
        val coordsText = text.substring(start, end) + "]"
        val numberRegex = Regex("-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?")
        val nums = numberRegex.findAll(coordsText).map { it.value.toDouble() }.toList()
        assertEquals("expected lon/lat/elevation triples", 0, nums.size % 3)
        return (0 until nums.size step 3).map { LonLat(nums[it], nums[it + 1]) } // elevation dropped
    }

    @Test
    fun `reference route corridor gives 8642 tiles at zoom 14 like go-pmtiles`() {
        assumeTrue("reference route file not available", REFERENCE_ROUTE.exists())
        val points = loadReferenceRoute()
        assertTrue("unexpectedly small reference route", points.size > 1000)
        val polygons = corridorPolygons(points, 5_000.0, 300.0)
        assertTrue(polygons.isNotEmpty())
        val cover = coverTiles(polygons, 14)
        assertEquals("tiles at z14 for the reference corridor (go-pmtiles parity)", 8642, cover.size)
    }

    @Test
    fun `reference route simplifies strongly and stays covered like the Python test`() {
        assumeTrue("reference route file not available", REFERENCE_ROUTE.exists())
        val points = loadReferenceRoute()
        val simplified = simplify(points, 300.0)
        assertTrue(
            "simplified ${simplified.size} should be < ${points.size / 5}",
            simplified.size < points.size / 5,
        )
        val polygons = corridorPolygons(points, 5_000.0, 300.0)
        for (i in points.indices step 50) {
            assertTrue(
                "route point $i (${points[i]}) not inside the corridor",
                pointInPolygons(points[i], polygons),
            )
        }
    }

    // ---- Duplicate and single-point routes ----

    @Test
    fun `single point route gives one closed square of side twice widthM`() {
        val p = LonLat(2.0, 50.0)
        val widthM = 5_000.0
        val polygons = corridorPolygons(listOf(p), widthM, 300.0)
        assertNoNaN(polygons)
        assertEquals(1, polygons.size)
        val ring = polygons[0][0]
        assertEquals(5, ring.size)
        assertEquals(ring[0], ring[4])
        assertTrue(shoelaceArea(ring) > 0.0)
        // Side is 2*widthM: the midpoint of the north edge is widthM from the centre.
        val northLat = ring.maxOf { it.lat }
        val northPts = ring.filter { it.lat == northLat }
        val northMid = LonLat(northPts.map { it.lon }.average(), northLat)
        assertTrue(abs(distanceM(geo(northMid), geo(p)) - widthM) <= widthM * 0.01)
        assertTrue(pointInRing(p, ring))
    }

    @Test
    fun `route with all identical points gives one square and no NaN`() {
        val p = LonLat(2.0, 50.0)
        val polygons = corridorPolygons(listOf(p, p, p), 5_000.0, 300.0)
        assertNoNaN(polygons)
        assertEquals(1, polygons.size)
        assertEquals(5, polygons[0][0].size)
        assertTrue(pointInRing(p, polygons[0][0]))
    }

    @Test
    fun `route with duplicated consecutive points skips zero-length segments without NaN`() {
        val a = LonLat(2.0, 50.0)
        val b = LonLat(2.05, 50.0)
        val polygons = corridorPolygons(listOf(a, a, b, b, b), 5_000.0, 300.0)
        assertNoNaN(polygons)
        // simplify keeps indices 0 and 4 (b duplicated); exactly one usable segment remains.
        assertEquals(1, polygons.size)
        assertEquals(5, polygons[0][0].size)
        assertTrue(pointInRing(a, polygons[0][0]))
        assertTrue(pointInRing(b, polygons[0][0]))
    }
}
