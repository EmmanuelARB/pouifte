package app.pouifte.data

import android.database.sqlite.SQLiteDatabase

/**
 * MBTiles writer, schema as validated in spike 2b (read natively by MapLibre with
 * `mbtiles://`): TMS tile rows (y grows southwards), metadata rows including the Protomaps
 * archive's own JSON so vector layer descriptions survive, attribution kept.
 */
class MbtilesWriter(path: String) {
    private val db = SQLiteDatabase.openOrCreateDatabase(path, null)
    private var transactionTiles = 0

    init {
        db.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
        db.execSQL(
            "CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB)",
        )
        db.beginTransaction()
    }

    fun metadata(rows: Map<String, String>) {
        rows.forEach { (k, v) -> db.execSQL("INSERT INTO metadata VALUES (?, ?)", arrayOf(k, v)) }
    }

    /** Tiles are inserted in batches: one transaction per ~500 tiles keeps commits cheap. */
    fun insert(z: Int, x: Int, y: Int, bytes: ByteArray) {
        val stmt = db.compileStatement("INSERT INTO tiles VALUES (?, ?, ?, ?)")
        stmt.bindLong(1, z.toLong())
        stmt.bindLong(2, x.toLong())
        stmt.bindLong(3, ((1L shl z) - 1) - y) // XYZ -> TMS
        stmt.bindBlob(4, bytes)
        stmt.executeInsert()
        if (++transactionTiles >= 500) {
            db.setTransactionSuccessful()
            db.endTransaction()
            db.beginTransaction()
            transactionTiles = 0
        }
    }

    /** Creates the lookup index and commits the last transaction. */
    fun finish() {
        db.execSQL("CREATE UNIQUE INDEX tile_index ON tiles (zoom_level, tile_column, tile_row)")
        db.setTransactionSuccessful()
        db.endTransaction()
        db.close()
    }

    /** Failure path: nothing usable is left behind. */
    fun abort() {
        db.endTransaction()
        db.close()
    }
}
