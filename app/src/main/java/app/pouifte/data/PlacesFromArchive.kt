package app.pouifte.data

import android.database.sqlite.SQLiteDatabase
import app.pouifte.domain.map.decodePointLayer
import app.pouifte.domain.map.gunzipIfNeeded
import app.pouifte.domain.map.MvtPoint
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.Place
import app.pouifte.domain.route.placesAlongRoute
import java.io.File

/**
 * Towns along the route, decoded from the trip's own offline map rather than from the tiles
 * streamed during preparation: a resumed preparation only downloads the missing tiles, so the
 * stream is incomplete and would give a shorter town list (12 towns lost in testing).
 */
object PlacesFromArchive {
    private const val PLACES_ZOOM = 12

    fun read(tripId: Long, files: TripFiles, route: FrozenRoute, minPopulation: Long = 10_000): List<Place> {
        val map = files.mapFile(tripId)
        if (!map.exists()) return emptyList()
        val points = ArrayList<MvtPoint>()
        runCatching {
            SQLiteDatabase.openDatabase(map.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery(
                    "SELECT tile_column, tile_row, tile_data FROM tiles WHERE zoom_level = ?",
                    arrayOf(PLACES_ZOOM.toString()),
                ).use { c ->
                    while (c.moveToNext()) {
                        val x = c.getInt(0)
                        val row = c.getInt(1)
                        val y = ((1 shl PLACES_ZOOM) - 1) - row // TMS -> XYZ
                        val bytes = c.getBlob(2) ?: continue
                        points += decodePointLayer(gunzipIfNeeded(bytes), "places", PLACES_ZOOM, x, y)
                    }
                }
            }
        }
        return placesAlongRoute(points, route, minPopulation = minPopulation)
    }
}
