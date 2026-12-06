package app.pouifte.domain.trip

import app.pouifte.domain.imagery.ImageKind
import app.pouifte.domain.imagery.StreetImage
import app.pouifte.domain.map.LonLat
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.FrozenRouteCodec
import app.pouifte.domain.route.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.TreeSet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * Runs a suspend block to completion with nothing but the kotlin stdlib (:domain has no
 * kotlinx-coroutines dependency). [TripPreparer.prepare] never truly suspends, so the
 * coroutine runs synchronously on the calling thread; the latch is only a safeguard.
 */
private class Completable<T> : Continuation<T> {
    val done = CountDownLatch(1)
    var outcome: Result<T>? = null
    override val context: CoroutineContext get() = EmptyCoroutineContext
    override fun resumeWith(result: Result<T>) {
        outcome = result
        done.countDown()
    }
}

private fun <T> runPrep(block: suspend () -> T): T {
    val completion = Completable<T>()
    block.startCoroutine(completion)
    check(completion.done.await(60, TimeUnit.SECONDS)) { "block did not complete" }
    return completion.outcome!!.getOrThrow()
}

/**
 * TripPreparer end to end, offline: faked routing and imagery, and the real tiny Paris fixture
 * archive read through the file-path seam of [TripPreparer]'s buildUrl lambda.
 */
class TripPreparerTest {

    private val fixture = File("fixtures/paris-small.pmtiles")

    private val degLatPerM = 360.0 / (2.0 * Math.PI * 6_371_008.8)
    private val degLonPerM = degLatPerM / Math.cos(Math.toRadians(48.853))

    /** Records what the injected lambdas saw. */
    private class Recorder {
        val progress = mutableListOf<Triple<PrepPhase, Int, Int>>()
        val tiles = mutableListOf<Triple<Long, Triple<Int, Int, Int>, ByteArray>>()
        val metadataUrls = mutableListOf<String>()
    }

    /** ~1.5 km north from (48.853, 2.35), one vertex every ~10 m, elevation = metres from start. */
    private fun northLeg(): RouteLeg {
        val n = 151
        return RouteLeg(
            lons = DoubleArray(n) { 2.35 },
            lats = DoubleArray(n) { 48.853 + it * 10.0 * degLatPerM },
            elevations = DoubleArray(n) { it * 10.0 },
            declaredDistanceM = 1500.0,
        )
    }

    /** ~1.5 km east from [junctionLat]/[junctionLon] (the shared junction of [northLeg]). */
    private fun eastLeg(junctionLat: Double, junctionLon: Double): RouteLeg {
        val n = 151
        return RouteLeg(
            lons = DoubleArray(n) { junctionLon + it * 10.0 * degLonPerM },
            lats = DoubleArray(n) { junctionLat },
            elevations = DoubleArray(n) { 1500.0 + it * 10.0 },
            declaredDistanceM = 1500.0,
        )
    }

    /** Two hand-made legs whose last/first point is the same junction, like consecutive ORS legs. */
    private fun twoLegsSharingJunction(): List<RouteLeg> {
        val north = northLeg()
        val junctionLat = north.lats.last()
        val junctionLon = north.lons.last()
        return listOf(north, eastLeg(junctionLat, junctionLon))
    }

    /** ~[lengthM] straight eastward line through (48.853, 2.35), one vertex every ~10 m. */
    private fun straightEastLeg(lengthM: Double = 2_500.0): RouteLeg {
        val n = (lengthM / 10.0).toInt() + 1
        return RouteLeg(
            lons = DoubleArray(n) { 2.35 + it * 10.0 * degLonPerM },
            lats = DoubleArray(n) { 48.853 },
            elevations = DoubleArray(n) { it * 10.0 },
            declaredDistanceM = lengthM,
        )
    }

