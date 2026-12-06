package app.pouifte.spike.map

import android.database.sqlite.SQLiteDatabase
import app.pouifte.pmtiles.HttpRangeSource
import app.pouifte.pmtiles.PmtilesReader
import app.pouifte.pmtiles.coverTiles
import app.pouifte.pmtiles.decompress
import app.pouifte.pmtiles.executePlan
import app.pouifte.pmtiles.planExtract
import app.pouifte.pmtiles.readMultiPolygonGeoJson
import app.pouifte.pmtiles.tileIdToZxy
import org.json.JSONArray
import java.io.File
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Extracts a trip corridor from the latest Protomaps daily build into an MBTiles file, on the
 * device. Downloads run on [THREADS] threads (go-pmtiles uses 4); a single writer thread owns the
 * SQLite transaction, since SQLite transactions are bound to one thread.
 */
object DeviceExtractor {
    private const val THREADS = 4
    private const val MAX_ZOOM = 14
    private const val BUILDS = "https://build-metadata.protomaps.dev/builds.json"

    data class Result(val build: String, val tiles: Int, val requests: Int, val downloadMb: Double, val seconds: Double)

    /** Latest daily build URL: builds are kept one week, so it is looked up, never hard-coded. */
    fun latestBuildUrl(): String {
        val json = URI(BUILDS).toURL().readText()
        val builds = JSONArray(json)
        val key = builds.getJSONObject(builds.length() - 1).getString("key")
        return "https://build.protomaps.com/$key"
    }

    fun extract(corridor: File, out: File, progress: (String) -> Unit): Result {
        val start = System.nanoTime()
        val url = latestBuildUrl()
        progress("Build: $url")
        val source = HttpRangeSource(url)
        val reader = PmtilesReader(source)
        val polygons = readMultiPolygonGeoJson(corridor)
        val points = polygons.flatMap { it.first() }
        val bounds = "${points.minOf { it.lon }},${points.minOf { it.lat }},${points.maxOf { it.lon }},${points.maxOf { it.lat }}"
        val wanted = coverTiles(polygons, MAX_ZOOM)
        progress("Planning ${wanted.size} tiles…")
        val plan = planExtract(reader, wanted)
        val metadata = String(
            decompress(
                source.read(reader.header.metadataOffset, reader.header.metadataLength.toInt()),
                reader.header.internalCompression,
            ),
        )
        progress("${plan.ranges.size} ranges, ${"%.0f".format(plan.downloadBytes / 1e6)} MB to download")

        val tmp = File(out.path + ".part").apply { delete() }
        val queue = LinkedBlockingQueue<Pair<Long, ByteArray>>(512)
        val done = Pair(-1L, ByteArray(0))
        val written = AtomicInteger()
        val writer = Thread {
            SQLiteDatabase.openOrCreateDatabase(tmp, null).use { db ->
                db.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
                db.execSQL("CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB)")
                db.beginTransaction()
                try {
                    val insert = db.compileStatement("INSERT INTO tiles VALUES (?, ?, ?, ?)")
                    while (true) {
                        val (id, bytes) = queue.take()
                        if (id < 0) break
                        val (z, x, y) = tileIdToZxy(id)
                        insert.bindLong(1, z.toLong())
                        insert.bindLong(2, x.toLong())
                        insert.bindLong(3, ((1L shl z) - 1) - y) // MBTiles rows are TMS (south up)
                        insert.bindBlob(4, bytes)
                        insert.executeInsert()
                        written.incrementAndGet()
                    }
                    listOf(
                        "name" to "pouifte corridor",
                        "format" to "pbf",
                        "minzoom" to "0",
                        "maxzoom" to "$MAX_ZOOM",
                        "bounds" to bounds,
                        "json" to metadata,
                        "attribution" to "© OpenStreetMap contributors, Protomaps",
                    ).forEach { (k, v) -> db.execSQL("INSERT INTO metadata VALUES (?, ?)", arrayOf(k, v)) }
                    db.execSQL("CREATE UNIQUE INDEX tile_index ON tiles (zoom_level, tile_column, tile_row)")
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }.apply { start() }

        val pool = Executors.newFixedThreadPool(THREADS)
        val failures = mutableListOf<Throwable>()
        plan.ranges.chunked((plan.ranges.size + THREADS - 1) / THREADS).forEach { chunk ->
            pool.execute {
                try {
                    executePlan(source, plan.copy(ranges = chunk)) { id, bytes -> queue.put(id to bytes) }
                } catch (t: Throwable) {
                    synchronized(failures) { failures.add(t) }
                }
            }
        }
        pool.shutdown()
        while (!pool.awaitTermination(2, TimeUnit.SECONDS)) {
            progress("${written.get()} / ${wanted.size} tiles, ${"%.0f".format(source.bytesRead / 1e6)} MB")
        }
        queue.put(done)
        writer.join()
        failures.firstOrNull()?.let { throw it }
        check(tmp.renameTo(out)) { "cannot rename $tmp" }
        File(tmp.path + "-journal").delete() // empty rollback journal left by SQLite
        return Result(url, written.get(), source.requests, source.bytesRead / 1e6, (System.nanoTime() - start) / 1e9)
    }
}
