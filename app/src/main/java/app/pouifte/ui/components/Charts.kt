package app.pouifte.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pouifte.ui.theme.PouifteTheme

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

/**
 * Minimal filled curve of a series (power over a ride, heart rate), scaled to its own range.
 * Used by the history detail, the ride summary and the history list sparklines.
 */
@Composable
fun Sparkline(
    values: List<Float>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 80.dp,
    filled: Boolean = true,
    strokeWidth: Float = 2.5f,
) {
    if (values.size < 2) return
    val min = values.min()
    val max = values.max()
    val span = (max - min).coerceAtLeast(1f)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val w = size.width
        val h = size.height
        // One point per pixel at most: downsample long rides so the path stays cheap.
        val step = (values.size / w.coerceAtLeast(1f)).coerceAtLeast(1f)
        val line = Path()
        var i = 0f
        var first = true
        while (i < values.size) {
            val v = values[i.toInt()]
            val x = w * i / (values.size - 1)
            val y = h * (1f - (v - min) / span) * 0.88f + h * 0.06f
            if (first) { line.moveTo(x, y); first = false } else line.lineTo(x, y)
            i += step
        }
        line.lineTo(w, h * (1f - (values.last() - min) / span) * 0.88f + h * 0.06f)
        if (filled) {
            val area = Path().apply {
                addPath(line)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.40f), color.copy(alpha = 0.03f))))
        }
        drawPath(line, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
