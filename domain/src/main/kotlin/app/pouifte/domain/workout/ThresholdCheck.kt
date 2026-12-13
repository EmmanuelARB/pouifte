package app.pouifte.domain.workout

import app.pouifte.domain.i18n.Lang
import kotlin.math.roundToInt

/** One second of a ride: moving-time second, effective power and heart rate when a strap reports. */
data class PowerHrSample(val tS: Int, val powerW: Int, val heartRateBpm: Int?)

/** Outcome of the FTP test: the average of the 20 min effort and the FTP it gives (95 %). */
data class FtpTestResult(val avgPowerW: Int, val ftpW: Int)

enum class ThresholdIssue { FTP_TOO_LOW, FTP_TOO_HIGH, MAX_HR_TOO_LOW }

/**
 * A suspicion that the profile's FTP or max heart rate is off.
 * [suggestedValue] is a proposed replacement (W or bpm) when the evidence gives one.
 * [basedOnHistory] is true when previous rides take part in the evidence.
 */
data class ThresholdWarning(
    val issue: ThresholdIssue,
    val suggestedValue: Int?,
    val basedOnHistory: Boolean,
    val message: String,
)

/**
 * Looks at a finished ride (and the previous ones) for signs that the FTP and/or the max heart rate
 * stored in the profile are wrong. Pure and conservative: it only speaks when the evidence is clear.
 *
 * - FTP too low: the best 20 min (x 0.95) or 60 min power, over this ride and the recent ones,
 *   is at least [FTP_MARGIN] above the FTP; or a sustained block at >= 85 % of the FTP was ridden
 *   at a very low heart rate (<= 68 % of max).
 * - FTP too high: a sustained block of 5 min or more at <= 95 % of the FTP, really ridden, at
 *   >= 92 % of max HR (kept back when the max HR itself looks wrong).
 * - Max HR too low: a heart rate held 5 s above the profile's max, in this ride or the recent ones.
 */
object ThresholdCheck {
    const val FTP_MARGIN = 1.05
    private const val HR_HOLD_S = 5
    private const val HR_MARGIN_BPM = 2
    private const val BLOCK_MIN_S = 300
    private const val BLOCK_SKIP_S = 60
    private const val TOO_HIGH_HR_RATIO = 0.92
    private const val TOO_LOW_HR_RATIO = 0.68

    /** Best mean power over [windowS] consecutive seconds (gaps count as 0 W); null if the ride is shorter. */
    fun bestMeanPower(samples: List<PowerHrSample>, windowS: Int): Double? {
        if (samples.isEmpty()) return null
        val len = samples.maxOf { it.tS } + 1
        if (len - 1 < windowS) return null
        val power = DoubleArray(len)
        for (s in samples) if (s.tS >= 0) power[s.tS] = s.powerW.toDouble()
        var sum = 0.0
        var best = 0.0
        for (i in 1 until len) {
            sum += power[i]
            if (i > windowS) sum -= power[i - windowS]
            if (i >= windowS && sum / windowS > best) best = sum / windowS
        }
        return best
    }

    /** FTP suggested by one ride's mean-max power: 95 % of the best 20 min, or the best 60 min. */
    fun ftpEstimate(samples: List<PowerHrSample>): Int? {
        val a = bestMeanPower(samples, 1200)?.let { it * 0.95 }
        val b = bestMeanPower(samples, 3600)
        return listOfNotNull(a, b).maxOrNull()?.roundToInt()
    }

    /** Highest heart rate held for [HR_HOLD_S] consecutive seconds, null without HR. */
    fun peakHeartRate(samples: List<PowerHrSample>): Int? {
        val hr = samples.filter { it.heartRateBpm != null }.associate { it.tS to it.heartRateBpm!! }
        if (hr.isEmpty()) return null
        var best = 0
        for (t in hr.keys) {
            // Held for the whole window: the lowest value in it.
            val window = (t until t + HR_HOLD_S).map { hr[it] }
            if (window.any { it == null }) continue
            val low = window.minOf { it!! }
            if (low > best) best = low
        }
        return best.takeIf { it > 0 }
    }

    /** The FTP test result, or null if [workout] is not the test or the 20 min effort was not completed. */
    fun ftpTestResult(workout: Workout, samples: List<PowerHrSample>): FtpTestResult? {
        if (!workout.isFtpTest) return null
        var start = 0
        var effort: WorkoutStep? = null
        for (step in workout.steps) {
            if (step.free) { effort = step; break }
            start += step.durationS
        }
        effort ?: return null
        val end = start + effort.durationS
        val inEffort = samples.filter { it.tS in (start + 1)..end }
        if (inEffort.size < effort.durationS * 95 / 100) return null
        val avg = inEffort.sumOf { it.powerW.toDouble() } / effort.durationS
        if (avg <= 0) return null
        return FtpTestResult(avg.roundToInt(), (avg * 0.95).roundToInt())
    }

