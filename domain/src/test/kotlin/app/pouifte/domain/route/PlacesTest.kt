package app.pouifte.domain.route

import app.pouifte.domain.map.MvtPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun place(name: String, kind: String, population: Long, lat: Double, lon: Double): MvtPoint =
    MvtPoint(mapOf("name" to name, "kind" to kind, "population" to population), lat, lon)

/** 201-vertex straight meridian route from lat 48.80 to 48.90 at lon 2.3484 (~11 km). */
private fun parisRoute(): FrozenRoute {
    val n = 201
    val lats = DoubleArray(n) { 48.80 + it * 0.0005 }
    val lons = DoubleArray(n) { 2.3484 }
    val elevations = DoubleArray(n)
    return FrozenRoute(lats, lons, elevations)
}

class PlacesTest {

    @Test
    fun `keeps only localities above minPopulation within maxOffRouteM, sorted by progress`() {
        val points = listOf(
            place("Beta", "locality", 1_000, 48.83, 2.3484), // below minPopulation
            place("Gamma", "suburb", 9_000, 48.84, 2.3484), // wrong kind
            place("Alpha", "locality", 5_000, 48.82, 2.3484), // on the route
            place("Delta", "locality", 3_000, 48.85, 2.3756), // ~2 km east of the route
            place("Epsilon", "locality", 3_000, 48.86, 2.3960), // ~3.5 km east: too far
            place("Zeta", "locality", 2_500, 48.87, 2.3484), // exactly minPopulation: kept
        )
        val places = placesAlongRoute(points, parisRoute())

        assertEquals(listOf("Alpha", "Delta", "Zeta"), places.map { it.name })
        assertEquals("locality", places[0].kind)
        assertEquals(2_500L, places[2].population)

        // Progress increases with the order along the route.
        assertTrue(places[0].progressM < places[1].progressM)
        assertTrue(places[1].progressM < places[2].progressM)

        // Alpha sits on the meridian route; Delta is ~2 km off it.
        assertTrue("Alpha offRoute ${places[0].offRouteM}", places[0].offRouteM < 1.0)
        assertTrue("Delta offRoute ${places[1].offRouteM}", places[1].offRouteM in 1_800.0..2_200.0)

        // Alpha progress = meridian distance 48.80 -> 48.82 (~0.02 deg).
        assertEquals(2_224.0, places[0].progressM, 30.0)
    }

    @Test
    fun `deduplicates by name keeping the place closest to the route`() {
        val points = listOf(
            place("Alpha", "locality", 5_000, 48.82, 2.3500), // ~120 m east of the route
            place("Alpha", "locality", 5_000, 48.8205, 2.3484), // on the route
        )
        val places = placesAlongRoute(points, parisRoute())
        assertEquals(1, places.size)
        assertEquals(48.8205, places[0].lat, 1e-9)
        assertTrue("kept place should be the on-route one, offRoute=${places[0].offRouteM}", places[0].offRouteM < 1.0)
    }

    @Test
    fun `projects a few hundred places onto a 21000-point route in well under a second`() {
        val n = 21_001
        val lats = DoubleArray(n) { 48.0 + it * 4e-5 }
        val lons = DoubleArray(n) { 2.3484 }
        val route = FrozenRoute(lats, lons, DoubleArray(n))
        val points = (0 until 300).map {
            place("P$it", "locality", 10_000, 48.0 + it * 0.0028, 2.3484 + if (it % 3 == 0) 0.01 else 0.0)
        }
        val start = System.nanoTime()
        val places = placesAlongRoute(points, route)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertEquals(300, places.size)
        assertTrue("projection took ${elapsedMs} ms", elapsedMs < 1_000)
    }

    @Test
    fun `PlaceIndex nearest next previous on an empty index`() {
        val index = PlaceIndex(emptyList())
        assertNull(index.nearest(100.0))
        assertNull(index.next(100.0))
        assertNull(index.previous(100.0))
    }

    @Test
    fun `PlaceIndex nearest picks the closest progress, tolerating unsorted input`() {
        val index = PlaceIndex(
            listOf(
                Place("C", "locality", 1, 0.0, 0.0, 300.0, 0.0),
                Place("A", "locality", 1, 0.0, 0.0, 100.0, 0.0),
                Place("B", "locality", 1, 0.0, 0.0, 200.0, 0.0),
            )
        )
        assertEquals("A", index.nearest(140.0)?.name)
        assertEquals("B", index.nearest(160.0)?.name)
        assertEquals("A", index.nearest(50.0)?.name)
        assertEquals("C", index.nearest(350.0)?.name)
        assertEquals("B", index.nearest(240.0)?.name)
        assertEquals("C", index.nearest(270.0)?.name)
    }

    @Test
    fun `PlaceIndex next is strictly ahead and previous is at or behind`() {
        val index = PlaceIndex(
            listOf(
                Place("A", "locality", 1, 0.0, 0.0, 100.0, 0.0),
                Place("B", "locality", 1, 0.0, 0.0, 200.0, 0.0),
                Place("C", "locality", 1, 0.0, 0.0, 300.0, 0.0),
            )
        )
        assertEquals("A", index.next(50.0)?.name)
        assertEquals("B", index.next(100.0)?.name)
        assertEquals("C", index.next(200.0)?.name)
        assertNull(index.next(300.0))
        assertNull(index.next(350.0))

        assertEquals("C", index.previous(350.0)?.name)
        assertEquals("A", index.previous(100.0)?.name)
        assertNull(index.previous(99.999))
    }
}
