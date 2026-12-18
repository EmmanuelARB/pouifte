package app.pouifte.ui.workout

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pouifte.R
import app.pouifte.domain.workout.StepKind
import app.pouifte.ui.theme.Numerals
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Spacing
import app.pouifte.ui.theme.Zones
import app.pouifte.domain.workout.Workout
import app.pouifte.domain.workout.WorkoutRunner

/** Colour of an intensity (fraction of the FTP): easy green, then yellow, orange, red. */
fun intensityColor(fraction: Double): Color = Zones.power(fraction)

fun mmss(totalS: Int): String = "%d:%02d".format(totalS / 60, totalS % 60)

/** The whole workout as bars (height = intensity, width = time), with a cursor at [elapsedS] when riding. */
@Composable
fun WorkoutChart(workout: Workout, modifier: Modifier = Modifier, height: Dp = 56.dp, elapsedS: Double? = null) {
    val plot = PouifteTheme.colors.chartBackground
    val cursor = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.fillMaxWidth().height(height).background(plot, MaterialTheme.shapes.extraSmall)) {
        val total = workout.durationS.toFloat()
        // Keep the usual scale, but do not clip the hardest intervals at 120 % difficulty.
        val maxFraction = workout.steps.maxOf { maxOf(it.startFraction, it.endFraction) }
            .toFloat().coerceAtLeast(1.4f)
        var x = 0f
        for (step in workout.steps) {
            val w = size.width * step.durationS / total
            val a = (step.startFraction / maxFraction).toFloat().coerceAtMost(1f)
            val b = (step.endFraction / maxFraction).toFloat().coerceAtMost(1f)
            if (step.startFraction == step.endFraction) {
                drawRect(intensityColor(step.startFraction), Offset(x, size.height * (1 - a)), Size(w, size.height * a))
            } else {
                // Ramp: thin vertical slices so the colour follows the intensity.
                val slices = (w / 3f).toInt().coerceAtLeast(1)
                for (i in 0 until slices) {
                    val t = (i + 0.5f) / slices
                    val f = step.startFraction + (step.endFraction - step.startFraction) * t
                    val h = (a + (b - a) * t)
                    drawRect(intensityColor(f), Offset(x + w * i / slices, size.height * (1 - h)), Size(w / slices + 0.5f, size.height * h))
                }
            }
            x += w
        }
        if (elapsedS != null) {
            val cx = size.width * (elapsedS / total).toFloat().coerceIn(0f, 1f)
            drawLine(cursor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 3f)
        }
    }
}

/** Top strip of the ride screen in training mode: target, real power, time left, next step. */
@Composable
fun WorkoutPanel(
    workout: Workout,
    ftpW: Int,
    elapsedS: Double,
    powerW: Int,
    cadenceRpm: Int?,
    done: Boolean,
    modifier: Modifier = Modifier,
    /** Tall narrow variant (side column): everything stacked, no outer padding. */
    vertical: Boolean = false,
) {
    val runner = remember(workout, ftpW) { WorkoutRunner(workout, ftpW) }
    val position = runner.at(elapsedS)
    Card(
        modifier.padding(if (vertical) 0.dp else Spacing.s),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (position == null) {
                Text(
                    if (done) stringResource(R.string.workout_done) else workout.name,
                    style = MaterialTheme.typography.headlineSmall,
                )
            } else {
                val color = intensityColor(if (ftpW > 0 && position.targetW > 0) position.targetW.toDouble() / ftpW else position.step.startFraction)
                val stepInfo: @Composable () -> Unit = {
                    Column {
                        Text(position.step.label, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            stringResource(R.string.workout_step_remaining, mmss(position.stepRemainingS), mmss(position.totalRemainingS)),
                            style = Numerals.m, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val power: @Composable (Alignment.Horizontal) -> Unit = { align ->
                    Column(horizontalAlignment = align) {
                        Text(
                            if (position.targetW > 0) stringResource(R.string.workout_target_w, position.targetW)
                            else stringResource(R.string.workout_free_effort),
                            style = Numerals.l, color = color,
                        )
                        Text(stringResource(R.string.workout_actual_w, powerW), style = Numerals.m, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (vertical) {
                    stepInfo()
                    power(Alignment.Start)
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        stepInfo()
                        power(Alignment.End)
                    }
                }
                position.step.cadence?.let { range -> CadenceLine(range, cadenceRpm) }
                position.next?.let { next ->
                    val label = if (next.kind == StepKind.COOLDOWN) next.label
                    else if ((position.nextTargetW ?: 0) <= 0) stringResource(R.string.workout_next_free, next.label)
                    else stringResource(R.string.workout_next_target, next.label, position.nextTargetW ?: 0)
                    Text(stringResource(R.string.workout_next, label), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            WorkoutChart(workout, height = if (vertical) 90.dp else 56.dp, elapsedS = elapsedS)
        }
    }
}


/** Cadence asked by the step against the real one: green inside the range, orange with an arrow outside. */
@Composable
private fun CadenceLine(range: IntRange, cadenceRpm: Int?) {
    val color = when {
        cadenceRpm == null -> MaterialTheme.colorScheme.onSurfaceVariant
        cadenceRpm < range.first -> PouifteTheme.colors.cadenceOff
        cadenceRpm > range.last -> PouifteTheme.colors.cadenceOff
        else -> PouifteTheme.colors.cadenceOk
    }
    val text = when {
        cadenceRpm == null -> stringResource(R.string.workout_cadence_none, range.first, range.last, "—")
        cadenceRpm < range.first -> stringResource(R.string.workout_cadence_low, range.first, range.last, cadenceRpm)
        cadenceRpm > range.last -> stringResource(R.string.workout_cadence_high, range.first, range.last, cadenceRpm)
        else -> stringResource(R.string.workout_cadence_ok, range.first, range.last, cadenceRpm)
    }
    Text(
        text,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), color = color,
    )
}

/**
 * Big countdown shown over the map during the last [COUNTDOWN_S] seconds of a step:
 * "Passage à 250 W dans 10… 9… 8…", with the cadence the next step asks for.
 */
@Composable
fun StepCountdown(
    workout: Workout,
    ftpW: Int,
    elapsedS: Double,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val runner = remember(workout, ftpW) { WorkoutRunner(workout, ftpW) }
    val position = runner.at(elapsedS) ?: return
    val next = position.next ?: return
    if (position.stepRemainingS > COUNTDOWN_S) return
    val nextW = position.nextTargetW ?: return
    val color = intensityColor(if (ftpW > 0 && nextW > 0) nextW.toDouble() / ftpW else next.startFraction)
    Column(
        modifier.background(
            MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
            MaterialTheme.shapes.extraLarge,
        ).padding(if (compact) Spacing.s else Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (nextW > 0) stringResource(R.string.workout_countdown_watts, nextW) else stringResource(R.string.workout_countdown_free),
            color = MaterialTheme.colorScheme.onSurface,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.headlineMedium,
        )
        Text(
            "${position.stepRemainingS}",
            color = color,
            style = if (compact) Numerals.xl else Numerals.hero.copy(fontSize = 150.sp, lineHeight = 156.sp),
        )
        Text(
            next.label + (next.cadence?.let { " · ${it.first}–${it.last} rpm" } ?: ""),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleLarge,
        )
    }
}

const val COUNTDOWN_S = 10