    /**
     * [ftpW] and [maxHrBpm] are the profile's values (0 = unknown, that check is skipped).
     * [workout] is the ride's workout, if any. [previous] are the recent rides of the same profile.
     */
    fun evaluate(
        ftpW: Int,
        maxHrBpm: Int,
        workout: Workout?,
        current: List<PowerHrSample>,
        previous: List<List<PowerHrSample>>,
        lang: Lang,
    ): List<ThresholdWarning> {
        val out = ArrayList<ThresholdWarning>()

        // Max HR.
        var maxHrWrong = false
        if (maxHrBpm > 0) {
            val cur = peakHeartRate(current) ?: 0
            val prev = previous.maxOfOrNull { peakHeartRate(it) ?: 0 } ?: 0
            val peak = maxOf(cur, prev)
            if (peak > maxHrBpm + HR_MARGIN_BPM) {
                maxHrWrong = true
                val history = prev > maxHrBpm + HR_MARGIN_BPM
                out.add(
                    ThresholdWarning(
                        ThresholdIssue.MAX_HR_TOO_LOW, peak, history,
                        maxHrMessage(lang, history, peak, maxHrBpm),
                    ),
                )
            }
        }

        if (ftpW <= 0) return out

        // FTP from mean-max power.
        val curEst = ftpEstimate(current) ?: 0
        val prevEst = previous.maxOfOrNull { ftpEstimate(it) ?: 0 } ?: 0
        val est = maxOf(curEst, prevEst)
        var ftpLow = false
        if (est >= ftpW * FTP_MARGIN) {
            ftpLow = true
            val history = prevEst >= ftpW * FTP_MARGIN
            out.add(
                ThresholdWarning(
                    ThresholdIssue.FTP_TOO_LOW, roundTo5(est), history,
                    ftpLowEstimateMessage(lang, history, roundTo5(est), ftpW),
                ),
            )
        }

        // FTP from the heart rate in the sustained blocks of the workout.
        if (workout != null && maxHrBpm > 0) {
            val blocks = workBlocks(workout, current, ftpW, maxHrBpm)
            if (!ftpLow && blocks.any { it.fraction >= 0.85 && it.hrRatio <= TOO_LOW_HR_RATIO }) {
                out.add(
                    ThresholdWarning(
                        ThresholdIssue.FTP_TOO_LOW, null, false,
                        ftpLowHeartRateMessage(lang),
                    ),
                )
            }
            if (!maxHrWrong && !ftpLow && blocks.any { it.fraction <= 0.95 && it.hrRatio >= TOO_HIGH_HR_RATIO && it.powerRatio >= 0.9 }) {
                out.add(
                    ThresholdWarning(
                        ThresholdIssue.FTP_TOO_HIGH, null, false,
                        ftpHighMessage(lang),
                    ),
                )
            }
        }
        return out
    }

    private fun roundTo5(w: Int) = (w / 5.0).roundToInt() * 5

    /** Each message is built whole in one language; nothing is concatenated across languages. */

    private fun maxHrMessage(lang: Lang, history: Boolean, heldBpm: Int, setBpm: Int): String = when (lang) {
        Lang.FR ->
            "Au regard de cet entraînement${if (history) " et des précédents" else ""}, il est probable " +
                "que ta FC max soit en réalité plus élevée : tu as tenu $heldBpm bpm alors qu'elle est " +
                "réglée à $setBpm bpm."
        Lang.EN ->
            "Based on this workout${if (history) " and previous ones" else ""}, your max heart rate is probably " +
                "higher: you held $heldBpm bpm while it is set to $setBpm bpm."
        Lang.ES ->
            "Según este entrenamiento${if (history) " y los anteriores" else ""}, es probable que tu FC máx. sea " +
                "más alta: mantuviste $heldBpm lpm mientras que está configurada en $setBpm lpm."
        Lang.DE ->
            "Nach diesem Training${if (history) " und den vorherigen" else ""} ist deine maximale Herzfrequenz " +
                "wahrscheinlich höher: Du hast $heldBpm bpm gehalten, eingestellt sind $setBpm bpm."
        Lang.IT ->
            "In base a questo allenamento${if (history) " e ai precedenti" else ""}, è probabile che la tua FC max sia " +
                "più alta: hai mantenuto $heldBpm bpm mentre è impostata a $setBpm bpm."
    }

