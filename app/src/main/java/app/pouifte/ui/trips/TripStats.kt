package app.pouifte.ui.trips

import app.pouifte.domain.route.ElevationProfile
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.Place

/** What the trip preview shows besides the map; pure, computed once when the screen opens. */
data class TripStats(
    val totalKm: Double,
    val doneKm: Double,
    val remainingKm: Double,
    val ascentTotalM: Double,
    val ascentDoneM: Double,
    val ascentRemainingM: Double,
    val descentTotalM: Double,
    val minAltM: Double,
    val maxAltM: Double,
    val currentAltM: Double,
    val steepestGradePercent: Double,
    val steepestAtKm: Double,
    /** Elevation every [ELEVATION_STEP_M] along the route, for the chart. */
    val elevations: DoubleArray,
    val sessionCount: Int,
    val rideTimeS: Int,
    val rideKm: Double,
    /** Average speed over the finished sessions; null before the first one. */
    val avgSpeedKmh: Double?,
    /** Remaining riding time at that average speed; null when there is no history. */
    val etaRemainingS: Int?,
    val nextPlaces: List<Place>,
) {
    val percentDone: Double get() = if (totalKm > 0) 100.0 * doneKm / totalKm else 0.0

    companion object {
        const val ELEVATION_STEP_M = 100.0
    }
}

/** One finished session reduced to what the statistics need. */
data class SessionTotals(val movingTimeS: Int, val distanceM: Double)

fun computeTripStats(
    route: FrozenRoute,
    places: List<Place>,
    progressM: Double,
    sessions: List<SessionTotals>,
): TripStats {
    val profile: ElevationProfile = route.profile
    val step = TripStats.ELEVATION_STEP_M
    val progress = progressM.coerceIn(0.0, route.lengthM)
    val count = (route.lengthM / step).toInt() + 1
    val elevations = DoubleArray(count) { profile.elevationAt(it * step) }

    var ascentDone = 0.0
    var ascentRemaining = 0.0
    for (i in 1 until count) {
        val up = (elevations[i] - elevations[i - 1]).coerceAtLeast(0.0)
        if (i * step <= progress) ascentDone += up else ascentRemaining += up
    }

    var steepest = Double.NEGATIVE_INFINITY
    var steepestAt = 0.0
    var d = 0.0
    while (d <= route.lengthM) {
        val g = profile.gradeAt(d)
        if (g > steepest) { steepest = g; steepestAt = d }
        d += step
    }

    // The 100 m sampling smooths the climbs a little; scale the split so it adds up to the trip's total.
    val sampled = ascentDone + ascentRemaining
    if (sampled > 0) {
        val k = profile.ascentM / sampled
        ascentDone *= k
        ascentRemaining *= k
    }

    val rideTimeS = sessions.sumOf { it.movingTimeS }
    val rideM = sessions.sumOf { it.distanceM }
    val avgSpeed = if (rideTimeS > 0 && rideM > 0) rideM / rideTimeS * 3.6 else null
    val remainingM = route.lengthM - progress
    val eta = avgSpeed?.let { (remainingM / 1000.0 / it * 3600).toInt() }

    return TripStats(
        totalKm = route.lengthM / 1000,
        doneKm = progress / 1000,
        remainingKm = remainingM / 1000,
        ascentTotalM = profile.ascentM,
        ascentDoneM = ascentDone,
        ascentRemainingM = ascentRemaining,
        descentTotalM = profile.descentM,
        minAltM = elevations.min(),
        maxAltM = elevations.max(),
        currentAltM = profile.elevationAt(progress),
        steepestGradePercent = steepest,
        steepestAtKm = steepestAt / 1000,
        elevations = elevations,
        sessionCount = sessions.size,
        rideTimeS = rideTimeS,
        rideKm = rideM / 1000,
        avgSpeedKmh = avgSpeed,
        etaRemainingS = eta,
        nextPlaces = places.filter { it.progressM > progress }.sortedBy { it.progressM }.take(6),
    )
}
