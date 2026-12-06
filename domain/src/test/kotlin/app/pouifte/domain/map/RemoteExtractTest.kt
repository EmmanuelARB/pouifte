package app.pouifte.domain.map

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Real-network check, run on demand only: POUIFTE_REMOTE=1 ./gradlew test --tests '*RemoteExtract*'
 * Extracts the Paris -> Berlin corridor straight from the Protomaps daily build and compares
 * every tile with the archive go-pmtiles extracted from the same build and corridor.
 */
class RemoteExtractTest {
    private val build = System.getenv("POUIFTE_BUILD") ?: "https://build.protomaps.com/20261205.pmtiles"
    private val corridor = File("../spikes/02-pmtiles/out/corridor-5km.geojson")
    private val reference = File("../spikes/02-pmtiles/out/corridor-5km-z14.pmtiles")

    @Test
    fun extractCorridorFromRemoteBuild() {
        assumeTrue(System.getenv("POUIFTE_REMOTE") == "1" && corridor.exists() && reference.exists())
        val wanted = coverTiles(readMultiPolygonGeoJson(corridor), 14)
        val remote = HttpRangeSource(build)
        val reader = PmtilesReader(remote)

        val t0 = System.nanoTime()
        val plan = planExtract(reader, wanted)
        val t1 = System.nanoTime()
        val directoryHttp = remote.requests

        val refReader = FileRangeSource(reference).use { refSource ->
            PmtilesReader(refSource).let { ref ->
                val sha = MessageDigest.getInstance("SHA-256")
                var checked = 0
                var different = 0
                executePlan(remote, plan) { id, bytes ->
                    val (z, x, y) = tileIdToZxy(id)
                    val expected = ref.tile(z, x, y)
                    if (expected == null || !expected.contentEquals(bytes)) different++
                    checked++
                    sha.update(bytes)
                }
                println("tiles checked=$checked different=$different")
                assertEquals(0, different)
                checked
            }
        }
        val t2 = System.nanoTime()
        println(
            "wanted=${wanted.size} missing=${plan.missingTileIds.size} ranges=${plan.ranges.size} " +
                "directoryHttp=$directoryHttp totalHttp=${remote.requests} " +
                "downloadMB=${"%.1f".format(remote.bytesRead / 1e6)} tileMB=${"%.1f".format(plan.tileBytes / 1e6)} " +
                "planS=${"%.1f".format((t1 - t0) / 1e9)} downloadS=${"%.1f".format((t2 - t1) / 1e9)} checked=$refReader",
        )
        assertEquals(wanted.size, refReader + plan.missingTileIds.size)
    }
}
