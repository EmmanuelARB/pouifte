package app.pouifte.domain.physics

import kotlin.math.sqrt

/**
 * Speed integrator with inertia, one instance per session. Energy form, stable at low speed:
 * E = E + (P − v·F(v, grad))·dt; E clamped to >= 0 (no rolling backwards); v = sqrt(2E/m).
 * Sub-steps: if dt > 0.25 s, split it into sub-steps of at most 0.25 s.
 *
 * Rest-on-a-propulsive-slope special case: at v = 0 the term v·F is 0 regardless of F, so the
 * plain energy step would leave the rider at rest forever on a propulsive slope (F(0, grad) < 0,
 * e.g. a downhill steeper than the rolling resistance). That is an artifact of evaluating the
 * power at the sub-step's initial speed, not of the physics: on such a slope the rider
 * accelerates at a = −F(0, grad)/m from rest. When v = 0 at the start of a sub-step and
 * F(0, grad) < 0 (any P), the sub-step therefore uses the exact work–energy over that sub-step:
 * E1 = P·dt − F(0, grad)·d with d = ½·a·dt², a = −F(0, grad)/m (gravity work −F(0, grad)·d > 0).
 * With P = 0 this reduces to v1 = a·dt, identical to the trapezoid distance ½·v1·dt.
 */
class SpeedIntegrator(private val model: RideModel, initialSpeedMps: Double = 0.0) {
    private companion object {
        /** Maximum sub-step duration in seconds. */
        const val MAX_SUB_STEP_S = 0.25
    }

    var speedMps: Double = initialSpeedMps
        private set

    /**
     * Advances by dtS seconds with constant power and grad; returns the distance travelled
     * in metres during this step (trapezoid of speeds per sub-step).
     */
    fun step(powerW: Double, gradPercent: Double, dtS: Double): Double {
        require(dtS >= 0.0) { "dt must be >= 0 s, was $dtS" }
        var distance = 0.0
        var remaining = dtS
        while (remaining > 0.0) {
            val dt = minOf(remaining, MAX_SUB_STEP_S)
            remaining -= dt
            val v0 = speedMps
            val e0 = 0.5 * model.totalMassKg * v0 * v0
            val e1: Double
            val v1: Double
            val f0 = model.resistiveForceN(0.0, gradPercent)
            if (v0 == 0.0 && f0 < 0.0) {
                // Rest on a propulsive slope: exact work–energy over the sub-step (see class KDoc).
                val a = -f0 / model.totalMassKg
                val d = 0.5 * a * dt * dt
                e1 = powerW * dt - f0 * d
                v1 = sqrt(2.0 * e1 / model.totalMassKg)
            } else {
                e1 = maxOf(0.0, e0 + (powerW - v0 * model.resistiveForceN(v0, gradPercent)) * dt)
                v1 = sqrt(2.0 * e1 / model.totalMassKg)
            }
            speedMps = v1
            distance += (v0 + v1) / 2.0 * dt
        }
        return distance
    }
}