    private fun ftpLowEstimateMessage(lang: Lang, history: Boolean, suggestedW: Int, setW: Int): String = when (lang) {
        Lang.FR ->
            "Au regard de cet entraînement${if (history) " et des précédents" else ""}, il est probable " +
                "que ta FTP soit en réalité plus élevée : environ $suggestedW W contre $setW W réglés."
        Lang.EN ->
            "Based on this workout${if (history) " and previous ones" else ""}, your FTP is probably higher: " +
                "about $suggestedW W versus $setW W set."
        Lang.ES ->
            "Según este entrenamiento${if (history) " y los anteriores" else ""}, es probable que tu FTP sea más alta: " +
                "unos $suggestedW W frente a los $setW W configurados."
        Lang.DE ->
            "Nach diesem Training${if (history) " und den vorherigen" else ""} ist deine FTP wahrscheinlich höher: " +
                "etwa $suggestedW W gegenüber eingestellten $setW W."
        Lang.IT ->
            "In base a questo allenamento${if (history) " e ai precedenti" else ""}, è probabile che la tua FTP sia più alta: " +
                "circa $suggestedW W contro i $setW W impostati."
    }

    private fun ftpLowHeartRateMessage(lang: Lang): String = when (lang) {
        Lang.FR ->
            "Au regard de cet entraînement, il est probable que ta FTP soit en réalité plus élevée : " +
                "tes blocs soutenus à plus de 85 % de la FTP se sont faits à un rythme cardiaque très bas " +
                "(ou alors ta FC max est trop haute)."
        Lang.EN ->
            "Based on this workout, your FTP is probably higher: your sustained blocks above 85 % of your FTP " +
                "were ridden at a very low heart rate (or your max heart rate is set too high)."
        Lang.ES ->
            "Según este entrenamiento, es probable que tu FTP sea más alta: tus bloques sostenidos por encima del 85 % de la FTP " +
                "se hicieron con una frecuencia cardíaca muy baja (o tu FC máx. está configurada demasiado alta)."
        Lang.DE ->
            "Nach diesem Training ist deine FTP wahrscheinlich höher: Deine anhaltenden Blöcke über 85 % der FTP " +
                "wurden mit sehr niedriger Herzfrequenz gefahren (oder deine maximale Herzfrequenz ist zu hoch eingestellt)."
        Lang.IT ->
            "In base a questo allenamento, è probabile che la tua FTP sia più alta: i tuoi blocchi sostenuti oltre l'85 % della FTP " +
                "sono stati pedalati a una frequenza cardiaca molto bassa (oppure la tua FC max è impostata troppo alta)."
    }

    private fun ftpHighMessage(lang: Lang): String = when (lang) {
        Lang.FR ->
            "Au regard de cet entraînement, il est probable que ta FTP soit en réalité plus basse : " +
                "des blocs de plus de 5 min sous la FTP t'ont amené près de ta FC max."
        Lang.EN ->
            "Based on this workout, your FTP is probably lower: blocks of more than 5 min below your FTP " +
                "brought you close to your max heart rate."
        Lang.ES ->
            "Según este entrenamiento, es probable que tu FTP sea más baja: bloques de más de 5 min por debajo de la FTP " +
                "te llevaron cerca de tu FC máx."
        Lang.DE ->
            "Nach diesem Training ist deine FTP wahrscheinlich niedriger: Blöcke von mehr als 5 min unterhalb der FTP " +
                "haben dich nahe an deine maximale Herzfrequenz gebracht."
        Lang.IT ->
            "In base a questo allenamento, è probabile che la tua FTP sia più bassa: blocchi di oltre 5 min sotto la FTP " +
                "ti hanno portato vicino alla tua FC max."
    }

    private data class Block(val fraction: Double, val hrRatio: Double, val powerRatio: Double)

    /** Sustained work steps (>= 5 min, not free) with their mean HR as a share of max HR. */
    private fun workBlocks(workout: Workout, samples: List<PowerHrSample>, ftpW: Int, maxHrBpm: Int): List<Block> {
        val runner = WorkoutRunner(workout, ftpW)
        val blocks = ArrayList<Block>()
        var start = 0
        for (step in workout.steps) {
            val end = start + step.durationS
            if (step.kind == StepKind.WORK && !step.free && step.durationS >= BLOCK_MIN_S) {
                val from = start + BLOCK_SKIP_S
                val inStep = samples.filter { it.tS in (from + 1)..end }
                val withHr = inStep.mapNotNull { it.heartRateBpm }
                val seconds = end - from
                if (withHr.size >= seconds * 0.7) {
                    val fraction = (step.startFraction + step.endFraction) / 2
                    val targetW = runner.watts(fraction).coerceAtLeast(1)
                    blocks.add(
                        Block(
                            fraction,
                            withHr.average() / maxHrBpm,
                            inStep.sumOf { it.powerW.toDouble() } / seconds / targetW,
                        ),
                    )
                }
            }
            start = end
        }
        return blocks
    }
}
