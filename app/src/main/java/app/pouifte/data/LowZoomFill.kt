package app.pouifte.data

import android.util.Log
import app.pouifte.domain.map.HttpRangeSource
import app.pouifte.domain.map.LonLat
import app.pouifte.domain.map.PmtilesReader
import app.pouifte.domain.map.coverTiles
import app.pouifte.domain.map.planExtract
import app.pouifte.domain.map.tileIdToZxy
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.trip.ProtomapsBuilds
import java.io.File
import java.util.TreeSet

/**
 * The corridor only holds tiles near the road, so the whole-trip overview showed a blank around
 * it. This adds the low zoom levels (0..[MAX_ZOOM]) over the route's bounding box, a few hundred
 * KB, from the same Protomaps build. Done once per trip (marker file), right after a preparation
 * or the first time an older trip's overview is opened; offline it is simply skipped until next time.
 */
object LowZoomFill {
    const val MAX_ZOOM = 7
    private const val TAG = "LowZoomFill"

    fun marker(files: TripFiles, tripId: Long) = File(files.dir(tripId), "lowzoom.done")

    fun isDone(files: TripFiles, tripId: Long) = marker(files, tripId).exists()

    /** Downloads and stores the missing low zoom tiles; returns how many were added. */
    suspend fun ensure(files: TripFiles, tripId: Long, route: FrozenRoute): Int {
        if (isDone(files, tripId) || !files.mapFile(tripId).exists()) return 0
        var minLon = Double.MAX_VALUE; var maxLon = -Double.MAX_VALUE
        var minLat = Double.MAX_VALUE; var maxLat = -Double.MAX_VALUE
        var d = 0.0
        while (true) {
            val p = route.positionAt(d.coerceAtMost(route.lengthM))
            if (p.lon < minLon) minLon = p.lon
            if (p.lon > maxLon) maxLon = p.lon
            if (p.lat < minLat) minLat = p.lat
            if (p.lat > maxLat) maxLat = p.lat
            if (d >= route.lengthM) break
            d += 1000.0
        }
        // Margin of half a span each side: the overview is framed wider than tall.
        val dLon = (maxLon - minLon) * 0.5 + 0.5
        val dLat = (maxLat - minLat) * 0.5 + 0.5
        val ring = listOf(
            LonLat(minLon - dLon, minLat - dLat), LonLat(maxLon + dLon, minLat - dLat),
            LonLat(maxLon + dLon, maxLat + dLat), LonLat(minLon - dLon, maxLat + dLat),
            LonLat(minLon - dLon, minLat - dLat),
        )
        val present = files.presentTileIds(tripId)
        val wanted = TreeSet(coverTiles(listOf(listOf(ring)), MAX_ZOOM).filterNot { it in present })
        if (wanted.isNotEmpty()) {
            val source = HttpRangeSource(ProtomapsBuilds.latestBuildUrl())
            val plan = planExtract(PmtilesReader(source), wanted)
            val writer = MbtilesWriter(files.mapFile(tripId).absolutePath)
            try {
                for (range in plan.ranges) {
                    val data = source.read(range.offset, range.length)
                    for (part in range.parts) {
                        val bytes = data.copyOfRange(part.offsetInRange, part.offsetInRange + part.length)
                        for (tileId in part.tileIds) {
                            val (z, x, y) = tileIdToZxy(tileId)
                            writer.insert(z, x, y, bytes)
                        }
                    }
                }
                writer.finish()
            } catch (t: Throwable) {
                writer.abort()
                throw t
            }
        }
        marker(files, tripId).writeText("z0-$MAX_ZOOM")
        Log.i(TAG, "trip $tripId: ${wanted.size} low zoom tiles added")
        return wanted.size
    }
}
