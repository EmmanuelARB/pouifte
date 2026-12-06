package app.pouifte.domain.trip

import app.pouifte.domain.imagery.StreetImage
import app.pouifte.domain.imagery.chooseImage
import app.pouifte.domain.map.FileRangeSource
import app.pouifte.domain.map.HttpRangeSource
import app.pouifte.domain.map.LonLat
import app.pouifte.domain.map.MvtPoint
import app.pouifte.domain.map.PmtilesReader
import app.pouifte.domain.map.RangeSource
import app.pouifte.domain.map.corridorPolygons
import app.pouifte.domain.map.coverTiles
import app.pouifte.domain.map.decodePointLayer
import app.pouifte.domain.map.decompress
import app.pouifte.domain.map.gunzipIfNeeded
import app.pouifte.domain.map.planExtract
import app.pouifte.domain.map.tileIdToZxy
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.Place
import app.pouifte.domain.route.placesAlongRoute
import java.io.File

/** One fully prepared trip in the domain's frozen form (parallel arrays). */
data class PreparedTrip(
    val route: FrozenRoute,
    val corridorTiles: Int,
    val downloadedTiles: Int,
    val downloadBytes: Long,
    val places: List<Place>,
    /** With null choices where nothing was found; only up to route end. */
    val images: List<KmImageChoice>,
    val mapBuildUrl: String,
    /** The Protomaps archive's metadata JSON (for the MBTiles "json" row). */
    val mapMetadataJson: String,
    /** "minLon,minLat,maxLon,maxLat" of the corridor. */
    val bounds: String,
    /** Corridor tiles dropped by [TripPreparer]'s tileFilter before planning (0 = nothing filtered). */
    val skippedTiles: Int = 0,
)

/** One element of preparation reporting; [Progress] wraps a phase tick. */
sealed interface PrepStep {
    val label: String

    data class Progress(val step: PrepStep, val done: Int, val total: Int) : PrepStep {
        override val label: String get() = step.label
    }
}

/** Phases of [TripPreparer.prepare], ticked through [TripPreparer]'s onProgress callback. */
enum class PrepPhase(val label: String) {
    ROUTING("Routing"),
    CORRIDOR("Corridor"),
    PLAN("Plan"),
    TILES("Tiles"),
    PLACES("Places"),
    IMAGES("Images"),
    DONE("Done"),
}

/**
 * Turns geocoded endpoints into a fully prepared trip: routing, corridor, tile extraction from a
 * Protomaps build, places, and street imagery. Every external effect (HTTP, tile sink) is an
 * injected lambda, so the whole pipeline is JVM-testable with fakes and local fixtures.
 *
 * The [buildUrl] lambda returns the Protomaps build URL. As a test seam it may also return an
 * absolute local file path: when [File] exists at that path the archive is read through a
 * [FileRangeSource] instead of an [HttpRangeSource], so the whole preparation can be exercised
 * offline against a local fixture. The same detection applies to the default [mapMetadata] reader.
 *
 * All lambdas run sequentially on the caller's coroutine; no threads are created.
 */
