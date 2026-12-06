package app.pouifte.ui.session

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import app.pouifte.ui.theme.CyclistColors
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A small procedural 3D cyclist (no model file, no licence): a skeleton in metres, pedalled by a
 * crank angle, projected with a pinhole camera behind and above the bike. MapLibre Native has no
 * 3D model layer, so this is drawn as an overlay at the screen point where the session camera
 * pins the rider.
 */

/** x right, y up (metres above ground), z forward. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    fun length() = sqrt(x * x + y * y + z * z)
}

/** One round-capped limb of the figure; [widthM] is its thickness in metres. */
data class Limb(val a: Vec3, val b: Vec3, val widthM: Double, val color: Color, val widthEndM: Double = widthM)

private const val THIGH_M = 0.43
private const val SHIN_M = 0.43
private const val CRANK_M = 0.17
private val BOTTOM_BRACKET = Vec3(0.0, 0.28, 0.0)

/**
 * Knee of a two-bone leg from [hip] to [foot] in the leg's own vertical plane (x is kept), the knee
 * bending forward (+z). The reach is clamped so a fully extended leg never breaks the bone lengths.
 */
fun kneePosition(hip: Vec3, foot: Vec3): Vec3 {
    val dy = foot.y - hip.y
    val dz = foot.z - hip.z
    val d = sqrt(dy * dy + dz * dz).coerceIn(0.05, THIGH_M + SHIN_M - 0.002)
    val along = (THIGH_M * THIGH_M - SHIN_M * SHIN_M + d * d) / (2 * d)
    val h = sqrt((THIGH_M * THIGH_M - along * along).coerceAtLeast(0.0))
    val uy = dy / sqrt(dy * dy + dz * dz)
    val uz = dz / sqrt(dy * dy + dz * dz)
    // Perpendicular in the (y, z) plane that points forward.
    var py = -uz
    var pz = uy
    if (pz < 0) { py = -py; pz = -pz }
    return Vec3(hip.x, hip.y + uy * along + py * h, hip.z + uz * along + pz * h)
}

/** Foot (pedal) position of the leg whose crank is at [crankRad]; 0 = crank pointing forward. */
fun pedalPosition(crankRad: Double, side: Double): Vec3 =
    BOTTOM_BRACKET + Vec3(0.11 * side, sin(crankRad) * -CRANK_M, cos(crankRad) * CRANK_M)