    /** Runs the whole preparation offline over the Paris fixture with faked routing/imagery. */
    private fun prepareTrip(
        legs: List<RouteLeg>,
        search: suspend (LonLat, Double) -> List<StreetImage> = { _, _ -> emptyList() },
    ): Pair<PreparedTrip, Recorder> {
        assumeTrue("fixture missing: run from the domain module directory", fixture.isFile)
        val rec = Recorder()
        val preparer = TripPreparer(
            routeLegs = { RouteResult(legs) },
            // Test seam: an absolute file path makes TripPreparer use a FileRangeSource.
            buildUrl = { fixture.absolutePath },
            mapMetadata = { url ->
                rec.metadataUrls.add(url)
                """{"fixture":true}"""
            },
            searchImages = search,
            onProgress = { phase, done, total -> rec.progress.add(Triple(phase, done, total)) },
            onTile = { tileId, zxy, bytes -> rec.tiles.add(Triple(tileId, zxy, bytes)) },
        )
        return runPrep { preparer.prepare() } to rec
    }

    /** Like [prepareTrip] but with the resume seams: existing route/places, tile filter, skips. */
    private fun prepareResumable(
        legs: List<RouteLeg>,
        tileFilter: (java.util.SortedSet<Long>) -> java.util.SortedSet<Long> = { it },
        existingRoute: FrozenRoute? = null,
        skipPlaces: Boolean = false,
        skipImages: Boolean = false,
        existingPlaces: List<Place> = emptyList(),
    ): Pair<PreparedTrip, Recorder> {
        assumeTrue("fixture missing: run from the domain module directory", fixture.isFile)
        val rec = Recorder()
        val preparer = TripPreparer(
            routeLegs = { RouteResult(legs) },
            buildUrl = { fixture.absolutePath },
            mapMetadata = { """{"fixture":true}""" },
            searchImages = { _, _ -> emptyList() },
            onProgress = { phase, done, total -> rec.progress.add(Triple(phase, done, total)) },
            onTile = { tileId, zxy, bytes -> rec.tiles.add(Triple(tileId, zxy, bytes)) },
            existingRoute = existingRoute,
            tileFilter = tileFilter,
            skipPlaces = skipPlaces,
            skipImages = skipImages,
            existingPlaces = existingPlaces,
        )
        return runPrep { preparer.prepare() } to rec
    }

    /** A tiny two-point eastward frozen route through the fixture area. */
    private fun tinyFrozenRoute(): FrozenRoute = FrozenRoute(
        doubleArrayOf(48.853, 48.853),
        doubleArrayOf(2.35, 2.35 + 500.0 * degLonPerM),
        doubleArrayOf(0.0, 500.0),
    )

    private fun placeNamed(name: String) = Place(
        name = name,
        kind = "locality",
        population = 1_000,
        lat = 48.853,
        lon = 2.35,
        progressM = 0.0,
        offRouteM = 0.0,
    )

    @Test
    fun `merged route drops the shared junction point and survives a codec round trip`() {
        val (trip, _) = prepareTrip(twoLegsSharingJunction())
        val route = trip.route
        // 151 + 151 points minus the single shared junction point.
        assertEquals(301, route.pointCount)
        assertTrue("lengthM ${route.lengthM}", route.lengthM > 0)
        assertEquals(3_000.0, route.lengthM, 5.0)
        // Codec round trip: same point count, endpoints, and (float32-rounded) elevations.
        val decoded = FrozenRouteCodec.decode(FrozenRouteCodec.encode(route))
        assertEquals(route.pointCount, decoded.pointCount)
        assertEquals(route.latitudeAt(0), decoded.latitudeAt(0), 1e-9)
        assertEquals(route.longitudeAt(0), decoded.longitudeAt(0), 1e-9)
        assertEquals(route.latitudeAt(route.pointCount - 1), decoded.latitudeAt(route.pointCount - 1), 1e-6)
        assertEquals(route.longitudeAt(route.pointCount - 1), decoded.longitudeAt(route.pointCount - 1), 1e-6)
        assertEquals(route.elevationAt(0), decoded.elevationAt(0), 1e-2)
        assertEquals(route.elevationAt(route.pointCount - 1), decoded.elevationAt(route.pointCount - 1), 1e-2)
    }

