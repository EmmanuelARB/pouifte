package app.pouifte.domain.fit

import java.time.Instant

/** One measurement point of an indoor cycling session. */
data class FitSample(
    val timestamp: Instant,
    val powerW: Int?,
    val cadenceRpm: Int?,
    val speedMps: Double,
    val distanceM: Double,
    val gradePercent: Double?,
    val altitudeM: Double?,
    val lat: Double?,
    val lon: Double?,
    val heartRateBpm: Int? = null
)

/** Aggregate values of the whole session, written to lap/session/activity messages. */
data class FitSummary(
    val start: Instant,
    val end: Instant,
    val timerTimeS: Double,
    val distanceM: Double,
    val avgPowerW: Int?,
    val maxPowerW: Int?,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
    val ascentM: Double,
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    /** Burnt calories from mechanical work (1 kJ ≈ 1 kcal). Field 11 of the session message. */
    val caloriesKcal: Double? = null,
    val avgCadenceRpm: Int? = null,
    val maxCadenceRpm: Int? = null
)
