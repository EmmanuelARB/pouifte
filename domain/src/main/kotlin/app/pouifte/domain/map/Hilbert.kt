package app.pouifte.domain.map

/**
 * TileId <-> (z, x, y) conversion over the cumulative Hilbert curve used by
 * PMTiles: tileId = (sum of 4^k for k < z) + hilbertIndex(z, x, y), where the
 * index walks the standard Hilbert curve on a 2^z x 2^z grid. Supports
 * z up to 26 using Long arithmetic throughout.
 */

private fun bitsForZoom(z: Int): Long = ((1L shl (2 * z)) - 1) / 3 // sum of 4^k for k < z

fun zxyToTileId(z: Int, x: Int, y: Int): Long {
    require(z in 0..26) { "zoom level $z out of supported range 0..26" }
    val side = 1L shl z
    require(x in 0 until side) { "x=$x out of range for zoom $z" }
    require(y in 0 until side) { "y=$y out of range for zoom $z" }
    if (z == 0) return 0

    var d = 0L
    var sx = side / 2
    var cx = x.toLong()
    var cy = y.toLong()
    while (sx > 0) {
        val rx = if (cx and sx.toLong() > 0) 1L else 0L
        val ry = if (cy and sx.toLong() > 0) 1L else 0L
        d += sx * sx * ((3L * rx) xor ry)
        // rotate the quadrant
        if (ry == 0L) {
            if (rx == 1L) {
                cx = sx - 1 - cx
                cy = sx - 1 - cy
            }
            val t = cx
            cx = cy
            cy = t
        }
        sx = sx shr 1
    }
    return bitsForZoom(z) + d
}

fun tileIdToZxy(tileId: Long): Triple<Int, Int, Int> {
    require(tileId >= 0) { "negative tileId $tileId" }
    require(tileId <= bitsForZoom(27)) { "tileId $tileId out of supported range (max zoom 26)" }
    var z = 0
    var base = 0L
    while (tileId >= base + (1L shl (2 * z))) {
        base += 1L shl (2 * z)
        z++
    }
    val d = tileId - base
    if (z == 0) return Triple(0, 0, 0)

    var cx = 0L
    var cy = 0L
    var t = d
    var s = 1L
    while (s < (1L shl z)) {
        val rx = (t / 2).toInt() and 1
        val ry = (t xor rx.toLong()).toInt() and 1
        // inverse rotate the quadrant
        if (ry == 0) {
            if (rx == 1) {
                cx = s - 1 - cx
                cy = s - 1 - cy
            }
            val tmp = cx
            cx = cy
            cy = tmp
        }
        cx += s * rx
        cy += s * ry
        t /= 4
        s *= 2
    }
    return Triple(z, cx.toInt(), cy.toInt())
}
