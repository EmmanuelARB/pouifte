package app.pouifte.domain.trip

import app.pouifte.domain.imagery.ImageChoice
import app.pouifte.domain.imagery.StreetImage
import app.pouifte.domain.imagery.chooseImage
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.GeoPoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** The images chosen for one kilometre marker of the route; [choice] null when Mapillary had nothing there. */
data class KmImageChoice(val kmIndex: Int, val choice: ImageChoice?)

/** One sampling point every step along a route, with its kilometre index and the rider heading. */
data class KmSample(val kmIndex: Int, val point: GeoPoint, val headingDeg: Double)

private const val MAPILLARY_ENDPOINT = "https://graph.mapillary.com/images?"
private const val MAPILLARY_FIELDS =
    "id,captured_at,compass_angle,computed_compass_angle,is_pano,quality_score,computed_geometry,geometry"

/** Exact radius-search URL for one sample point (internal so the URL shape can be tested). */
internal fun buildsUrl(lat: Double, lon: Double): String =
    "${MAPILLARY_ENDPOINT}lat=$lat&lng=$lon&radius=50&limit=5&fields=$MAPILLARY_FIELDS"

/** Kilometre-indexed samples every [stepKm] kilometres from [startProgressM] along [route], up to its end. */
fun sampleKmPoints(route: FrozenRoute, startProgressM: Double, stepKm: Double): List<KmSample> {
    require(stepKm > 0.0) { "stepKm must be > 0, got $stepKm" }
    val stepM = stepKm * 1000.0
    val samples = ArrayList<KmSample>()
    var progress = startProgressM
    while (progress <= route.lengthM + 1e-6) {
        samples.add(KmSample(Math.round(progress / stepM).toInt(), route.positionAt(progress), route.headingAt(progress)))
        progress += stepM
    }
    return samples
}

/**
 * Mapillary street imagery along a route: a pure parser ([parseRadiusAnswer]) plus a thin HTTP
 * caller ([imagesAlong]) that runs one 50 m radius search per kilometre sample point.
 */
object MapillaryImages {

    /** Parses a Mapillary /images radius-search answer body, in data order. */
    fun parseRadiusAnswer(body: String): List<StreetImage> {
        val data = Json.parseToJsonElement(body).jsonObject["data"]?.jsonArray ?: return emptyList()
        return data.map { it.jsonObject.toStreetImage() }
    }

    /**
     * Radius search (50 m, at most 5 images) around every [KmSample] of the route between
     * [startProgressM] and the end; each answer is classified with [chooseImage] against the
     * rider heading. Empty answers yield a null [KmImageChoice.choice]. Throws
     * [TooManyRequestsException] on HTTP 429.
     */
    /**
     * One radius search (50 m, at most 5 images) at a point. The rider heading is NOT applied here:
     * call [chooseImage] on the result. Throws [TooManyRequestsException] on HTTP 429.
     */
    suspend fun searchAt(lat: Double, lon: Double, token: String): List<StreetImage> =
        parseRadiusAnswer(httpGetText(buildsUrl(lat, lon), mapOf("Authorization" to "OAuth $token")))

    suspend fun imagesAlong(
        route: FrozenRoute,
        startProgressM: Double,
        stepKm: Double,
        token: String,
    ): List<KmImageChoice> = sampleKmPoints(route, startProgressM, stepKm).map { sample ->
        val headers = mapOf("Authorization" to "OAuth $token")
        val images = parseRadiusAnswer(httpGetText(buildsUrl(sample.point.lat, sample.point.lon), headers))
        KmImageChoice(sample.kmIndex, chooseImage(images, sample.headingDeg, sample.point))
    }

    /**
     * Thumbnail URL of one image, resolved on demand: the CDN links are signed and short-lived, so
     * they are never stored with the trip (only image ids are).
     */
    suspend fun imageUrl(id: String, token: String, size: Int = 1024): String? {
        val body = httpGetText(
            "https://graph.mapillary.com/$id?fields=thumb_${size}_url",
            mapOf("Authorization" to "OAuth $token"),
        )
        return parseThumbUrl(body, size)
    }

    fun parseThumbUrl(body: String, size: Int = 1024): String? =
        Json.parseToJsonElement(body).jsonObject["thumb_${size}_url"]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.toStreetImage(): StreetImage {
        // Mapillary's own position estimate (computed_geometry) when present, raw geometry otherwise.
        val position = (this["computed_geometry"] ?: this["geometry"])?.jsonObject?.get("coordinates")?.jsonArray
            ?: throw IllegalArgumentException("image without geometry: $this")
        return StreetImage(
            id = this["id"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalArgumentException("image without id: $this"),
            capturedAtMs = this["captured_at"]?.jsonPrimitive?.longOrNull,
            compassDeg = this["compass_angle"]?.jsonPrimitive?.doubleOrNull,
            computedCompassDeg = this["computed_compass_angle"]?.jsonPrimitive?.doubleOrNull,
            isPano = this["is_pano"]?.jsonPrimitive?.booleanOrNull ?: false,
            qualityScore = this["quality_score"]?.jsonPrimitive?.doubleOrNull,
            lat = position[1].jsonPrimitive.double,
            lon = position[0].jsonPrimitive.double,
        )
    }
}