/** The whole figure for one crank angle, far-to-near order is applied by the renderer. */
fun cyclistLimbs(crankRad: Double, female: Boolean): List<Limb> {
    val jersey = if (female) CyclistColors.jerseyFemale else CyclistColors.jerseyMale
    val shorts = CyclistColors.shorts
    val skin = CyclistColors.skin
    val tyre = CyclistColors.tyre
    val frame = CyclistColors.frame
    val hair = if (female) CyclistColors.hairFemale else CyclistColors.hairMale

    val shoulderHalf = if (female) 0.17 else 0.205
    val hipHalf = if (female) 0.105 else 0.09
    val torsoWidth = if (female) 0.17 else 0.22

    val limbs = ArrayList<Limb>()

    // Wheels, as polylines in the y-z plane.
    fun wheel(cz: Double) {
        val n = 28
        val centre = Vec3(0.0, 0.34, cz)
        for (i in 0 until n) {
            val a0 = 2 * PI * i / n
            val a1 = 2 * PI * (i + 1) / n
            limbs.add(
                Limb(
                    centre + Vec3(0.0, sin(a0) * 0.34, cos(a0) * 0.34),
                    centre + Vec3(0.0, sin(a1) * 0.34, cos(a1) * 0.34),
                    0.03, tyre,
                ),
            )
        }
    }
    val rearAxle = Vec3(0.0, 0.34, -0.43)
    val frontAxle = Vec3(0.0, 0.34, 0.62)
    wheel(rearAxle.z)
    wheel(frontAxle.z)

    // Frame.
    val saddle = Vec3(0.0, 0.93, -0.12)
    val head = Vec3(0.0, 0.76, 0.50)
    limbs.add(Limb(BOTTOM_BRACKET, saddle, 0.03, frame))
    limbs.add(Limb(BOTTOM_BRACKET, head, 0.035, frame))
    limbs.add(Limb(saddle, head + Vec3(0.0, 0.03, -0.02), 0.03, frame))
    limbs.add(Limb(BOTTOM_BRACKET, rearAxle, 0.025, frame))
    limbs.add(Limb(saddle, rearAxle, 0.025, frame))
    limbs.add(Limb(head, frontAxle, 0.03, frame))

    // Rider.
    val hipCentre = Vec3(0.0, 0.97, -0.10)
    val shoulderCentre = Vec3(0.0, 1.20, 0.26)
    limbs.add(Limb(hipCentre + Vec3(-hipHalf, 0.0, 0.0), hipCentre + Vec3(hipHalf, 0.0, 0.0), 0.13, shorts))
    limbs.add(Limb(hipCentre, shoulderCentre, if (female) 0.19 else 0.19, jersey, torsoWidth + 0.04))
    limbs.add(Limb(shoulderCentre + Vec3(-shoulderHalf, 0.0, 0.0), shoulderCentre + Vec3(shoulderHalf, 0.0, 0.0), 0.10, jersey))
    val headCentre = shoulderCentre + Vec3(0.0, 0.07, 0.12)
    limbs.add(Limb(headCentre, headCentre + Vec3(0.0, 0.0, 0.01), 0.17, skin))
    limbs.add(Limb(headCentre + Vec3(0.0, 0.045, -0.03), headCentre + Vec3(0.0, 0.05, 0.03), 0.215, if (female) CyclistColors.helmetFemale else CyclistColors.helmetMale)) // helmet
    if (female) {
        // Ponytail, swinging a little with the pedal stroke.
        val sway = sin(crankRad) * 0.03
        limbs.add(Limb(headCentre + Vec3(0.0, 0.0, -0.08), headCentre + Vec3(sway, -0.10, -0.20), 0.05, hair))
    }

    for (side in doubleArrayOf(-1.0, 1.0)) {
        val shoulder = shoulderCentre + Vec3(side * shoulderHalf, 0.0, 0.0)
        val hand = Vec3(side * 0.20, 0.80, 0.50)
        val elbow = Vec3(side * (shoulderHalf + 0.05), 1.00, 0.30)
        limbs.add(Limb(shoulder, elbow, 0.09, jersey, 0.07))
        limbs.add(Limb(elbow, hand, 0.065, skin, 0.045))

        val hip = hipCentre + Vec3(side * hipHalf, 0.0, 0.0)
        // The right leg's crank leads by half a turn.
        val pedal = pedalPosition(if (side > 0) crankRad else crankRad + PI, side)
        val foot = pedal + Vec3(0.0, 0.03, 0.0)
        val knee = kneePosition(hip, foot)
        limbs.add(Limb(hip, knee, 0.15, shorts, 0.10))
        limbs.add(Limb(knee, foot, 0.10, skin, 0.055))
        limbs.add(Limb(pedal + Vec3(0.0, 0.02, -0.04), pedal + Vec3(0.0, 0.02, 0.10), 0.07, shorts)) // shoe
        limbs.add(Limb(BOTTOM_BRACKET + Vec3(side * 0.06, 0.0, 0.0), pedal, 0.025, frame)) // crank
    }

    // Handlebar.
    limbs.add(Limb(Vec3(-0.20, 0.80, 0.50), Vec3(0.20, 0.80, 0.50), 0.025, frame))
    limbs.add(Limb(head + Vec3(0.0, 0.03, 0.0), Vec3(0.0, 0.80, 0.50), 0.03, frame))
    return limbs
}

/** Pinhole camera behind and above the rider; returns screen offset and the pixels per metre at that depth. */
class RiderCamera(private val focalPx: Float, private val distanceM: Double = 3.4, pitchDeg: Double = 30.0) {
    private val pitch = Math.toRadians(pitchDeg)
    private val target = Vec3(0.0, 0.55, 0.0)

    data class Projected(val x: Float, val y: Float, val depth: Double, val pxPerM: Float)

    fun project(p: Vec3): Projected {
        val q = p - target
        val up = q.y * cos(pitch) + q.z * sin(pitch)
        val depth = distanceM + q.z * cos(pitch) - q.y * sin(pitch)
        val k = (focalPx / depth).toFloat()
        return Projected((q.x * k).toFloat(), (-up * k).toFloat(), depth, k)
    }
}

