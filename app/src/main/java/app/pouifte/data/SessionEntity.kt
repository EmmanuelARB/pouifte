package app.pouifte.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A riding session. Sessions survive a trip deletion (tripId becomes null) and
 * outlive profile deletion (profileId has no foreign key), docs/data-model.md Q3.
 */
@Entity(
    tableName = "session",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("tripId"), Index("profileId")],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long?,
    val profileId: Long,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val movingTimeS: Int,
    val startProgressM: Double,
    val endProgressM: Double,
    val distanceM: Double,
    val avgPowerW: Int,
    val maxPowerW: Int,
    val energyKj: Double,
    val ascentM: Double,
    val trainerName: String?,
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    /** From mechanical work (1 kJ ≈ 1 kcal), see domain Energy. */
    val caloriesKcal: Double = 0.0,
    /** Catalogue id of the workout (e.g. "intervals-30"), null for a free ride. */
    val workoutId: String? = null,
)
