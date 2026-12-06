package app.pouifte.domain.session

import app.pouifte.domain.physics.Energy
import app.pouifte.domain.physics.RideModel
import app.pouifte.domain.physics.SpeedIntegrator
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.route.GeoPoint
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Session settings. All ranges are documentation of the intended values; the engine uses them
 * as given (the trainer grade command is clamped to [gradeCommandMin]..[gradeCommandMax]
 * regardless of [difficultyPercent]).
 */
data class SessionConfig(
    /** Difficulty applied to the real grade to get the trainer command, in percent (0..200). */
    val difficultyPercent: Int = 100,
    /** Multiplier applied to the reported power before feeding the physics model (0.5..1.5). */
    val powerCorrection: Double = 1.0,
    /** An [SessionEvent.ImageDue] event each time the progress crosses a multiple of this, in km. */
    val imageEveryKm: Double = 1.0,
    /** Reported power older than this is treated as 0 W (trainer lost), in ms. */
    val powerTimeoutMs: Long = 3_000,
    /** A silent cardio strap stops being reported after this delay, like the power meter. */
    val hrTimeoutMs: Long = 5_000,
    /** The trainer grade command is resent at least every this many ms (no FE-C confirmation). */
    val gradeResendMs: Long = 5_000,
    /** Trainer grade command limits, in percent. */
    val gradeCommandMin: Double = -10.0,
    val gradeCommandMax: Double = 20.0,
    /** A new command is sent when the target grade changed by at least this much, in percent. */
    val gradeCommandStep: Double = 0.1,
) {
    init {
        require(difficultyPercent in 0..200) { "difficultyPercent must be in 0..200" }
        require(powerCorrection in 0.5..1.5) { "powerCorrection must be in 0.5..1.5" }
        require(imageEveryKm > 0.0) { "imageEveryKm must be > 0" }
        require(powerTimeoutMs > 0 && gradeResendMs > 0) { "timeouts must be > 0" }
        require(gradeCommandMin < gradeCommandMax && gradeCommandStep > 0.0) { "bad grade command limits" }
    }
}

/** Events the engine emits for the caller to forward (trainer BLE, UI). */
sealed interface SessionEvent {
    /** Grade command to send to the trainer, in percent. */
    data class TrainerGrade(val gradePercent: Double) : SessionEvent

    /** The progress crossed a multiple of imageEveryKm; fetch the image at [kmIndex]. */
    data class ImageDue(val progressM: Double, val kmIndex: Int) : SessionEvent

    /** The progress reached the end of the route. Emitted once. */
    data object TripFinished : SessionEvent
}

/** Snapshot of the session, read by the UI. */
data class LiveState(
    val running: Boolean,
    val speedMps: Double,
    val powerW: Int,
    val cadenceRpm: Int?,
    val heartRateBpm: Int?,
    /** Mechanical work done so far, in kJ (calories = Energy.kcalFromWorkKj of this). */
    val energyKj: Double,
    /** Real grade at the current progress, in percent (not the trainer command). */
    val gradePercent: Double,
    val sessionDistanceM: Double,
    val movingTimeMs: Long,
    val progressM: Double,
    val remainingM: Double,
    val position: GeoPoint,
    val headingDeg: Double,
    val elevationM: Double,
)

/** One sample per second of moving time; feeds persistence and the FIT export. */
data class Sample(
    val tS: Int,
    val powerW: Int,
    val cadenceRpm: Int?,
    val heartRateBpm: Int? = null,
    val speedMps: Double,
    val sessionDistanceM: Double,
    val progressM: Double,
    val gradePercent: Double,
    val elevationM: Double,
    val lat: Double,
    val lon: Double,
)

/** End-of-session totals. */
data class Summary(
    val movingTimeS: Int,
    val distanceM: Double,
    val avgPowerW: Int,
    val maxPowerW: Int,
    val energyKj: Double,
    val ascentM: Double,
    val startProgressM: Double,
    val endProgressM: Double,
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    /** From mechanical work: 1 kJ ≈ 1 kcal (see domain Energy). */
    val caloriesKcal: Double = 0.0,
)

/**
 * Virtual-trip session engine, pure Kotlin: the caller supplies monotonic timestamps in ms and
 * calls [tick] about 4–10 times per second; the engine never reads the clock and does no I/O.
 *
 * Physics: on each running tick the effective power (last reported power × powerCorrection, or
 * 0 W after [SessionConfig.powerTimeoutMs] without power) and the real grade at the current
 * progress are fed to a [SpeedIntegrator]; its distance step advances the progress along the
 * route, clamped to the route length (reaching the end emits [SessionEvent.TripFinished] once,
 * after which ticks do nothing — the caller decides to pause/finish).
 *
 * Trainer grade command: real grade × difficulty / 100, clamped and rounded to 0.1 %; emitted
 * when it changed by at least gradeCommandStep since the last command, or every gradeResendMs
 * (the trainer never confirms FE-C commands). Also emitted on [start] and [resume].
 *
 * Pausing stops integration, moving time and samples; the rider restarts from rest on resume.
 */
