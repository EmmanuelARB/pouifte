package app.pouifte.domain.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Random

/**
 * Tests against the real frozen route captured in spikes/04-routing.
 * Skipped (via Assume) when the input file is absent.
 */
class RealRouteFileTest {

    private val geojsonFile = sequenceOf(
        File("spikes/04-routing/out/ors-cycling-road.geojson"), // when run from the repo root
        File("../spikes/04-routing/out/ors-cycling-road.geojson") // default: Gradle runs tests from the module dir
    ).firstOrNull { it.isFile } ?: File("spikes/04-routing/out/ors-cycling-road.geojson")

    /** lon, lat, ele triples of the first feature's LineString, parsed with a minimal regex. */
    private fun loadRoute(): FrozenRoute {
        assumeTrue("real route file missing, skipping", geojsonFile.isFile)
        val text = geojsonFile.readText()
        val start = text.indexOf("\"coordinates\":[")
        require(start >= 0) { "no coordinates array in ${geojsonFile.name}" }
        val coordinates = text.substring(start + "\"coordinates\":[".length)
            .substringBefore("]]") // outer array closes with "]]; later properties may hold similar triples
        val regex = Regex("""\[(-?[\d.]+(?:[eE][-+]?\d+)?),(-?[\d.]+(?:[eE][-+]?\d+)?),(-?[\d.]+(?:[eE][-+]?\d+)?)\]""")
        val points = regex.findAll(coordinates).toList()
        require(points.size >= 2) { "parsed only ${points.size} points" }
        val lats = DoubleArray(points.size)
        val lons = DoubleArray(points.size)
        val eles = DoubleArray(points.size)
        for (i in points.indices) {
            val m = points[i].groupValues
            lons[i] = m[1].toDouble()
            lats[i] = m[2].toDouble()
            eles[i] = m[3].toDouble()
        }
        return FrozenRoute(lats, lons, eles)
    }

    @Test
    fun `real route length is between 1085 and 1089 km`() {
        val route = loadRoute()
        assertTrue("length was ${route.lengthM}", route.lengthM in 1_085_000.0..1_089_000.0)
    }

    @Test
    fun `real route positionAt moves away from start monotonically`() {
        val route = loadRoute()
        val start = route.positionAt(0.0)
        var previous = 0.0
        val sampleCount = 20
        for (k in 1..sampleCount) {
            val d = route.lengthM * k / sampleCount
            val p = route.positionAt(d)
            val fromStart = distanceM(start, p)
            assertTrue("distance from start decreased at d=$d: $fromStart < $previous",
                fromStart >= previous)
            if (k < sampleCount) previous = fromStart
        }
    }

    @Test
    fun `real route grades stay within plus or minus 25 percent`() {
        val route = loadRoute()
        val profile = route.profile
        for (k in profile.elevationsM.indices) {
            val d = k * profile.stepM
            val grade = profile.gradeAt(d)
            assertTrue("grade at d=$d was $grade", grade in -25.0..25.0)
        }
    }

    @Test
    fun `real route encodes to less than 600 KB`() {
        val route = loadRoute()
        val bytes = FrozenRouteCodec.encode(route)
        assertTrue("encoded size was ${bytes.size}", bytes.size < 600 * 1024)
        val decoded = FrozenRouteCodec.decode(bytes)
        assertEquals(route.pointCount, decoded.pointCount)
    }

    @Test
    fun `100 000 positionAt calls take less than 1 second`() {
        val route = loadRoute()
        val rnd = Random(42)
        val ds = DoubleArray(100_000) { rnd.nextDouble() * route.lengthM }
        val start = System.nanoTime()
        var sink = 0.0
        for (d in ds) sink += route.positionAt(d).lat
        val elapsedS = (System.nanoTime() - start) / 1e9
        assertTrue("sink=$sink guards DCE", sink.isFinite())
        assertTrue("took $elapsedS s", elapsedS < 1.0)
    }
}