class TripPreparer(
    private val routeLegs: suspend () -> RouteResult,
    private val buildUrl: suspend () -> String,
    private val mapMetadata: suspend (url: String) -> String = DEFAULT_METADATA_READER,
    private val searchImages: suspend (point: LonLat, headingDeg: Double) -> List<StreetImage>,
    private val onProgress: (PrepPhase, done: Int, total: Int) -> Unit = { _, _, _ -> },
    private val onTile: suspend (tileId: Long, zxy: Triple<Int, Int, Int>, bytes: ByteArray) -> Unit,
    private val placeMinPopulation: Long = 10_000,
    private val imageStepKm: Double = 1.0,
    /** Resume seam: when non-null the ROUTING phase reuses it instead of calling [routeLegs]. */
    private val existingRoute: FrozenRoute? = null,
    /** Resume seam: applied to the corridor tile ids before planning, to drop already-stored tiles. */
    private val tileFilter: (java.util.SortedSet<Long>) -> java.util.SortedSet<Long> = { it },
    private val skipPlaces: Boolean = false,
    private val skipImages: Boolean = false,
    /** Used as the trip's places when [skipPlaces] is true. */
    private val existingPlaces: List<Place> = emptyList(),
) {

    /** Runs every phase in order: ROUTING -> CORRIDOR -> PLAN -> TILES -> PLACES -> IMAGES -> DONE. */
    suspend fun prepare(): PreparedTrip {
        // ROUTING: the legs' coordinates are concatenated, dropping the shared junction point
        // between legs; elevation kept as is. On resume the frozen route is reused as is and
        // routeLegs() is not called at all.
        val route = existingRoute ?: mergeLegs(routeLegs().legs)
        onProgress(PrepPhase.ROUTING, 1, 1)

        // CORRIDOR.
        val points = ArrayList<LonLat>(route.pointCount)
        for (i in 0 until route.pointCount) points.add(LonLat(route.longitudeAt(i), route.latitudeAt(i)))
        val polygons = corridorPolygons(points, CORRIDOR_WIDTH_M, CORRIDOR_TOLERANCE_M)
        val bounds = boundsString(polygons)
        onProgress(PrepPhase.CORRIDOR, 1, 1)

        val url = buildUrl()
        val source = openRangeSource(url)
        try {
            val reader = PmtilesReader(source)
            val metadataJson = mapMetadata(url)

            // PLAN. tileFilter may drop tiles that a previous (interrupted) run already stored:
            // corridorTiles keeps counting the whole corridor, skippedTiles the dropped ones.
            val corridor = coverTiles(polygons, MAX_ZOOM)
            val wanted = tileFilter(corridor)
            val plan = planExtract(reader, wanted)
            onProgress(PrepPhase.PLAN, 1, 1)

            // TILES: same streaming loop as executePlan, but the per-tile callback is suspend so
            // tiles are handed to [onTile] one at a time without buffering the whole plan.
            // Total counts only the tiles that will actually be streamed (missing ones excluded),
            // so the last tick has done == total.
            val total = plan.ranges.sumOf { range -> range.parts.sumOf { it.tileIds.size } }
            // Only z12 tiles are kept for the PLACES phase: a 5 km-wide corridor buffers a few
            // hundred z12 tiles at most, a few hundred KB, fine; other zooms are streamed and dropped.
            val z12Tiles = HashMap<Long, ByteArray>()
            var streamed = 0
            for (range in plan.ranges) {
                val data = source.read(range.offset, range.length)
                for (part in range.parts) {
                    val bytes = data.copyOfRange(part.offsetInRange, part.offsetInRange + part.length)
                    for (tileId in part.tileIds) {
                        val zxy = tileIdToZxy(tileId)
                        if (zxy.first == PLACES_ZOOM) z12Tiles[tileId] = bytes
                        onTile(tileId, zxy, bytes)
                        streamed++
                        onProgress(PrepPhase.TILES, streamed, total)
                    }
                }
            }
            if (total == 0) onProgress(PrepPhase.TILES, 0, 0)

            // PLACES: skipped entirely on resume, the caller's places are kept as is.
            val places = if (skipPlaces) {
                existingPlaces
            } else {
                val mvtPoints = ArrayList<MvtPoint>()
                for ((tileId, raw) in z12Tiles) {
                    val (z, x, y) = tileIdToZxy(tileId)
                    mvtPoints.addAll(decodePointLayer(gunzipIfNeeded(raw), PLACES_LAYER, z, x, y))
                }
                placesAlongRoute(mvtPoints, route, minPopulation = placeMinPopulation)
                    .also { onProgress(PrepPhase.PLACES, 1, 1) }
            }

            // IMAGES: sampleKmPoints every [imageStepKm] km, one radius search per sample,
            // classified against the route heading at the sample; null when the search is empty.
            // Skipped entirely on resume: no search call, no tick, empty list.
            val images = if (skipImages) {
                emptyList()
            } else {
                val samples = sampleKmPoints(route, 0.0, imageStepKm)
                val chosen = ArrayList<KmImageChoice>(samples.size)
                for ((index, sample) in samples.withIndex()) {
                    val candidates = searchImages(LonLat(sample.point.lon, sample.point.lat), sample.headingDeg)
                    chosen.add(KmImageChoice(sample.kmIndex, chooseImage(candidates, sample.headingDeg, sample.point)))
                    onProgress(PrepPhase.IMAGES, index + 1, samples.size)
                }
                chosen
            }

            onProgress(PrepPhase.DONE, 1, 1)

            return PreparedTrip(
                route = route,
                corridorTiles = corridor.size,
                downloadedTiles = streamed,
                downloadBytes = plan.downloadBytes,
                places = places,
                images = images,
                mapBuildUrl = url,
                mapMetadataJson = metadataJson,
                bounds = bounds,
                skippedTiles = corridor.size - wanted.size,
            )
        } finally {
            (source as? FileRangeSource)?.close()
        }
    }

    /** Concatenates the legs' parallel arrays, dropping a leg's first point when it repeats the
     *  previous leg's last point (the shared junction between consecutive ORS legs). */
    private fun mergeLegs(legs: List<RouteLeg>): FrozenRoute {
        require(legs.isNotEmpty()) { "no route legs" }
        val lats = ArrayList<Double>()
        val lons = ArrayList<Double>()
        val elevations = ArrayList<Double>()
        for (leg in legs) {
            require(
                leg.lats.size == leg.lons.size && leg.lats.size == leg.elevations.size,
            ) { "leg arrays must have the same size" }
            for (i in leg.lats.indices) {
                if (i == 0 && lats.isNotEmpty() &&
                    leg.lats[0] == lats.last() && leg.lons[0] == lons.last() && leg.elevations[0] == elevations.last()
                ) {
                    continue // shared junction point: keep a single copy
                }
                lats.add(leg.lats[i])
                lons.add(leg.lons[i])
                elevations.add(leg.elevations[i])
            }
        }
        return FrozenRoute(lats.toDoubleArray(), lons.toDoubleArray(), elevations.toDoubleArray())
    }

    /** "minLon,minLat,maxLon,maxLat" over the outer rings of the corridor polygons. */
    private fun boundsString(polygons: List<List<List<LonLat>>>): String {
        var minLon = Double.POSITIVE_INFINITY
        var minLat = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        for (polygon in polygons) {
            for (p in polygon[0]) {
                if (p.lon < minLon) minLon = p.lon
                if (p.lon > maxLon) maxLon = p.lon
                if (p.lat < minLat) minLat = p.lat
                if (p.lat > maxLat) maxLat = p.lat
            }
        }
        return "$minLon,$minLat,$maxLon,$maxLat"
    }

    companion object {
        const val CORRIDOR_WIDTH_M = 5_000.0
        const val CORRIDOR_TOLERANCE_M = 300.0
        const val MAX_ZOOM = 14
        private const val PLACES_ZOOM = 12
        private const val PLACES_LAYER = "places"

        /**
         * Test seam: a URL naming an existing local file is read from disk ([FileRangeSource]);
         * anything else goes through [HttpRangeSource]. Used by prepare() and the default
         * metadata reader so tests can inject a fixture path instead of a build URL.
         */
        private fun openRangeSource(url: String): RangeSource {
            val file = File(url)
            return if (file.isFile) FileRangeSource(file) else HttpRangeSource(url)
        }

        /**
         * Default [mapMetadata]: opens a range source on the build URL, reads the archive's
         * metadata section (header.metadataOffset/Length), decompresses it with the header's
         * internal compression, and returns it as a String.
         */
        private suspend fun defaultMapMetadata(url: String): String {
            val source = openRangeSource(url)
            try {
                val header = PmtilesReader(source).header
                val raw = source.read(header.metadataOffset, header.metadataLength.toInt())
                return String(decompress(raw, header.internalCompression), Charsets.UTF_8)
            } finally {
                (source as? FileRangeSource)?.close()
            }
        }

        private val DEFAULT_METADATA_READER: suspend (String) -> String = { url -> defaultMapMetadata(url) }
    }
}
