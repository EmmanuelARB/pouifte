package app.pouifte.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Insert
    suspend fun insert(trip: TripEntity): Long

    @Update
    suspend fun update(trip: TripEntity)

    @Query("DELETE FROM trip WHERE id = :id")
    suspend fun delete(id: Long)

    /** Startup repair: nothing can be PREPARING when no preparation service is running. */
    @Query("UPDATE trip SET status = 'DRAFT' WHERE status = 'PREPARING'")
    suspend fun resetPreparing(): Int

    @Query("SELECT * FROM trip WHERE profileId = :profileId ORDER BY createdAtMs DESC, id DESC")
    fun observeForProfile(profileId: Long): Flow<List<TripEntity>>

    @Query("SELECT * FROM trip WHERE id = :id")
    suspend fun getById(id: Long): TripEntity?

    @Query("UPDATE trip SET progressM = :progressM WHERE id = :id")
    suspend fun updateProgress(id: Long, progressM: Double)

    @Query("UPDATE trip SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query("SELECT COUNT(*) FROM trip WHERE profileId = :profileId")
    fun observeCountForProfile(profileId: Long): Flow<Int>
}