/**
 * Pedals at [cadenceRpm] while [running]. [anchorY] is the fraction of the height where the
 * rider touches the ground (the session camera pins the rider there); [heightFraction] the size
 * of a 1.5 m tall figure relative to the view height.
 */
@Composable
fun Cyclist3D(
    cadenceRpm: Int?,
    running: Boolean,
    female: Boolean,
    modifier: Modifier = Modifier,
    anchorY: Float = 0.66f,
    anchor: (() -> Offset?)? = null,
    heightFraction: Float = 0.15f,
) {
    var crank by remember { mutableStateOf(0.0) }
    val rpm = if (running) (cadenceRpm ?: 0).toFloat() else 0f
    LaunchedEffect(rpm) {
        if (rpm <= 0f) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) crank = (crank + (now - last) / 1e9 * rpm / 60.0 * 2 * PI) % (2 * PI)
                last = now
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val camera = RiderCamera(focalPx = size.height * heightFraction / 1.5f * 3.4f)
            val origin = anchor?.invoke() ?: Offset(size.width / 2f, size.height * anchorY)
            val ground = camera.project(Vec3(0.0, 0.0, 0.0))
            // Contact shadow under the bike.
            drawOval(
                CyclistColors.shadow,
                topLeft = Offset(origin.x - ground.pxPerM * 0.35f, origin.y - ground.pxPerM * 0.9f * 0.25f),
                size = Size(ground.pxPerM * 0.7f, ground.pxPerM * 1.8f * 0.25f),
            )
            cyclistLimbs(crank, female)
                .map { limb -> Triple(limb, camera.project(limb.a), camera.project(limb.b)) }
                .sortedByDescending { (_, a, b) -> a.depth + b.depth } // far first
                .forEach { (limb, a, b) ->
                    val pa = Offset(origin.x + a.x, origin.y + a.y - ground.y)
                    val pb = Offset(origin.x + b.x, origin.y + b.y - ground.y)
                    drawShadedLimb(pa, (limb.widthM * a.pxPerM).toFloat(), pb, (limb.widthEndM * b.pxPerM).toFloat(), limb.color)
                }
        }
    }
}


private fun shade(c: Color, k: Float) =
    Color((c.red * k).coerceIn(0f, 1f), (c.green * k).coerceIn(0f, 1f), (c.blue * k).coerceIn(0f, 1f), c.alpha)

/**
 * A tapered capsule with a dark rim and a lighter stripe on the lit side (light from the upper
 * left), which is what makes flat strokes read as rounded volumes.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShadedLimb(
    a: Offset, wa: Float, b: Offset, wb: Float, color: Color,
) {
    val ra = (wa / 2f).coerceAtLeast(1f)
    val rb = (wb / 2f).coerceAtLeast(1f)
    fun capsule(extra: Float, c: Color, shift: Offset = Offset.Zero, scale: Float = 1f) {
        val pa = a + shift
        val pb = b + shift
        val r0 = ra * scale + extra
        val r1 = rb * scale + extra
        val dx = pb.x - pa.x
        val dy = pb.y - pa.y
        val len = sqrt(dx * dx + dy * dy)
        drawCircle(c, r0, pa)
        drawCircle(c, r1, pb)
        if (len > 0.5f) {
            val nx = -dy / len
            val ny = dx / len
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(pa.x + nx * r0, pa.y + ny * r0)
                lineTo(pb.x + nx * r1, pb.y + ny * r1)
                lineTo(pb.x - nx * r1, pb.y - ny * r1)
                lineTo(pa.x - nx * r0, pa.y - ny * r0)
                close()
            }
            drawPath(path, c)
        }
    }
    if (ra < 3.2f && rb < 3.2f) { // thin tubes (wheels, frame): a single stroke
        drawLine(color, a, b, strokeWidth = (ra + rb).coerceAtLeast(1.5f), cap = StrokeCap.Round)
        return
    }
    capsule(extra = 0.8f, c = shade(color, 0.55f))
    capsule(extra = 0f, c = color)
    capsule(extra = 0f, c = shade(color, 1.28f), shift = Offset(-ra * 0.28f, -ra * 0.28f), scale = 0.4f)
}
