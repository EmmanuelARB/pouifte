package app.pouifte.domain.workout

import app.pouifte.domain.i18n.Lang
import kotlin.math.roundToInt

enum class StepKind { WARMUP, WORK, RECOVERY, COOLDOWN }

/** Global power multiplier chosen before starting a workout. Normal keeps the catalogue targets. */
enum class WorkoutDifficulty(val key: String, val powerFactor: Double) {
    EASY("easy", 0.8),
    NORMAL("normal", 1.0),
    HARD("hard", 1.2);

    companion object {
        fun fromKey(key: String?): WorkoutDifficulty =
            entries.firstOrNull { it.key == key } ?: NORMAL
    }
}

/** One block of a workout; the target power moves linearly from [startFraction] to [endFraction] of the FTP. */
data class WorkoutStep(
    val label: String,
    val kind: StepKind,
    val durationS: Int,
    val startFraction: Double,
    val endFraction: Double = startFraction,
    /** Cadence the step asks for, in rpm; null when the rider is free to pedal as he likes. */
    val cadence: IntRange? = null,
    /**
     * Free effort: the trainer is not held at a target (grade simulation, flat), the rider gives what
     * he can. The fractions then only draw the chart. Used by the FTP test.
     */
    val free: Boolean = false,
) {
    init {
        require(durationS > 0) { "step duration must be > 0" }
        require(startFraction > 0 && endFraction > 0) { "fractions must be > 0" }
    }

    /** Target at [elapsedS] seconds into the step, as a fraction of the FTP. */
    fun fractionAt(elapsedS: Double): Double {
        val t = (elapsedS / durationS).coerceIn(0.0, 1.0)
        return startFraction + (endFraction - startFraction) * t
    }
}

data class Workout(
    val id: String,
    val style: WorkoutStyle,
    val totalMin: Int,
    val steps: List<WorkoutStep>,
    /** Language the texts of this workout (name, step labels) are written in. */
    val lang: Lang,
    /** Power level applied to every step; catalogue workouts start at [WorkoutDifficulty.NORMAL]. */
    val difficulty: WorkoutDifficulty = WorkoutDifficulty.NORMAL,
) {
    val isFtpTest: Boolean get() = style == WorkoutStyle.FTP_TEST
    val durationS: Int = steps.sumOf { it.durationS }
    val name: String get() = "${style.label(lang)} · $totalMin min"

    /** Average intensity as a fraction of the FTP, weighted by time (ramps use their mean). */
    val averageFraction: Double
        get() = steps.sumOf { it.durationS * (it.startFraction + it.endFraction) / 2 } / durationS

    /** Returns the same workout at another power level, preserving durations, cadence and free efforts. */
    fun withDifficulty(difficulty: WorkoutDifficulty): Workout {
        if (difficulty == this.difficulty) return this
        val factor = difficulty.powerFactor / this.difficulty.powerFactor
        return copy(
            steps = steps.map { step ->
                step.copy(
                    startFraction = step.startFraction * factor,
                    endFraction = step.endFraction * factor,
                )
            },
            difficulty = difficulty,
        )
    }
}

/** Where the rider is in a workout at a given moment. */
data class WorkoutPosition(
    val stepIndex: Int,
    val step: WorkoutStep,
    val stepRemainingS: Int,
    val totalRemainingS: Int,
    val targetW: Int,
    val next: WorkoutStep?,
    val nextTargetW: Int?,
)

/**
 * Resolves a workout against a rider's FTP; targets are rounded to 5 W. [ftpW] may be 0 (unknown)
 * only for the FTP test: every target is then 0, meaning "free" (see [WorkoutPosition.targetW]).
 * A free step has targetW = 0 too.
 */
class WorkoutRunner(val workout: Workout, val ftpW: Int) {
    init {
        require(ftpW >= 0) { "FTP must be >= 0" }
        require(ftpW > 0 || workout.isFtpTest) { "FTP must be > 0" }
    }

    /** null once the workout is over. */
    fun at(elapsedS: Double): WorkoutPosition? {
        if (elapsedS >= workout.durationS) return null
        var start = 0.0
        for ((i, step) in workout.steps.withIndex()) {
            val end = start + step.durationS
            if (elapsedS < end) {
                val inStep = elapsedS - start
                val next = workout.steps.getOrNull(i + 1)
                return WorkoutPosition(
                    stepIndex = i,
                    step = step,
                    stepRemainingS = Math.ceil(end - elapsedS).toInt(),
                    totalRemainingS = Math.ceil(workout.durationS - elapsedS).toInt(),
                    targetW = if (step.free) 0 else watts(step.fractionAt(inStep)),
                    next = next,
                    nextTargetW = next?.let { if (it.free) 0 else watts(it.startFraction) },
                )
            }
            start = end
        }
        return null
    }

    fun watts(fraction: Double): Int = ((fraction * ftpW) / 5.0).roundToInt() * 5
}
