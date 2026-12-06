package app.pouifte.data

import androidx.test.core.app.ApplicationProvider
import org.robolectric.RobolectricTestRunner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TripDaoTest {

    private lateinit var db: PouifteDatabase
    private var profileId: Long = 0

    @Before
    fun setUp() = kotlinx.coroutines.runBlocking {
        db = PouifteDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        profileId = db.profileDao().insert(
            ProfileEntity(name = "Alice", riderMassKg = 75.0, riderHeightM = 1.80, createdAtMs = 1_000L),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun trip(
        name: String = "Paris → Berlin",
        createdAtMs: Long = 2_000L,
        status: TripStatus = TripStatus.DRAFT,
    ) = TripEntity(
        profileId = profileId,
        name = name,
        status = status.toString(),
        startLabel = "Paris",
        endLabel = "Berlin",
        router = "ors:cycling-road",
        totalDistanceM = 1_050_000.0,
        totalAscentM = 4_200.0,
        progressM = 0.0,
        mapBuild = null,
        createdAtMs = createdAtMs,
        frozenAtMs = null,
        finishedAtMs = null,
    )

    @Test
    fun insertReturnsIdAndObserveForProfileWorks() = runTest {
        val id = db.tripDao().insert(trip())
        val trips = db.tripDao().observeForProfile(profileId).first()
        assertEquals(1, trips.size)
        assertEquals(id, trips[0].id)
        assertEquals("Paris → Berlin", trips[0].name)
    }

    @Test
    fun observeForProfileIsNewestFirst() = runTest {
        db.tripDao().insert(trip(name = "Old", createdAtMs = 1_000L))
        db.tripDao().insert(trip(name = "Newest", createdAtMs = 3_000L))
        db.tripDao().insert(trip(name = "Middle", createdAtMs = 2_000L))
        val names = db.tripDao().observeForProfile(profileId).first().map { it.name }
        assertEquals(listOf("Newest", "Middle", "Old"), names)
    }

    @Test
    fun deletingProfileCascadesTripAndWaypoints() = runTest {
        val tripId = db.tripDao().insert(trip())
        db.waypointDao().insertAll(
            listOf(
                WaypointEntity(tripId = tripId, indexInTrip = 0, lat = 48.85, lon = 2.35, label = "Paris"),
                WaypointEntity(tripId = tripId, indexInTrip = 1, lat = 50.85, lon = 4.35, label = "Brussels"),
            ),
        )
        db.profileDao().delete(db.profileDao().getById(profileId)!!)
        assertEquals(0, db.tripDao().observeForProfile(profileId).first().size)
        assertNull(db.tripDao().getById(tripId))
        assertEquals(0, db.waypointDao().forTrip(tripId).size)
    }

    @Test
    fun updateProgressRoundTripsThroughReread() = runTest {
        val tripId = db.tripDao().insert(trip())
        db.tripDao().updateProgress(tripId, 123_456.5)
        assertEquals(123_456.5, db.tripDao().getById(tripId)!!.progressM, 0.0)
    }

    @Test
    fun updateStatusRoundTripsThroughReread() = runTest {
        val tripId = db.tripDao().insert(trip())
        assertEquals(TripStatus.DRAFT, TripStatus.fromString(db.tripDao().getById(tripId)!!.status))
        db.tripDao().updateStatus(tripId, TripStatus.FROZEN.toString())
        assertEquals(TripStatus.FROZEN, TripStatus.fromString(db.tripDao().getById(tripId)!!.status))
    }

    @Test
    fun observeCountForProfileCountsTrips() = runTest {
        assertEquals(0, db.tripDao().observeCountForProfile(profileId).first())
        db.tripDao().insert(trip())
        db.tripDao().insert(trip(name = "Second"))
        assertEquals(2, db.tripDao().observeCountForProfile(profileId).first())
    }
}
