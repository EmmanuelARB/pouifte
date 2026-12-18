package app.pouifte.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * Elevation profile as a filled area. The part ridden ([progress] 0..1, null = none) is filled
 * in the "done" colour, the rest with the accent gradient; a marker shows the rider's position.
 * [compact] drops the marker dot and thins the line (trip cards).
 */
@Composable
fun ElevationProfile(
    elevations: DoubleArray,
    progress: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    compact: Boolean = false,
) {
    if (elevations.size < 2) return
    val colors = PouifteTheme.colors
    val minE = elevations.min()
    val span = (elevations.max() - minE).coerceAtLeast(1.0)
    val fraction = progress?.coerceIn(0f, 1f)
    val lineColor = colors.elevationLine
    val fillTop = colors.elevationFillTop
    val fillBottom = colors.elevationFillBottom
    val doneColor = colors.routeDone
    val markerColor = colors.route
    Canvas(modifier.fillMaxWidth().height(height)) {
        val w = size.width
        val h = size.height
        val n = elevations.size
        fun x(i: Int) = w * i / (n - 1)
        fun y(i: Int) = h * (1f - ((elevations[i] - minE) / span).toFloat()) * 0.86f + h * 0.08f
        val line = Path().apply {
            moveTo(x(0), y(0))
            for (i in 1 until n) lineTo(x(i), y(i))
        }
        val area = Path().apply {
            addPath(line)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(fillTop, fillBottom)))
        if (fraction != null && fraction > 0f) {
            clipRect(right = w * fraction) {
                drawPath(area, Brush.verticalGradient(listOf(doneColor.copy(alpha = 0.75f), doneColor.copy(alpha = 0.10f))))
            }
        }
        val stroke = Stroke(width = if (compact) 2f else 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(line, lineColor, style = stroke)
        if (fraction != null && fraction > 0f) {
            clipRect(right = w * fraction) { drawPath(line, doneColor, style = stroke) }
            val mx = w * fraction
            val idx = (fraction * (n - 1)).toInt().coerceIn(0, n - 1)
            drawLine(markerColor, Offset(mx, 0f), Offset(mx, h), strokeWidth = if (compact) 2f else 3f)
            if (!compact) {
                drawCircle(Color.White, 9f, Offset(mx, y(idx)))
                drawCircle(markerColor, 6f, Offset(mx, y(idx)))
            }
        }
    }
}

/** Maps a touch x coordinate to the nearest sample, clamped to both ends of the chart. */
internal fun chartIndexAt(x: Float, width: Float, valueCount: Int): Int? {
    if (valueCount < 2 || width <= 0f || !x.isFinite() || !width.isFinite()) return null
    return (x.coerceIn(0f, width) / width * (valueCount - 1)).roundToInt()
        .coerceIn(0, valueCount - 1)
}

/** Contiguous valid ranges: NaN represents a missing sensor value and must remain a gap. */
private fun validSegments(values: List<Float>): List<IntRange> = buildList {
    var index = 0
    while (index < values.size) {
        if (values[index].isNaN()) {
            index++
            continue
        }
        val start = index
        while (index < values.size && !values[index].isNaN()) index++
        add(start until index)
    }
}

/**
 * Minimal filled curve of a series (power over a ride, heart rate), scaled to its own range.
 * Used by the history detail, the ride summary and the history list sparklines. NaN values are
 * left as gaps. When [onSelectedIndexChange] is supplied, taps and horizontal drags select the
 * nearest sample; the parent owns [selectedIndex] so several charts can share one cursor.
 */
