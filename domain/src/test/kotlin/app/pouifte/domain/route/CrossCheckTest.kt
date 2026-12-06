package app.pouifte.domain.route

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Grades on the real route against values computed independently in Python by the supervisor. */
class CrossCheckTest {
    private val file = File("../spikes/04-routing/out/ors-cycling-road.geojson")

    @Test
    fun gradesMatchIndependentPythonComputation() {
        assumeTrue(file.exists())
        val nums = Regex("""\[\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*]""")
            // Only the geometry: ORS "extras" also contain [start, end, value] triples.
            .findAll(file.readText().substringAfter("\"coordinates\"").substringBefore("]]") + "]").map { m -> m.groupValues.drop(1).map(String::toDouble) }.toList()
        val route = FrozenRoute(
            nums.map { it[1] }.toDoubleArray(), nums.map { it[0] }.toDoubleArray(), nums.map { it[2] }.toDoubleArray(),
        )
        assertEquals(1_086_803.4, route.lengthM, 0.5)
        val expected = mapOf(1_000.0 to 4.0, 250_000.0 to 2.7265, 500_000.0 to -0.4545, 767_650.0 to 1.8268, 1_000_000.0 to 0.8119)
        expected.forEach { (d, g) -> assertEquals("grade at $d", g, route.profile.gradeAt(d), 0.001) }
    }
}
