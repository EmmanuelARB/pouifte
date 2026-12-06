package app.pouifte.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Chosen street image per km, as stored per trip; reconstructed at session time. */
@Serializable
data class StoredImage(
    val kmIndex: Int,
    val imageId: String,
    val kind: String,            // FORWARD | PANO | WRONG_DIRECTION
    val isPano: Boolean,
    val compassDeg: Double?,     // computed compass angle when known
    val lat: Double,
    val lon: Double,
    /** Step (km) between images when the trip was prepared; the session must use the same one. */
    val stepKm: Double = 1.0,
)

fun saveImages(context: Context, tripId: Long, images: List<StoredImage>) {
    val dir = File(File(context.filesDir, "trips"), tripId.toString())
    dir.mkdirs()
    File(dir, "images.json").writeText(
        Json { encodeDefaults = true }.encodeToString(ListSerializer(StoredImage.serializer()), images),
    )
}

fun loadImages(context: Context, tripId: Long): List<StoredImage> {
    val file = File(File(File(context.filesDir, "trips"), tripId.toString()), "images.json")
    if (!file.exists()) return emptyList()
    return Json.decodeFromString(ListSerializer(StoredImage.serializer()), file.readText())
}