    @Test
    fun `plan extracts real tiles from the paris fixture and places finds Paris`() {
        val (trip, rec) = prepareTrip(listOf(straightEastLeg()))
        // Real tiles streamed through onTile, including z14 corridor tiles.
        assertTrue("no tiles streamed", rec.tiles.isNotEmpty())
        assertTrue("no z14 tile", rec.tiles.any { it.second.first == 14 })
        assertTrue("empty tile bytes", rec.tiles.all { it.third.isNotEmpty() })

        // TILES progress reaches its total, and the counts add up.
        val tilesTicks = rec.progress.filter { it.first == PrepPhase.TILES }
        val total = tilesTicks.last().third
        assertTrue("no TILES progress ticks", tilesTicks.isNotEmpty() && total > 0)
        assertEquals(total.toLong(), tilesTicks.last().second.toLong())
        assertEquals(rec.tiles.size.toLong(), trip.downloadedTiles.toLong())
        assertTrue(trip.downloadBytes > 0)
        assertTrue(trip.corridorTiles >= total)

        // PLACES: the fixture's z12 places layer contains the Paris locality.
        val paris = trip.places.firstOrNull { it.name == "Paris" }
        assertNotNull("Paris not found in places ${trip.places.map { it.name }}", paris)
        assertEquals(2_133_111L, paris!!.population)

        // Bounds: four comma-separated numbers bracketing the route.
        val parts = trip.bounds.split(",")
        assertEquals(4, parts.size)
        val (minLon, minLat, maxLon, maxLat) = parts.map { it.toDouble() }
        assertTrue("$trip.bounds", minLon < 2.35 && 2.35 < maxLon)
        assertTrue("$trip.bounds", minLat < 48.853 && 48.853 < maxLat)
        assertTrue("$trip.bounds", maxLon - minLon < 0.2 && maxLat - minLat < 0.2)
    }

    @Test
    fun `images list covers every km, alternating with the fake search answers`() {
        val calls = mutableListOf<Pair<LonLat, Double>>()
        val search: suspend (LonLat, Double) -> List<StreetImage> = { point, heading ->
            calls.add(point to heading)
            if (calls.size % 2 == 1) {
                listOf(
                    StreetImage(
                        id = "img-${calls.size}",
                        capturedAtMs = 1_000_000L,
                        compassDeg = null,
                        computedCompassDeg = heading,
                        isPano = false,
                        qualityScore = 1.0,
                        lat = point.lat,
                        lon = point.lon,
                    )
                )
            } else {
                emptyList()
            }
        }
        val (trip, _) = prepareTrip(listOf(straightEastLeg()), search)
        // 2.5 km route: km indices 0..2 inclusive, all present (null where the search was empty).
        assertEquals(listOf(0, 1, 2), trip.images.map { it.kmIndex })
        assertNotNull(trip.images[0].choice)
        assertNull(trip.images[1].choice)
        assertNotNull(trip.images[2].choice)
        assertEquals(ImageKind.FORWARD, trip.images[0].choice!!.kind)
        assertEquals(3, calls.size)
        // Eastward synthetic route: headings due east, samples at the route's latitude.
        assertTrue("headings ${calls.map { it.second }}", calls.all { Math.abs(it.second - 90.0) < 1.0 })
        assertTrue("latitudes ${calls.map { it.first.lat }}", calls.all { Math.abs(it.first.lat - 48.853) < 1e-6 })
    }

    @Test
    fun `progress phases fire in order with DONE last`() {
        val (_, rec) = prepareTrip(listOf(straightEastLeg()))
        val order = rec.progress.map { it.first }.distinct()
        assertEquals(
            listOf(
                PrepPhase.ROUTING, PrepPhase.CORRIDOR, PrepPhase.PLAN, PrepPhase.TILES,
                PrepPhase.PLACES, PrepPhase.IMAGES, PrepPhase.DONE,
            ),
            order,
        )
        assertEquals(PrepPhase.DONE, rec.progress.last().first)
    }

