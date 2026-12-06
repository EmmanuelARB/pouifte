package app.pouifte.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One sample per second of a session; inserted in batches. */
@Entity(
    tableName = "session_sample",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "tS"])],
)
data class SessionSampleEntity(
    // Explicit row id keeps the per-second batch inserts cheap.
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val tS: Int,
    val powerW: Int,
    val cadenceRpm: Int?,
    val speedMps: Double,
    val distanceM: Double,
    val progressM: Double,
    val gradePercent: Double,
    val elevationM: Double,
    val lat: Double,
    val lon: Double,
    val heartRateBpm: Int? = null,
)