class SessionEngine(
    private val route: FrozenRoute,
    private val model: RideModel,
    startProgressM: Double,
    private val config: SessionConfig = SessionConfig(),
) {
    private val kmImageM = config.imageEveryKm * 1000.0

    private val startProgressM: Double = startProgressM.coerceIn(0.0, route.lengthM)

    private var running = false
    private var finishedTrip = false

    private var integrator: SpeedIntegrator? = null

    /** Timestamp of the previous tick, or of start/resume; null while paused. */
    private var lastTickTMs: Long? = null

    private var lastPowerW: Int? = null
    private var lastPowerTMs: Long? = null
    private var lastCadenceRpm: Int? = null
    private var lastCadenceTMs: Long? = null
    private var lastHeartRateBpm: Int? = null
    private var lastHeartRateTMs: Long? = null

    /** Effective power used by the last tick (rounded, corrected, 0 on timeout). */
    private var lastEffectivePowerW: Int = 0

    private var sessionDistanceM = 0.0
    private var movingTimeMs = 0L
    private var progressM = this.startProgressM
    private var energyJ = 0.0

    /** Index of the next km multiple the progress has not crossed yet. */
    private var nextImageKmIndex = (this.startProgressM / kmImageM).toInt() + 1

    private var lastSentGrade: Double? = null
    private var lastSentGradeTMs: Long? = null

    private val recordedSamples = ArrayList<Sample>()
    private var recordedSeconds = 0

    /** Trainer grade command target at [progress]: real grade × difficulty, clamped, 0.1 rounding. */
    private fun trainerGradeTarget(progress: Double): Double {
        val real = route.profile.gradeAt(progress)
        val scaled = real * config.difficultyPercent / 100.0
        val clamped = scaled.coerceIn(config.gradeCommandMin, config.gradeCommandMax)
        return Math.round(clamped * 10.0) / 10.0
    }

    private fun gradeEvent(tMs: Long, target: Double): SessionEvent.TrainerGrade {
        lastSentGrade = target
        lastSentGradeTMs = tMs
        return SessionEvent.TrainerGrade(target)
    }

    /** Whether a new grade command must be sent at [tMs] for [target]. */
    private fun gradeSendDue(tMs: Long, target: Double): Boolean {
        val last = lastSentGrade ?: return true
        val lastT = lastSentGradeTMs
        if (abs(target - last) >= config.gradeCommandStep - GRADE_EPS) return true
        return lastT != null && tMs - lastT >= config.gradeResendMs
    }

    fun start(tMs: Long): List<SessionEvent> {
        if (running || finishedTrip) return emptyList()
        running = true
        integrator = SpeedIntegrator(model)
        lastTickTMs = tMs
        val events = ArrayList<SessionEvent>(2)
        events.add(gradeEvent(tMs, trainerGradeTarget(progressM)))
        if (startProgressM >= route.lengthM) {
            finishedTrip = true
            events.add(SessionEvent.TripFinished)
        }
        return events
    }

    fun onPower(watts: Int, tMs: Long) {
        lastPowerW = watts
        lastPowerTMs = tMs
    }

    fun onCadence(rpm: Int, tMs: Long) {
        lastCadenceRpm = rpm
        lastCadenceTMs = tMs
    }

    /** Cadence expires like power: a silent sensor must not freeze the last value on screen. */
    private fun cadenceAt(tMs: Long?): Int? {
        val t = lastCadenceTMs ?: return null
        return if (tMs != null && tMs - t > config.powerTimeoutMs) null else lastCadenceRpm
    }

    fun onHeartRate(bpm: Int, tMs: Long) {
        lastHeartRateBpm = bpm
        lastHeartRateTMs = tMs
    }

    /** Heart rate expires like power: a strap that goes silent must not freeze the last value. */
    private fun heartRateAt(tMs: Long?): Int? {
        val t = lastHeartRateTMs ?: return null
        return if (tMs != null && tMs - t > config.hrTimeoutMs) null else lastHeartRateBpm
    }

    fun pause(tMs: Long) {
        if (!running) return
        running = false
        integrator = null
        lastTickTMs = null
    }

    fun resume(tMs: Long): List<SessionEvent> {
        if (running || finishedTrip) return emptyList()
        running = true
        integrator = SpeedIntegrator(model)
        lastTickTMs = tMs
        return listOf(gradeEvent(tMs, trainerGradeTarget(progressM)))
    }

    fun tick(tMs: Long): List<SessionEvent> {
        if (!running || finishedTrip) return emptyList()
        val lastT = lastTickTMs ?: return emptyList()
        val dtMs = tMs - lastT
        if (dtMs <= 0) return emptyList()
        lastTickTMs = tMs

        val dtS = dtMs / 1000.0
        val effectivePowerW = effectivePowerAt(tMs)
        lastEffectivePowerW = effectivePowerW

        val integrator = this.integrator!!
        val grade = route.profile.gradeAt(progressM)
        val distanceM = integrator.step(effectivePowerW.toDouble(), grade, dtS)
        sessionDistanceM += distanceM
        energyJ += effectivePowerW * dtS
        progressM = (progressM + distanceM).coerceIn(0.0, route.lengthM)
        movingTimeMs += dtMs

        val events = ArrayList<SessionEvent>(3)
        if (progressM >= route.lengthM) {
            finishedTrip = true
            events.add(SessionEvent.TripFinished)
        }

        val target = trainerGradeTarget(progressM)
        if (gradeSendDue(tMs, target)) events.add(gradeEvent(tMs, target))

        // Image triggers: one event per km multiple crossed during this tick.
        while (progressM >= nextImageKmIndex * kmImageM - IMAGE_EPS_M) {
            events.add(SessionEvent.ImageDue(progressM, nextImageKmIndex))
            nextImageKmIndex++
        }

        recordSamplesDue()
        return events
    }

    /** Effective power for this tick: 0 W if none ever received or older than the timeout. */
    private fun effectivePowerAt(tMs: Long): Int {
        val watts = lastPowerW ?: return 0
        val receivedT = lastPowerTMs ?: return 0
        if (tMs - receivedT > config.powerTimeoutMs) return 0
        return Math.round(watts * config.powerCorrection).toInt()
    }

    /** Records one sample for each whole second of moving time reached, at the current state. */
    private fun recordSamplesDue() {
        val secondsNow = (movingTimeMs / 1000).toInt()
        while (recordedSeconds < secondsNow) {
            recordedSeconds++
            val point = route.positionAt(progressM)
            recordedSamples.add(
                Sample(
                    tS = recordedSeconds,
                    powerW = lastEffectivePowerW,
                    cadenceRpm = cadenceAt(lastTickTMs),
                    heartRateBpm = heartRateAt(lastTickTMs),
                    speedMps = integrator?.speedMps ?: 0.0,
                    sessionDistanceM = sessionDistanceM,
                    progressM = progressM,
                    gradePercent = route.profile.gradeAt(progressM),
                    elevationM = route.profile.elevationAt(progressM),
                    lat = point.lat,
                    lon = point.lon,
                )
            )
        }
    }

    fun finish(tMs: Long): Summary {
        running = false
        integrator = null
        val avgPowerW = if (recordedSamples.isEmpty()) 0
        else Math.round(recordedSamples.sumOf { it.powerW.toDouble() } / recordedSamples.size).toInt()
        val maxPowerW = recordedSamples.maxOfOrNull { it.powerW } ?: 0
        var ascentM = 0.0
        for (i in 1 until recordedSamples.size) {
            val delta = recordedSamples[i].elevationM - recordedSamples[i - 1].elevationM
            if (delta > 0) ascentM += delta
        }
        val heartRates = recordedSamples.mapNotNull { it.heartRateBpm }
        return Summary(
            movingTimeS = (movingTimeMs / 1000).toInt(),
            distanceM = sessionDistanceM,
            avgPowerW = avgPowerW,
            maxPowerW = maxPowerW,
            energyKj = energyJ / 1000.0,
            ascentM = ascentM,
            startProgressM = startProgressM,
            endProgressM = progressM,
            avgHeartRateBpm = if (heartRates.isEmpty()) null else heartRates.average().roundToInt(),
            maxHeartRateBpm = heartRates.maxOrNull(),
            caloriesKcal = Energy.kcalFromWorkKj(energyJ / 1000.0),
        )
    }

    val state: LiveState
        get() {
            val speed = if (running) integrator?.speedMps ?: 0.0 else 0.0
            return LiveState(
                running = running,
                speedMps = speed,
                powerW = lastEffectivePowerW,
                cadenceRpm = cadenceAt(lastTickTMs),
                heartRateBpm = heartRateAt(lastTickTMs),
                energyKj = energyJ / 1000.0,
                gradePercent = route.profile.gradeAt(progressM),
                sessionDistanceM = sessionDistanceM,
                movingTimeMs = movingTimeMs,
                progressM = progressM,
                remainingM = route.lengthM - progressM,
                position = route.positionAt(progressM),
                headingDeg = route.headingAt(progressM),
                elevationM = route.profile.elevationAt(progressM),
            )
        }

    val samples: List<Sample>
        get() = recordedSamples

    private companion object {
        /** Guard against floating-point noise in grade comparisons (values are 0.1 multiples). */
        const val GRADE_EPS = 1e-9

        /** Same guard for the km-crossing test. */
        const val IMAGE_EPS_M = 1e-6
    }
}
