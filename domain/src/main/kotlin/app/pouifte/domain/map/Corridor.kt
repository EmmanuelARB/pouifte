package app.pouifte.domain.map

import java.util.ArrayDeque
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Turns a route polyline into a corridor: a band of [corridorPolygons]' widthM metres on each
 * side of the route, emitted as rectangles accepted by [coverTiles] (one closed
 * counter-clockwise ring per polygon, ring 0 = outer).
 *
 * Port of spikes/02-pmtiles/corridor.py (validated against go-pmtiles, 8642 tiles for the
 * reference cycling route at width 5 km, tolerance 300 m, zoom 14).
 */

/** Mean Earth radius in metres (same constant as the Python reference). */
private const val EARTH_RADIUS_M = 6_371_008.8

/** Equirectangular projection around (lon0, lat0): metres east ([toLocalX]) and north ([toLocalY]). */
private fun toLocalX(lon: Double, lon0: Double, lat0: Double): Double =
    Math.toRadians(lon - lon0) * EARTH_RADIUS_M * cos(Math.toRadians(lat0))

private fun toLocalY(lat: Double, lat0: Double): Double = Math.toRadians(lat - lat0) * EARTH_RADIUS_M

/** Inverse projection; [lat0] must match the one used by [toLocalX]/[toLocalY]. */
private fun toLonLat(x: Double, y: Double, lon0: Double, lat0: Double): LonLat =
    LonLat(
        lon = lon0 + Math.toDegrees(x / (EARTH_RADIUS_M * cos(Math.toRadians(lat0)))),
        lat = lat0 + Math.toDegrees(y / EARTH_RADIUS_M),
    )

/** Distance from P to segment AB in a local flat projection (metres). */
private fun pointSegmentDistanceM(ax: Double, ay: Double, bx: Double, by: Double, px: Double, py: Double): Double {
    val dx = bx - ax
    val dy = by - ay
    val lengthSq = dx * dx + dy * dy
    if (lengthSq == 0.0) return hypot(px - ax, py - ay)
    var t = ((px - ax) * dx + (py - ay) * dy) / lengthSq
    t = t.coerceIn(0.0, 1.0)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}

/**
 * Douglas-Peucker in a local equirectangular projection (R = 6_371_008.8, lat0 = latitude of the
 * tested chord's midpoint); iterative, with an explicit stack so long routes do not recurse.
 * Returns kept indices in increasing order, always including first and last.
 */
fun simplify(points: List<LonLat>, toleranceM: Double): List<Int> {
    val n = points.size
    if (n <= 2) return List(n) { it }
    val keep = BooleanArray(n)
    keep[0] = true
    keep[n - 1] = true
    val stack = ArrayDeque<Pair<Int, Int>>()
    stack.addLast(0 to (n - 1))
    while (stack.isNotEmpty()) {
        val (i, j) = stack.removeLast()
        if (j <= i + 1) continue
        val a = points[i]
        val b = points[j]
        // Projection reference: longitude of the chord start, latitude of the chord midpoint.
        val lon0 = a.lon
        val lat0 = (a.lat + b.lat) / 2.0
        val ax = toLocalX(a.lon, lon0, lat0)
        val ay = toLocalY(a.lat, lat0)
        val bx = toLocalX(b.lon, lon0, lat0)
        val by = toLocalY(b.lat, lat0)
        var maxDist = -1.0
        var maxIndex = -1
        for (k in i + 1 until j) {
            val p = points[k]
            val dist = pointSegmentDistanceM(ax, ay, bx, by, toLocalX(p.lon, lon0, lat0), toLocalY(p.lat, lat0))
            if (dist > maxDist) {
                maxDist = dist
                maxIndex = k
            }
        }
        if (maxDist > toleranceM) {
            keep[maxIndex] = true
            stack.addLast(i to maxIndex)
            stack.addLast(maxIndex to j)
        }
    }
    return (0 until n).filter { keep[it] }
}

/** Coordinates rounded to 6 decimals, as in the Python reference. */
private fun round6(v: Double): Double = Math.round(v * 1e6) / 1e6

/**
 * One counter-clockwise closed rectangle per simplified segment, extended [widthM] on each side
 * and beyond both ends. Zero-length simplified segments (duplicate points) are skipped.
 * If no rectangle can be built (e.g. a single-point route, or a route whose points are all
 * identical), one square of side 2·[widthM] centred on the first point is returned instead.
 * Output format accepted by [coverTiles]: polygons = list of rings, ring 0 = outer.
 */
fun corridorPolygons(
    points: List<LonLat>,
    widthM: Double = 5_000.0,
    toleranceM: Double = 300.0,
): List<List<List<LonLat>>> {
    val polygons = ArrayList<List<List<LonLat>>>()
    if (points.isEmpty()) return polygons
    val simplified = simplify(points, toleranceM)
    for (k in 0 until simplified.size - 1) {
        val a = points[simplified[k]]
        val b = points[simplified[k + 1]]
        val lon0 = (a.lon + b.lon) / 2.0
        val lat0 = (a.lat + b.lat) / 2.0
        val ax = toLocalX(a.lon, lon0, lat0)
        val ay = toLocalY(a.lat, lat0)
        val bx = toLocalX(b.lon, lon0, lat0)
        val by = toLocalY(b.lat, lat0)
        val dx = bx - ax
        val dy = by - ay
        val length = hypot(dx, dy)
        if (length == 0.0) continue // zero-length segment: skip rather than divide by zero
        val ux = dx / length
        val uy = dy / length
        val nx = -uy // left-hand normal
        val ny = ux
        val sx = ax - ux * widthM // start pushed backwards
        val sy = ay - uy * widthM
        val ex = bx + ux * widthM // end pushed forwards
        val ey = by + uy * widthM
        // Counter-clockwise in the local projection: right side, end, left side, start.
        val ring = listOf(
            toLonLat(sx - nx * widthM, sy - ny * widthM, lon0, lat0),
            toLonLat(ex - nx * widthM, ey - ny * widthM, lon0, lat0),
            toLonLat(ex + nx * widthM, ey + ny * widthM, lon0, lat0),
            toLonLat(sx + nx * widthM, sy + ny * widthM, lon0, lat0),
        ).map { LonLat(round6(it.lon), round6(it.lat)) }
            .toMutableList()
        ring.add(ring[0]) // closed ring (first point repeated last)
        polygons.add(listOf(ring))
    }
    if (polygons.isEmpty()) {
        // No usable segment (single point, or all points identical): one square of side 2·widthM.
        val p = points.first()
        val ring = listOf(
            toLonLat(-widthM, -widthM, p.lon, p.lat),
            toLonLat(widthM, -widthM, p.lon, p.lat),
            toLonLat(widthM, widthM, p.lon, p.lat),
            toLonLat(-widthM, widthM, p.lon, p.lat),
        ).map { LonLat(round6(it.lon), round6(it.lat)) }
            .toMutableList()
        ring.add(ring[0])
        polygons.add(listOf(ring))
    }
    return polygons
}
