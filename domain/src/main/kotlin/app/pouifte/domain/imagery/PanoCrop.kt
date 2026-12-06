package app.pouifte.domain.imagery

/**
 * Horizontal crop window of an equirectangular 360° panorama, as fractions of
 * the image width, plus the vertical band to keep. [startX] is in [0, 1) and
 * the window may wrap around the right edge ([startX] + [widthX] > 1).
 */
data class PanoCrop(
    val startX: Double,
    val widthX: Double,
    val startY: Double = 0.25,
    val heightY: Double = 0.5,
)

/**
 * Crop window of an equirectangular panorama that shows the view along
 * [headingDeg] with a horizontal field of view [fovDeg].
 *
 * Mapillary convention (not documented; checked by the supervisor on 3 real panoramas, 2026-12-06:
 * the car's front is at the image centre and matches the computed compass angle): the compass angle
 * is the direction of the image centre, so the left edge looks at (cameraDeg − 180°) and the centre column
 * at cameraDeg. [startY]/[heightY] keep the middle horizon band (the bottom
 * half often shows the car roof).
 */
fun panoForwardCrop(cameraDeg: Double, headingDeg: Double, fovDeg: Double = 90.0): PanoCrop {
    val widthX = fovDeg / 360.0
    // Fraction of the width whose centre looks at headingDeg: 0.5 = cameraDeg.
    val centreX = ((headingDeg - cameraDeg + 180.0) % 360.0 + 360.0) % 360.0 / 360.0
    val startX = ((centreX - widthX / 2.0) % 1.0 + 1.0) % 1.0
    return PanoCrop(startX, widthX)
}
