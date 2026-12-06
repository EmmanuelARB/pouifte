package app.pouifte.domain.route

import app.pouifte.domain.map.FileRangeSource
import app.pouifte.domain.map.PmtilesReader
import app.pouifte.domain.map.decodePointLayer
import app.pouifte.domain.map.gunzipIfNeeded
import app.pouifte.domain.map.tileIdToZxy
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Towns along the real Paris -> Berlin route, from the z12 places of the corridor archive. */
class PlacesRealRouteTest {
    private val routeFile = File("../spikes/04-routing/out/ors-cycling-road.geojson")
    private val archive = File("../spikes/02-pmtiles/out/corridor-5km-z14.pmtiles")

    @Test
    fun townsAlongParisBerlin() {
        assumeTrue(routeFile.exists() && archive.exists())
        val nums = Regex("""\[\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*]""")
            .findAll(routeFile.readText().substringAfter("\"coordinates\"").substringBefore("]]") + "]")
            .map { m -> m.groupValues.drop(1).map(String::toDouble) }.toList()
        val route = FrozenRoute(
            nums.map { it[1] }.toDoubleArray(), nums.map { it[0] }.toDoubleArray(), nums.map { it[2] }.toDoubleArray(),
        )
        val points = FileRangeSource(archive).use { src ->
            val reader = PmtilesReader(src)
            reader.tileEntries().flatMap { e -> (0 until e.runLength).map { e.tileId + it } }
                .filter { tileIdToZxy(it).first == 12 }
                .flatMap { id ->
                    val (z, x, y) = tileIdToZxy(id)
                    val bytes = reader.tile(z, x, y) ?: return@flatMap emptyList()
                    decodePointLayer(gunzipIfNeeded(bytes), "places", z, x, y)
                }.toList()
        }
        val places = placesAlongRoute(points, route, minPopulation = 10_000)
        println("decoded=${points.size} kept=${places.size}")
        places.forEach { println("%7.1f km  %-28s %8d  off %4.0f m".format(it.progressM / 1000, it.name, it.population, it.offRouteM)) }
        assertTrue(places.first().name == "Paris")
        assertTrue(places.any { it.name == "Berlin" })
    }
}