@Composable
fun Sparkline(
    values: List<Float>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 80.dp,
    filled: Boolean = true,
    strokeWidth: Float = 2.5f,
    reference: List<Float>? = null,
    referenceColor: Color = Color.Unspecified,
    selectedIndex: Int? = null,
    onSelectedIndexChange: ((Int) -> Unit)? = null,
) {
    val validValues = values.filter { !it.isNaN() }
    if (validValues.size < 2) return
    // The reference (e.g. the workout target) shares the scale; NaN = no target at that point.
    val refValues = reference?.filter { !it.isNaN() }.orEmpty()
    val min = minOf(validValues.min(), refValues.minOrNull() ?: Float.MAX_VALUE)
    val max = maxOf(validValues.max(), refValues.maxOrNull() ?: Float.MIN_VALUE)
    val span = (max - min).coerceAtLeast(1f)
    val currentOnSelectedIndexChange = rememberUpdatedState(onSelectedIndexChange)
    val interactionModifier = if (onSelectedIndexChange == null) Modifier else {
        Modifier.pointerInput(values.size) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                chartIndexAt(down.position.x, size.width.toFloat(), values.size)?.let {
                    currentOnSelectedIndexChange.value?.invoke(it)
                }
                // Only claim horizontal gestures, leaving vertical scrolling to the parent.
                val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                    chartIndexAt(change.position.x, size.width.toFloat(), values.size)?.let {
                        currentOnSelectedIndexChange.value?.invoke(it)
                    }
                    change.consume()
                }
                if (dragStart != null) {
                    drag(dragStart.id) { change ->
                        chartIndexAt(change.position.x, size.width.toFloat(), values.size)?.let {
                            currentOnSelectedIndexChange.value?.invoke(it)
                        }
                        change.consume()
                    }
                }
            }
        }
    }
    Canvas(modifier.then(interactionModifier).fillMaxWidth().height(height)) {
        val w = size.width
        val h = size.height
        fun point(index: Int): Offset {
            val x = w * index / (values.size - 1)
            val y = h * (1f - (values[index] - min) / span) * 0.88f + h * 0.06f
            return Offset(x, y)
        }
        // One point per pixel at most within each valid segment; missing samples stay gaps.
        for (segment in validSegments(values)) {
            val line = Path()
            val step = (segment.count() / w.coerceAtLeast(1f)).coerceAtLeast(1f).toInt()
            var index = segment.first
            var first = true
            var lastAdded = index
            while (index <= segment.last) {
                val p = point(index)
                if (first) { line.moveTo(p.x, p.y); first = false } else line.lineTo(p.x, p.y)
                lastAdded = index
                index += step
            }
            if (lastAdded != segment.last) {
                val p = point(segment.last)
                line.lineTo(p.x, p.y)
            }
            if (filled) {
                val area = Path().apply {
                    addPath(line)
                    lineTo(point(segment.last).x, h)
                    lineTo(point(segment.first).x, h)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.40f), color.copy(alpha = 0.03f))))
            }
            drawPath(line, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (reference != null && reference.size >= 2) {
            val refLine = Path()
            var pen = false
            var j = 0f
            val refStep = (reference.size / w.coerceAtLeast(1f)).coerceAtLeast(1f)
            while (j < reference.size) {
                val v = reference[j.toInt()]
                if (v.isNaN()) pen = false else {
                    val x = w * j / (reference.size - 1)
                    val y = h * (1f - (v - min) / span) * 0.88f + h * 0.06f
                    if (pen) refLine.lineTo(x, y) else { refLine.moveTo(x, y); pen = true }
                }
                j += refStep
            }
            drawPath(refLine, referenceColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (selectedIndex != null && selectedIndex in values.indices) {
            val x = w * selectedIndex / (values.size - 1)
            drawLine(color, Offset(x, 0f), Offset(x, h), strokeWidth = 2f)
            if (!values[selectedIndex].isNaN()) {
                val p = point(selectedIndex)
                drawCircle(Color.White, 8f, p)
                drawCircle(color, 5f, p)
            }
        }
    }
}

/** Titled card around a [Sparkline] with the min/max of the series (history detail, ride summary). */
@Composable
fun ChartCard(
    title: String,
    values: List<Float>,
    color: Color,
    modifier: Modifier = Modifier,
    reference: List<Float>? = null,
    referenceColor: Color = Color.Unspecified,
    referenceLabel: String? = null,
    selectedIndex: Int? = null,
    onSelectedIndexChange: ((Int) -> Unit)? = null,
) {
    val validValues = values.filter { !it.isNaN() }
    if (validValues.size < 2) return
    val selectedValue = selectedIndex?.let { values.getOrNull(it) }?.takeIf { !it.isNaN() }
    val summary = if (selectedIndex != null) {
        selectedValue?.let { "%d".format(it.roundToInt()) } ?: "—"
    } else {
        "min %d · max %d".format(validValues.min().roundToInt(), validValues.max().roundToInt())
    }
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium)
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (selectedIndex != null) color else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Sparkline(
            values, color, height = 110.dp, reference = reference, referenceColor = referenceColor,
            selectedIndex = selectedIndex, onSelectedIndexChange = onSelectedIndexChange,
        )
        if (reference != null && referenceLabel != null) {
            Text("— $referenceLabel", style = MaterialTheme.typography.labelSmall, color = referenceColor)
        }
    }
}
