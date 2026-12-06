package app.pouifte.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A trip owned by one profile; bulky per-trip data lives in files, not here. */
@Entity(
    tableName = "trip",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("profileId")],
)
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val name: String,
    val status: String,
    val startLabel: String,
    val endLabel: String,
    val router: String,
    val totalDistanceM: Double,
    val totalAscentM: Double,
    val progressM: Double,
    val mapBuild: String?,
    val createdAtMs: Long,
    val frozenAtMs: Long?,
    val finishedAtMs: Long?,
)
