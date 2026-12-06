package app.pouifte.domain.route

import kotlinx.serialization.Serializable

import app.pouifte.domain.map.MvtPoint
import kotlin.math.cos
import kotlin.math.sqrt

/** A named place projected onto a [FrozenRoute]. */
/** A named town along the frozen route. Serializable to be stored as a per-trip file. */
@kotlinx.serialization.Serializable
data class Place(
    val name: String,
    val kind: String,
    val population: Long,
    val lat: Double,
    val lon: Double,
    val progressM: Double,
    val offRouteM: Double,
)

/** Mean Earth radius in metres, matching GeoMath. */
private const val EARTH_RADIUS_M = 6_371_008.8

private const val DEG_TO_RAD = Math.PI / 180.0

/**
 * Keeps point features with kind == "locality" and population >= [minPopulation],
 * projects each onto the nearest point of any route segment (local equirectangular
 * projection per segment), keeps those within [maxOffRouteM], deduplicates by name
 * keeping the place closest to the route, and sorts by progress along the route.
 */
fun placesAlongRoute(
    points: List<MvtPoint>,
    route: FrozenRoute,
    minPopulation: Long = 2_500,
    maxOffRouteM: Double = 3_000.0,
): List<Place> {
    val segments = Segments(route)
    val byName = LinkedHashMap<String, Place>()
    for (point in points) {
        val name = point.properties["name"] as? String ?: continue
        val kind = point.properties["kind"] as? String ?: continue
        if (kind != "locality") continue
        val population = populationOf(point.properties) ?: continue
        if (population < minPopulation) continue
        val projection = segments.project(point.lat, point.lon)
        if (projection.offRouteM > maxOffRouteM) continue
        val place = Place(name, kind, population, point.lat, point.lon, projection.progressM, projection.offRouteM)
        val existing = byName[name]
        if (existing == null || place.offRouteM < existing.offRouteM) byName[name] = place
    }
    return byName.values.sortedBy { it.progressM }
}

/** Extracts a population number from feature properties, tolerating Long/Int/Double/String. */
private fun populationOf(properties: Map<String, Any>): Long? = when (val value = properties["population"]) {
    is Long -> value
    is Int -> value.toLong()
    is Double -> value.toLong()
    is String -> value.toLongOrNull()
    else -> null
}

/** Local equirectangular projection data of every route segment, precomputed once. */
private class Segments(route: FrozenRoute) {

    private val count = route.pointCount - 1
    private val cosLat0 = DoubleArray(count)
    private val x1 = DoubleArray(count)
    private val y1 = DoubleArray(count)
    private val dx = DoubleArray(count)
    private val dy = DoubleArray(count)
    private val startM = DoubleArray(count)
    private val lengthM = DoubleArray(count)

    init {
        for (i in 0 until count) {
            val lat1 = route.latitudeAt(i)
            val lat2 = route.latitudeAt(i + 1)
            val c = cos((lat1 + lat2) / 2.0 * DEG_TO_RAD)
            cosLat0[i] = c
            x1[i] = route.longitudeAt(i) * DEG_TO_RAD * c
            y1[i] = lat1 * DEG_TO_RAD
            dx[i] = route.longitudeAt(i + 1) * DEG_TO_RAD * c - x1[i]
            dy[i] = lat2 * DEG_TO_RAD - y1[i]
            startM[i] = route.cumulativeDistanceM(i)
            lengthM[i] = route.cumulativeDistanceM(i + 1) - startM[i]
        }
    }

    /** Nearest point on any segment: progress along the route and perpendicular-ish offset in metres. */
    fun project(lat: Double, lon: Double): Projection {
        val py = lat * DEG_TO_RAD
        var bestD2 = Double.MAX_VALUE
        var bestProgress = 0.0
        for (i in 0 until count) {
            // The point is scaled with the same per-segment cos(lat0) as the segment endpoints.
            val px = lon * DEG_TO_RAD * cosLat0[i]
            val segLen2 = dx[i] * dx[i] + dy[i] * dy[i]
            val t = if (segLen2 <= 0.0) 0.0
            else (((px - x1[i]) * dx[i] + (py - y1[i]) * dy[i]) / segLen2).coerceIn(0.0, 1.0)
            val ex = px - (x1[i] + t * dx[i])
            val ey = py - (y1[i] + t * dy[i])
            val d2 = ex * ex + ey * ey
            if (d2 < bestD2) {
                bestD2 = d2
                bestProgress = startM[i] + t * lengthM[i]
            }
        }
        return Projection(bestProgress, sqrt(bestD2) * EARTH_RADIUS_M)
    }
}

private data class Projection(val progressM: Double, val offRouteM: Double)

/**
 * Nearest/next/previous lookups over places sorted by progress along the route.
 * The input list may be unsorted; a sorted copy is kept internally.
 */
class PlaceIndex(places: List<Place>) {

    private val sorted: List<Place> = places.sortedBy { it.progressM }

    /** Nearest place by |progress - [progressM]|, null if there is no place. */
    fun nearest(progressM: Double): Place? {
        if (sorted.isEmpty()) return null
        // Binary search for the first place at or after progressM.
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].progressM < progressM) lo = mid + 1 else hi = mid
        }
        val before = sorted.getOrNull(lo - 1)
        val after = sorted.getOrNull(lo)
        return when {
            before == null -> after
            after == null -> before
            after.progressM - progressM < progressM - before.progressM -> after
            else -> before
        }
    }

    /** Next place strictly ahead of [progressM], null when none. */
    fun next(progressM: Double): Place? = sorted.firstOrNull { it.progressM > progressM }

    /** Last place at or behind [progressM], null when none. */
    fun previous(progressM: Double): Place? = sorted.lastOrNull { it.progressM <= progressM }
}
