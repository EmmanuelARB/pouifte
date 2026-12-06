package app.pouifte.ui.trips

import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TripStatsTest {
    // ~11.1 km due north, one point per 1.11 km, climbing 50 m per point for the first half then flat.
    private val route = FrozenRoute(
        DoubleArray(11) { it * 0.01 },
        DoubleArray(11) { 2.0 },
        DoubleArray(11) { if (it <= 5) it * 50.0 else 250.0 },
    )
    private fun place(name: String, km: Double) = Place(name, "locality", 20_000, 0.0, 2.0, km * 1000, 10.0)

    @Test
    fun distancesAndAscentSplitAtTheProgress() {
        val s = computeTripStats(route, emptyList(), route.lengthM / 2, emptyList())
        assertEquals(route.lengthM / 1000, s.totalKm, 1e-9)
        assertEquals(s.totalKm / 2, s.doneKm, 1e-9)
        assertEquals(s.totalKm, s.doneKm + s.remainingKm, 1e-9)
        assertEquals(250.0, s.ascentTotalM, 15.0)
        assertEquals(s.ascentTotalM, s.ascentDoneM + s.ascentRemainingM, 1e-6)
        assertEquals(250.0, s.maxAltM, 1e-6)
        assertEquals(0.0, s.minAltM, 1e-6)
        assertEquals(50.0, s.percentDone, 1e-6)
    }

    @Test
    fun noHistoryMeansNoEta() {
        val s = computeTripStats(route, emptyList(), 0.0, emptyList())
        assertNull(s.avgSpeedKmh)
        assertNull(s.etaRemainingS)
    }

    @Test
    fun etaUsesTheAverageSpeedOfFinishedSessions() {
        // 10 km in one hour = 10 km/h, so the remaining ~11.1 km take ~1 h 07.
        val s = computeTripStats(route, emptyList(), 0.0, listOf(SessionTotals(3600, 10_000.0)))
        assertEquals(10.0, s.avgSpeedKmh!!, 1e-9)
        assertEquals(route.lengthM / 1000 / 10.0 * 3600, s.etaRemainingS!!.toDouble(), 1.0)
        assertEquals(1, s.sessionCount)
    }

    @Test
    fun nextPlacesAreAheadOfTheRiderAndSorted() {
        val places = listOf(place("A", 1.0), place("C", 8.0), place("B", 5.0))
        val s = computeTripStats(route, places, 3000.0, emptyList())
        assertEquals(listOf("B", "C"), s.nextPlaces.map { it.name })
    }

    @Test
    fun steepestGradeIsOnTheClimb() {
        val s = computeTripStats(route, emptyList(), 0.0, emptyList())
        assertNotNull(s.steepestAtKm)
        assert(s.steepestAtKm < 6.0) { "steepest at ${s.steepestAtKm}" }
        assert(s.steepestGradePercent > 3.0)
    }
}
