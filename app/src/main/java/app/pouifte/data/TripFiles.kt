package app.pouifte.data

import android.content.Context
import app.pouifte.domain.route.Place
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.FrozenRouteCodec
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/** Per-trip files (validated data model): route.bin, places.json, images.json, map.mbtiles. */
class TripFiles(context: Context) {
    private val root: File = File(context.filesDir, "trips")

    fun dir(tripId: Long): File = File(root, tripId.toString())

    fun saveRoute(tripId: Long, route: FrozenRoute) {
        dir(tripId).mkdirs()
        File(dir(tripId), "route.bin").writeBytes(FrozenRouteCodec.encode(route))
    }

    fun loadRoute(tripId: Long): FrozenRoute? {
        val file = File(dir(tripId), "route.bin")
        if (!file.exists()) return null
        return FrozenRouteCodec.decode(file.readBytes())
    }

    fun savePlaces(tripId: Long, places: List<Place>) {
        val json = Json { encodeDefaults = true }
        File(dir(tripId), "places.json").writeText(
            json.encodeToString(ListSerializer(Place.serializer()), places),
        )
    }

    fun loadPlaces(tripId: Long): List<Place> {
        val file = File(dir(tripId), "places.json")
        if (!file.exists()) return emptyList()
        return Json.decodeFromString(ListSerializer(Place.serializer()), file.readText())
    }

    fun mapFile(tripId: Long): File = File(dir(tripId), "map.mbtiles")

    /**
     * Tile ids (PMTiles/XYZ convention) already present in the archive, so a resumed preparation
     * only downloads what is missing. MBTiles stores rows south-up (TMS): convert back to y.
     */
    fun presentTileIds(tripId: Long): Set<Long> {
        val file = mapFile(tripId)
        if (!file.exists()) return emptySet()
        val ids = HashSet<Long>()
        runCatching {
            android.database.sqlite.SQLiteDatabase.openDatabase(
                file.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY,
            ).use { db ->
                db.rawQuery("SELECT zoom_level, tile_column, tile_row FROM tiles", null).use { c ->
                    while (c.moveToNext()) {
                        val z = c.getInt(0)
                        val x = c.getInt(1)
                        val row = c.getInt(2)
                        val y = ((1 shl z) - 1) - row
                        ids.add(app.pouifte.domain.map.zxyToTileId(z, x, y))
                    }
                }
            }
        }
        return ids
    }

    fun delete(tripId: Long) {
        dir(tripId).deleteRecursively()
    }
}
