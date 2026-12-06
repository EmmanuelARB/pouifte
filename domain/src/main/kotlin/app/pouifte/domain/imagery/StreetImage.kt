package app.pouifte.domain.imagery

import app.pouifte.domain.route.GeoPoint
import app.pouifte.domain.route.distanceM

/**
 * One image from a Mapillary radius-search answer, already parsed from JSON.
 * Nullables mirror absent Mapillary fields: [capturedAtMs] (epoch ms),
 * [compassDeg] (original compass_angle), [computedCompassDeg]
 * (computed_compass_angle, Mapillary's own direction estimate), [qualityScore].
 * [isPano] marks a 360 panorama; [lat]/[lon] come from computed_geometry when
 * available (same fallback the reference script applies).
 */
data class StreetImage(
    val id: String,
    val capturedAtMs: Long?,
    val compassDeg: Double?,
    val computedCompassDeg: Double?,
    val isPano: Boolean,
    val qualityScore: Double?,
    val lat: Double,
    val lon: Double,
)

enum class ImageKind { FORWARD, PANO, WRONG_DIRECTION }

/** The image chosen for a rider looking along a heading, and how far it is from the sample. */
data class ImageChoice(val image: StreetImage, val kind: ImageKind, val distanceM: Double)

/** Smallest absolute difference between two bearings, in [0, 180]. */
fun angleDiffDeg(a: Double, b: Double): Double {
    val d = ((a - b + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
    return Math.abs(d)
}

/**
 * Pick the best image for a rider looking along [headingDeg] from [sample].
 *
 * Same preference as the validated spikes/03-imagery/coverage.py classify:
 * non-pano images whose camera bearing ([computedCompassDeg], else [compassDeg])
 * is within 45° of the heading are FORWARD; else any pano is PANO (a 360 image
 * can face any direction); else any remaining image is WRONG_DIRECTION.
 * Within a group: highest quality (missing counts as 0), then nearest to
 * [sample], then newest (missing captured_at counts as 0). Null when empty.
 */
fun chooseImage(candidates: List<StreetImage>, headingDeg: Double, sample: GeoPoint): ImageChoice? {
    if (candidates.isEmpty()) return null

    val forward = ArrayList<StreetImage>()
    val panos = ArrayList<StreetImage>()
    val wrongDirection = ArrayList<StreetImage>()
    for (img in candidates) {
        val cameraBearing = img.computedCompassDeg ?: img.compassDeg
        when {
            img.isPano -> panos.add(img)
            cameraBearing != null && angleDiffDeg(cameraBearing, headingDeg) <= 45.0 -> forward.add(img)
            else -> wrongDirection.add(img)
        }
    }

    val kind: ImageKind
    val group: List<StreetImage>
    when {
        forward.isNotEmpty() -> {
            kind = ImageKind.FORWARD
            group = forward
        }
        panos.isNotEmpty() -> {
            kind = ImageKind.PANO
            group = panos
        }
        else -> {
            kind = ImageKind.WRONG_DIRECTION
            group = wrongDirection
        }
    }

    // coverage.py _pick: quality desc, then distance asc, then captured_at desc.
    val best = group.minWithOrNull(
        compareBy(
            { -(it.qualityScore ?: 0.0) },
            { distanceM(sample, GeoPoint(it.lat, it.lon)) },
            { -(it.capturedAtMs ?: 0L) },
        )
    )!!
    return ImageChoice(best, kind, distanceM(sample, GeoPoint(best.lat, best.lon)))
}
