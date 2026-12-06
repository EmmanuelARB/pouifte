package app.pouifte.domain.trip

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Protomaps country archives: a pure parser ([parseBuilds]) plus a thin HTTP caller
 * ([latestBuildUrl]) over the public build metadata.
 */
object ProtomapsBuilds {

    private const val METADATA_URL = "https://build-metadata.protomaps.dev/builds.json"
    private const val BUILDS_BASE_URL = "https://build.protomaps.com/"

    /** Build keys ("20261206.pmtiles" style), in the order of the metadata file (oldest first). */
    fun parseBuilds(body: String): List<String> {
        val builds = Json.parseToJsonElement(body).jsonArray
        return builds.map { entry ->
            entry.jsonObject["key"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalArgumentException("build entry without a string 'key': $entry")
        }
    }

    /** URL of the newest archive on the public build bucket. */
    suspend fun latestBuildUrl(): String = BUILDS_BASE_URL + parseBuilds(httpGetText(METADATA_URL)).last()
}
