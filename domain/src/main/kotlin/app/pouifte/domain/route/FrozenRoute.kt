package app.pouifte.domain.route

/**
 * A frozen (immutable) route: parallel arrays of latitudes, longitudes and elevations.
 * Consecutive duplicate points (zero-length segments) are allowed; heading lookup skips them.
 */
class FrozenRoute(lats: DoubleArray, lons: DoubleArray, elevations: DoubleArray) {

    init {
        require(lats.size == lons.size && lats.size == elevations.size) {
            "arrays must have the same size: ${lats.size}, ${lons.size}, ${elevations.size}"
        }
        require(lats.size >= 2) { "route needs at least 2 points, got ${lats.size}" }
    }

    private val lats: DoubleArray = lats.copyOf()
    private val lons: DoubleArray = lons.copyOf()
    private val elevations: DoubleArray = elevations.copyOf()

    val pointCount: Int = lats.size

    /** Cumulative distance from the start to each vertex; cumulative[0] = 0. */
    private val cumulative: DoubleArray = DoubleArray(lats.size)

    val lengthM: Double

    init {
        var sum = 0.0
        for (i in 1 until lats.size) {
            sum += distanceM(GeoPoint(lats[i - 1], lons[i - 1]), GeoPoint(lats[i], lons[i]))
            cumulative[i] = sum
        }
        lengthM = sum
    }

    /** Distance from the start to vertex [index]. */
    fun cumulativeDistanceM(index: Int): Double {
        require(index in 0 until pointCount) { "index $index out of [0, $pointCount)" }
        return cumulative[index]
    }

    // Internal vertex access for the codec (kept out of the public surface).
    internal fun latitudeAt(index: Int): Double = lats[index]
    internal fun longitudeAt(index: Int): Double = lons[index]
    internal fun elevationAt(index: Int): Double = elevations[index]

    /** Binary search for the segment containing [dM]; returns the vertex index i with cumulative[i] <= dM. */
    private fun segmentIndexFor(dM: Double): Int {
        val clamped = dM.coerceIn(0.0, lengthM)
        var lo = 0
        var hi = pointCount - 1
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (cumulative[mid] <= clamped) lo = mid else hi = mid
        }
        return lo
    }

    /** Linear interpolation between vertices; [dM] is clamped to [0, lengthM]. */
    fun positionAt(dM: Double): GeoPoint {
        val i = segmentIndexFor(dM)
        val d = dM.coerceIn(0.0, lengthM)
        val segLen = cumulative[i + 1] - cumulative[i]
        if (segLen <= 0.0) return GeoPoint(lats[i], lons[i])
        val t = (d - cumulative[i]) / segLen
        return GeoPoint(
            lat = lats[i] + t * (lats[i + 1] - lats[i]),
            lon = lons[i] + t * (lons[i + 1] - lons[i])
        )
    }

    /** Bearing of the segment containing [dM]. Zero-length segments are skipped; past the last
     *  non-zero segment (i.e. at the very end of the route) the last non-zero segment is used. */
    fun headingAt(dM: Double): Double {
        var i = segmentIndexFor(dM)
        while (i > 0 && cumulative[i + 1] - cumulative[i] <= 0.0) i--
        // i == 0 with a zero-length first segment: use the next non-zero segment instead.
        var j = i
        while (j < pointCount - 1 && cumulative[j + 1] - cumulative[j] <= 0.0) j++
        return bearingDeg(GeoPoint(lats[j], lons[j]), GeoPoint(lats[j + 1], lons[j + 1]))
    }

    /** Raw elevation linearly interpolated at [dM] (clamped to [0, lengthM]). */
    fun rawElevationAt(dM: Double): Double {
        val i = segmentIndexFor(dM)
        val d = dM.coerceIn(0.0, lengthM)
        val segLen = cumulative[i + 1] - cumulative[i]
        if (segLen <= 0.0) return elevations[i]
        val t = (d - cumulative[i]) / segLen
        return elevations[i] + t * (elevations[i + 1] - elevations[i])
    }

    /** Elevation profile resampled every [PROFILE_STEP_M] metres from 0 to [lengthM],
     *  with a final sample exactly at [lengthM] when the length is not a multiple of the step. */
    val profile: ElevationProfile by lazy {
        val n = (lengthM / PROFILE_STEP_M).toInt() + 1
        val samples = ArrayList<Double>(n + 1)
        for (k in 0 until n) samples.add(rawElevationAt(k * PROFILE_STEP_M))
        val lastCovered = (n - 1) * PROFILE_STEP_M
        if (lengthM - lastCovered > 1e-9) samples.add(rawElevationAt(lengthM))
        ElevationProfile(PROFILE_STEP_M, samples.toDoubleArray())
    }

    companion object {
        /** Spacing of the resampled elevation profile, in metres. */
        const val PROFILE_STEP_M = 50.0
    }
}
