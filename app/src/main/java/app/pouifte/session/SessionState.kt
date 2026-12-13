package app.pouifte.session

import kotlinx.coroutines.flow.MutableStateFlow

/** What the end-of-ride screen shows: totals, the FTP test outcome and the threshold warnings. */
data class SessionResult(
    val profileId: Long,
    val distanceKm: Double,
    val movingTimeS: Int,
    val avgPowerW: Int,
    val ftpTest: app.pouifte.domain.workout.FtpTestResult? = null,
    /** The test was ridden but the 20 min effort was not completed. */
    val ftpTestIncomplete: Boolean = false,
    val warnings: List<app.pouifte.domain.workout.ThresholdWarning> = emptyList(),
    val charts: RideCharts? = null,
)

/** Per-second series of the ride for the end-of-ride curves; [targetW] only in training (NaN = free effort). */
data class RideCharts(
    val powerW: List<Float>,
    val targetW: List<Float>? = null,
    val heartRateBpm: List<Float> = emptyList(),
    val cadenceRpm: List<Float> = emptyList(),
)

/** A ride shorter than both limits is not recorded. */
const val MIN_SESSION_S = 300
const val MIN_SESSION_M = 1000.0

/** What the session screen shows; written by the service, read by the UI (no binder needed). */
data class SessionUiState(
    /** Profile riding (0 = unknown): the ride screen layout is remembered per profile. */
    val profileId: Long = 0,
    /** Wake-up screen phase: devices connect, the ride has not started. */
    val lobby: Boolean = true,
    val running: Boolean = false,
    val finished: Boolean = false,
    /** The ride ended before [MIN_SESSION_S] and [MIN_SESSION_M]: nothing was recorded. */
    val discarded: Boolean = false,
    val linkState: String = "—",
    val powerW: Int = 0,
    val cadenceRpm: Int? = null,
    val speedKmh: Double = 0.0,
    val gradePercent: Double = 0.0,
    val trainerGradePercent: Double = 0.0,
    val sessionKm: Double = 0.0,
    val movingTimeS: Int = 0,
    val tripDoneKm: Double = 0.0,
    val tripTotalKm: Double = 0.0,
    val tripRemainingKm: Double = 0.0,
    val nearestPlace: String? = null,
    val nextPlace: String? = null,
    val imageKmIndex: Int? = null,
    val imageBytes: ByteArray? = null,
    val message: String? = null,
    val mapPath: String? = null,
    val routeGeoJson: String? = null,
    /** Elevation every 50 m along the route, for the profile strip at the bottom of the screen. */
    val profileElevations: DoubleArray? = null,
    val heartRateBpm: Int? = null,
    val hrZoneLabel: String? = null,
    val hrLinkState: String = "Cardio : —",
    val cadenceLinkState: String = "Cadence : —",
    val caloriesKcal: Double = 0.0,
    val riderLat: Double? = null,
    val riderLon: Double? = null,
    val headingDeg: Double = 0.0,
    val riderFemale: Boolean = false,
    /** Training mode: the workout being ridden, the profile's FTP and the moving time into it. */
    val workout: app.pouifte.domain.workout.Workout? = null,
    val ftpW: Int = 0,
    val workoutElapsedS: Double = 0.0,
    val workoutDone: Boolean = false,
    /** The workout stopped by itself because the rider stopped pedalling. */
    val autoPaused: Boolean = false,
    /** Filled when the ride ends, just before [finished]. */
    val result: SessionResult? = null,
) {
    val trainerConnected get() = linkState.startsWith("Prêt") || linkState.startsWith("Ready")
    val hrConnected get() = hrLinkState.endsWith("prêt") || hrLinkState.endsWith("ready")
    val cadenceConnected get() = (cadenceLinkState.endsWith("prêt") || cadenceLinkState.endsWith("ready")) || cadenceLinkState.endsWith(" rpm")
}

/** Process-wide session state: one session at a time, by design. */
object SessionState {
    val flow = MutableStateFlow(SessionUiState())
    fun update(block: (SessionUiState) -> SessionUiState) {
        flow.value = block(flow.value)
    }
    fun reset() {
        flow.value = SessionUiState()
    }
}
