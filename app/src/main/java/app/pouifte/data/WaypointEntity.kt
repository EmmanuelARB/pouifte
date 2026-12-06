package app.pouifte.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Leg boundary of a trip; one routing request per leg. Only meaningful while DRAFT. */
@Entity(
    tableName = "waypoint",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tripId")],
)
data class WaypointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val indexInTrip: Int,
    val lat: Double,
    val lon: Double,
    val label: String,
)
