package app.pouifte.domain.route

/**
 * Elevation profile resampled at a fixed step along the route. Point-to-point grades from noisy
 * SRTM data are meaningless, so [gradeAt] averages over a 200 m window.
 */
class ElevationProfile(val stepM: Double, val elevationsM: DoubleArray) {

    init {
        require(stepM > 0.0) { "stepM must be positive" }
        require(elevationsM.size >= 2) { "profile needs at least 2 samples" }
    }

    private val elevations: DoubleArray = elevationsM.copyOf()

    val lengthM: Double = stepM * (elevationsM.size - 1)

    /** Linear interpolation in the resampled profile; [dM] clamped to [0, lengthM]. */
    fun elevationAt(dM: Double): Double {
        val d = dM.coerceIn(0.0, lengthM)
        val x = d / stepM
        val i = Math.min(x.toInt(), elevations.size - 2)
        val t = x - i
        return elevations[i] + t * (elevations[i + 1] - elevations[i])
    }

    /**
     * Grade in % over a [GRADE_WINDOW_M] window centred on [dM]: 100 * (ele(d+100) - ele(d-100)) / 200.
     * The window is shifted (not shrunk) to stay inside [0, lengthM]; for profiles shorter than the
     * window the whole profile is used.
     */
    fun gradeAt(dM: Double): Double {
        val half = GRADE_WINDOW_M / 2
        var lo = dM - half
        var hi = dM + half
        if (lengthM < GRADE_WINDOW_M) {
            lo = 0.0
            hi = lengthM
        } else {
            if (lo < 0.0) { hi -= lo; lo = 0.0 }
            if (hi > lengthM) { lo -= hi - lengthM; hi = lengthM }
        }
        val rise = elevationAt(hi) - elevationAt(lo)
        return 100.0 * rise / (hi - lo)
    }

    /** Total ascent in metres, sum of positive sample-to-sample differences. */
    val ascentM: Double

    /** Total descent in metres, sum of negative sample-to-sample differences. */
    val descentM: Double

    init {
        var up = 0.0
        var down = 0.0
        for (i in 1 until elevations.size) {
            val delta = elevations[i] - elevations[i - 1]
            if (delta > 0) up += delta else down -= delta
        }
        ascentM = up
        descentM = down
    }

    companion object {
        /** Length of the averaging window for [gradeAt], in metres. */
        const val GRADE_WINDOW_M = 200.0
    }
}
