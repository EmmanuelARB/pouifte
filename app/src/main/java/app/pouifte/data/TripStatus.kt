package app.pouifte.data

/**
 * Lifecycle of a trip, stored as a string in the `trip.status` column
 * (docs/data-model.md): DRAFT → PREPARING → READY → FROZEN → FINISHED.
 */
enum class TripStatus {
    DRAFT,
    PREPARING,
    READY,
    FROZEN,
    FINISHED;

    override fun toString(): String = name

    companion object {
        fun fromString(value: String): TripStatus = TripStatus.valueOf(value)
    }
}
