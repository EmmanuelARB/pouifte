package app.pouifte.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface WaypointDao {
    @Insert
    suspend fun insertAll(waypoints: List<WaypointEntity>): List<Long>

    @Query("SELECT * FROM waypoint WHERE tripId = :tripId ORDER BY indexInTrip")
    suspend fun forTrip(tripId: Long): List<WaypointEntity>

    @Query("DELETE FROM waypoint WHERE tripId = :tripId")
    suspend fun deleteForTrip(tripId: Long)
}
