package app.pouifte.domain.trip

import app.pouifte.domain.route.GeoPoint
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One leg of a route: parallel coordinate arrays (ORSLonLat elevation order, metres above sea
 * level) plus the distance the router itself declares for the leg.
 */
data class RouteLeg(
    val lons: DoubleArray,
    val lats: DoubleArray,
    val elevations: DoubleArray,
    val declaredDistanceM: Double,
)

/** Parsed route: one leg per GeoJSON feature of the answer. */
data class RouteResult(val legs: List<RouteLeg>) {
    val pointCount: Int get() = legs.sumOf { it.lons.size }
    val totalDistanceM: Double get() = legs.sumOf { it.declaredDistanceM }
}

/**
 * Routing through openrouteservice: a pure parser ([parseRoute]) plus a thin HTTP caller
 * ([route]) that sends one directions request per consecutive waypoint pair.
 */
object OrsRouter {

    // api.openrouteservice.org is dead (HTTP 410); api.heigit.org is the verified live host.
    private const val ENDPOINT = "https://api.heigit.org/openrouteservice/v2/directions/cycling-road/geojson"

    /** Parses an ORS directions GeoJSON body: one [RouteLeg] per feature, in feature order. */
    fun parseRoute(body: String): RouteResult {
        val root = try {
            Json.parseToJsonElement(body)
        } catch (e: SerializationException) {
            throw IllegalArgumentException("not ORS GeoJSON: ${e.message}", e)
        }
        val features = root.jsonObject["features"]?.jsonArray
            ?: throw IllegalArgumentException("no features array in ORS answer")
        val legs = features.map { feature ->
            val obj = feature.jsonObject
            val coordinates = obj["geometry"]?.jsonObject?.get("coordinates")?.jsonArray
                ?: throw IllegalArgumentException("feature without geometry.coordinates")
            val n = coordinates.size
            val lons = DoubleArray(n)
            val lats = DoubleArray(n)
            val elevations = DoubleArray(n)
            for (i in 0 until n) {
                val c = coordinates[i].jsonArray
                lons[i] = c[0].jsonPrimitive.double
                lats[i] = c[1].jsonPrimitive.double
                elevations[i] = if (c.size > 2) c[2].jsonPrimitive.double else 0.0
            }
            val declaredDistanceM = obj["properties"]?.jsonObject?.get("summary")?.jsonObject
                ?.get("distance")?.jsonPrimitive?.double
                ?: throw IllegalArgumentException("feature without properties.summary.distance")
            RouteLeg(lons, lats, elevations, declaredDistanceM)
        }
        return RouteResult(legs)
    }

    /**
     * Routes through consecutive waypoint pairs ([waypoints] in GeoPoint lat/lon order); one
     * ORS request per pair, with elevation. Throws [TooManyRequestsException] on HTTP 429.
     */
    suspend fun route(waypoints: List<GeoPoint>, orsKey: String): RouteResult {
        require(waypoints.size >= 2) { "need at least 2 waypoints, got ${waypoints.size}" }
        val legs = (0 until waypoints.size - 1).flatMap { i ->
            val a = waypoints[i]
            val b = waypoints[i + 1]
            val body = """{"coordinates":[[${a.lon},${a.lat}],[${b.lon},${b.lat}]],"elevation":true}"""
            parseRoute(httpPostJson(ENDPOINT, mapOf("Authorization" to orsKey), body)).legs
        }
        return RouteResult(legs)
    }
}
