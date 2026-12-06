package app.pouifte.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: SessionEntity): Long

    @Query(
        "UPDATE session SET endedAtMs = :endedAtMs, movingTimeS = :movingTimeS, " +
            "startProgressM = :startProgressM, endProgressM = :endProgressM, " +
            "distanceM = :distanceM, avgPowerW = :avgPowerW, maxPowerW = :maxPowerW, " +
            "energyKj = :energyKj, ascentM = :ascentM, avgHeartRateBpm = :avgHeartRateBpm, " +
            "maxHeartRateBpm = :maxHeartRateBpm, caloriesKcal = :caloriesKcal WHERE id = :id"
    )
    suspend fun finishSession(
        id: Long,
        endedAtMs: Long,
        movingTimeS: Int,
        startProgressM: Double,
        endProgressM: Double,
        distanceM: Double,
        avgPowerW: Int,
        maxPowerW: Int,
        energyKj: Double,
        ascentM: Double,
        avgHeartRateBpm: Int?,
        maxHeartRateBpm: Int?,
        caloriesKcal: Double,
    )

    @Insert
    suspend fun insertSamples(samples: List<SessionSampleEntity>)

    @Query("SELECT * FROM session WHERE profileId = :profileId ORDER BY startedAtMs DESC, id DESC")
    fun observeSessionsForProfile(profileId: Long): Flow<List<SessionEntity>>

    /** The latest finished sessions of a profile since [sinceMs], newest first, for the FTP / max HR check. */
    @Query(
        "SELECT * FROM session WHERE profileId = :profileId AND endedAtMs IS NOT NULL AND id != :excludeId " +
            "AND startedAtMs >= :sinceMs ORDER BY startedAtMs DESC LIMIT :limit"
    )
    suspend fun recentFinished(profileId: Long, excludeId: Long, sinceMs: Long, limit: Int): List<SessionEntity>

    @Query("SELECT * FROM session_sample WHERE sessionId = :sessionId ORDER BY tS")
    suspend fun samplesForSession(sessionId: Long): List<SessionSampleEntity>

    /** Finished sessions of one trip, oldest first (trip preview statistics). */
    @Query("SELECT * FROM session WHERE tripId = :tripId AND endedAtMs IS NOT NULL ORDER BY startedAtMs")
    suspend fun finishedSessionsForTrip(tripId: Long): List<SessionEntity>

    /** Samples go with the session (foreign key cascade). */
    @Query("DELETE FROM session WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Query("SELECT COUNT(*) FROM session WHERE profileId = :profileId")
    suspend fun sessionCountForProfile(profileId: Long): Int

    /** Sessions AND their samples of one trip, atomically (sessions survive profile deletion). */
    @Transaction
    suspend fun deleteForTrip(tripId: Long) {
        deleteSamplesForTrip(tripId)
        deleteSessionsForTrip(tripId)
    }

    @Query("DELETE FROM session_sample WHERE sessionId IN (SELECT id FROM session WHERE tripId = :tripId)")
    suspend fun deleteSamplesForTrip(tripId: Long)

    @Query("DELETE FROM session WHERE tripId = :tripId")
    suspend fun deleteSessionsForTrip(tripId: Long)
}
