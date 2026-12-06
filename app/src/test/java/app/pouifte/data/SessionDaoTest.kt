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
class SessionDaoTest {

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

    private suspend fun newTrip(name: String, createdAtMs: Long): Long =
        db.tripDao().insert(
            TripEntity(
                profileId = profileId,
                name = name,
                status = TripStatus.FROZEN.toString(),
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
            ),
        )

    private fun session(tripId: Long?, startedAtMs: Long = 5_000L) = SessionEntity(
        tripId = tripId,
        profileId = profileId,
        startedAtMs = startedAtMs,
        endedAtMs = null,
        movingTimeS = 0,
        startProgressM = 0.0,
        endProgressM = 0.0,
        distanceM = 0.0,
        avgPowerW = 0,
        maxPowerW = 0,
        energyKj = 0.0,
        ascentM = 0.0,
        trainerName = "Wahoo KICKR",
    )

    private fun sample(sessionId: Long, tS: Int) = SessionSampleEntity(
        sessionId = sessionId,
        tS = tS,
        powerW = 200 + tS,
        cadenceRpm = 90,
        speedMps = 8.0,
        distanceM = tS * 8.0,
        progressM = tS * 8.0,
        gradePercent = 1.5,
        elevationM = 100.0 + tS,
        lat = 48.85 + tS * 1e-5,
        lon = 2.35 + tS * 1e-5,
    )

    @Test
    fun finishSessionUpdatesSummaryFields() = runTest {
        val tripId = newTrip("Paris → Berlin", createdAtMs = 2_000L)
        val sessionId = db.sessionDao().insert(session(tripId))
        db.sessionDao().insertSamples(listOf(sample(sessionId, 0), sample(sessionId, 1)))

        db.sessionDao().finishSession(
            id = sessionId,
            endedAtMs = 8_600_000L,
            movingTimeS = 3_500,
            startProgressM = 10_000.0,
            endProgressM = 38_000.0,
            distanceM = 28_000.0,
            avgPowerW = 205,
            maxPowerW = 610,
            energyKj = 717.5,
            ascentM = 320.0,
            avgHeartRateBpm = 132,
            maxHeartRateBpm = 158,
            caloriesKcal = 714.0,
        )

        val finished = db.sessionDao().observeSessionsForProfile(profileId).first().single()
        assertEquals(8_600_000L, finished.endedAtMs)
        assertEquals(132, finished.avgHeartRateBpm)
        assertEquals(158, finished.maxHeartRateBpm)
        assertEquals(714.0, finished.caloriesKcal, 0.001)
        assertEquals(3_500, finished.movingTimeS)
        assertEquals(10_000.0, finished.startProgressM, 0.0)
        assertEquals(38_000.0, finished.endProgressM, 0.0)
        assertEquals(28_000.0, finished.distanceM, 0.0)
        assertEquals(205, finished.avgPowerW)
        assertEquals(610, finished.maxPowerW)
        assertEquals(717.5, finished.energyKj, 0.0)
        assertEquals(320.0, finished.ascentM, 0.0)
    }

    @Test
    fun deletingTripSetsSessionTripIdToNullButSessionAndSamplesSurvive() = runTest {
        val tripId = newTrip("Paris → Berlin", createdAtMs = 2_000L)
        val sessionId = db.sessionDao().insert(session(tripId))
        db.sessionDao().insertSamples((0..9).map { sample(sessionId, it) })

        db.tripDao().delete(tripId)

        val survivor = db.sessionDao().observeSessionsForProfile(profileId).first().single()
        assertEquals(sessionId, survivor.id)
        assertNull(survivor.tripId)
        // profileId has no FK: history outlives profiles too.
        assertEquals(profileId, survivor.profileId)
        val samples = db.sessionDao().samplesForSession(sessionId)
        assertEquals(10, samples.size)
        assertEquals((0..9).toList(), samples.map { it.tS })
    }

    @Test
    fun deleteForTripRemovesOnlyThatTripsSessionsAndSamples() = runTest {
        val tripA = newTrip("Trip A", createdAtMs = 2_000L)
        val tripB = newTrip("Trip B", createdAtMs = 3_000L)
        val sessionA = db.sessionDao().insert(session(tripA, startedAtMs = 5_000L))
        val sessionB = db.sessionDao().insert(session(tripB, startedAtMs = 6_000L))
        db.sessionDao().insertSamples((0..4).map { sample(sessionA, it) })
        db.sessionDao().insertSamples((0..2).map { sample(sessionB, it) })

        db.sessionDao().deleteForTrip(tripA)

        val remaining = db.sessionDao().observeSessionsForProfile(profileId).first()
        assertEquals(listOf(sessionB), remaining.map { it.id })
        assertEquals(tripB, remaining[0].tripId)
        assertEquals(3, db.sessionDao().samplesForSession(sessionB).size)
        assertEquals(0, db.sessionDao().samplesForSession(sessionA).size)
        assertEquals(1, db.sessionDao().sessionCountForProfile(profileId))
    }

    @Test
    fun batchInsertOf3600SamplesCompletes() = runTest {
        val tripId = newTrip("Paris → Berlin", createdAtMs = 2_000L)
        val sessionId = db.sessionDao().insert(session(tripId))
        db.sessionDao().insertSamples((0 until 3600).map { sample(sessionId, it) })
        assertEquals(3600, db.sessionDao().samplesForSession(sessionId).size)
    }

    @Test
    fun observeSessionsForProfileIsNewestFirst() = runTest {
        val tripId = newTrip("Paris → Berlin", createdAtMs = 2_000L)
        db.sessionDao().insert(session(tripId, startedAtMs = 1_000L))
        db.sessionDao().insert(session(tripId, startedAtMs = 3_000L))
        val started = db.sessionDao().observeSessionsForProfile(profileId).first().map { it.startedAtMs }
        assertEquals(listOf(3_000L, 1_000L), started)
    }
}
