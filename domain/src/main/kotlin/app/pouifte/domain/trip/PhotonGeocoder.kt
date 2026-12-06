package app.pouifte.domain.trip

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicLong

/** One Photon geocoding hit: display label and WGS84 coordinates. */
data class Geocoded(val label: String, val lat: Double, val lon: Double)

/**
 * Geocoding through photon.komoot.io: a pure parser ([parseResponse]) plus a thin HTTP caller
 * ([search]). Photon's terms of use ask to "please be fair", so [search] spaces consecutive
 * calls from this process at least [MIN_INTERVAL_MS] apart.
 */
object PhotonGeocoder {

    private const val ENDPOINT = "https://photon.komoot.io/api/"
    private const val MIN_INTERVAL_MS = 100L
    private val lastRequestAtMs = AtomicLong()

    /** Parses a Photon answer body into geocoding hits, in feature order. */
    fun parseResponse(body: String): List<Geocoded> {
        val root = Json.parseToJsonElement(body)
        val features = root.jsonObject["features"]?.jsonArray ?: return emptyList()
        return features.map { feature ->
            val obj = feature.jsonObject
            val properties = obj["properties"]?.jsonObject
            val name = properties.optString("name").orEmpty()
            val city = properties.optString("city")
            val coordinates = obj["geometry"]!!.jsonObject["coordinates"]!!.jsonArray
            Geocoded(
                label = if (city.isNullOrEmpty()) name else "$name, $city",
                lat = coordinates[1].jsonPrimitive.double,
                lon = coordinates[0].jsonPrimitive.double,
            )
        }
    }

    /** Forward geocoding; [limit] caps the number of hits (Photon default page size is 10). */
    suspend fun search(query: String, limit: Int = 1): List<Geocoded> {
        val url = "${ENDPOINT}?q=${URLEncoder.encode(query, "UTF-8")}&limit=$limit"
        fairSleep()
        try {
            return parseResponse(httpGetText(url))
        } finally {
            lastRequestAtMs.set(System.currentTimeMillis())
        }
    }

    /** Blocks until at least [MIN_INTERVAL_MS] have passed since the previous call, if any. */
    private fun fairSleep() {
        val last = lastRequestAtMs.get()
        if (last != 0L) {
            val waitMs = MIN_INTERVAL_MS - (System.currentTimeMillis() - last)
            if (waitMs > 0) Thread.sleep(waitMs)
        }
    }
}

/** Nullable string member of a JSON object; null when the member is absent, null, or not a primitive. */
private fun JsonObject?.optString(key: String): String? =
    this?.get(key)?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.contentOrNull