    @Test
    fun `mapMetadata is called with the exact buildUrl value`() {
        val (trip, rec) = prepareTrip(listOf(straightEastLeg()))
        assertEquals(listOf(fixture.absolutePath), rec.metadataUrls)
        assertEquals(fixture.absolutePath, trip.mapBuildUrl)
        assertEquals("""{"fixture":true}""", trip.mapMetadataJson)
    }

    @Test
    fun `interrupted preparation resumes with a tile filter and skips stored tiles`() {
        val legs = listOf(straightEastLeg())

        // First run: simulated interruption keeping only the first half of the corridor tiles;
        // every streamed tile counts as stored (the onTile callback is the sink).
        val (firstRun, firstRec) = prepareResumable(legs, tileFilter = { corridor ->
            val sorted = corridor.toList()
            TreeSet(sorted.subList(0, sorted.size / 2))
        })
        val stored = firstRec.tiles.map { it.first }.toHashSet()
        assertEquals(firstRun.downloadedTiles.toLong(), stored.size.toLong())

        // Second run: remove the tile ids stored during the first run.
        val (secondRun, secondRec) = prepareResumable(legs, tileFilter = { corridor ->
            TreeSet(corridor.filterNot { it in stored })
        })
        val secondStreamed = secondRec.tiles.map { it.first }
        assertTrue("second run streamed nothing", secondStreamed.isNotEmpty())
        assertTrue(
            "second run re-streamed a stored tile",
            secondStreamed.none { it in stored },
        )
        // The two runs partition the tiles the archive actually holds: run 2 streams exactly
        // what it records, and never re-streams a tile stored in run 1 (kept-but-missing tiles
        // never reach onTile in either run).
        assertEquals(secondStreamed.size.toLong(), secondRun.downloadedTiles.toLong())
        // The corridor is unchanged and the filter's removal count is reported.
        assertEquals(firstRun.corridorTiles, secondRun.corridorTiles)
        assertEquals(stored.size, secondRun.skippedTiles)
    }

    @Test
    fun `existingRoute bypasses a routeLegs lambda that throws`() {
        val frozen = tinyFrozenRoute()
        assumeTrue(fixture.isFile)
        val preparer = TripPreparer(
            routeLegs = { throw IllegalStateException("routeLegs must not be called on resume") },
            buildUrl = { fixture.absolutePath },
            searchImages = { _, _ -> emptyList() },
            onTile = { _, _, _ -> },
            existingRoute = frozen,
        )
        val trip = runPrep { preparer.prepare() }
        assertSame(frozen, trip.route)
    }

    @Test
    fun `skipPlaces returns existingPlaces with no PLACES tick`() {
        val existing = listOf(placeNamed("Stored A"), placeNamed("Stored B"))
        val (trip, rec) = prepareResumable(
            legs = listOf(straightEastLeg()),
            skipPlaces = true,
            existingPlaces = existing,
        )
        assertEquals(existing, trip.places)
        assertTrue(
            "PLACES tick fired despite skipPlaces",
            rec.progress.none { it.first == PrepPhase.PLACES },
        )
        val order = rec.progress.map { it.first }.distinct()
        assertEquals(PrepPhase.ROUTING, order.first())
        assertEquals(PrepPhase.DONE, order.last())
    }

    @Test
    fun `skipImages returns an empty images list with no IMAGES tick`() {
        val (trip, rec) = prepareResumable(
            legs = listOf(straightEastLeg()),
            skipImages = true,
        )
        assertTrue(trip.images.isEmpty())
        assertTrue(
            "IMAGES tick fired despite skipImages",
            rec.progress.none { it.first == PrepPhase.IMAGES },
        )
        val order = rec.progress.map { it.first }.distinct()
        assertEquals(PrepPhase.ROUTING, order.first())
        assertEquals(PrepPhase.DONE, order.last())
    }
}
