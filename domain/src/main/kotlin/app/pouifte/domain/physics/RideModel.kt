package app.pouifte.domain.physics

import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

/**
 * Steady-state ride physics for one rider/bike/position combination.
 * The power is the one reported by the trainer (measured at the hub, after the chain):
 * no drivetrain loss is applied.
 */
class RideModel(rider: Rider, bike: Bike, position: Position = Position.HOODS) {
    /** Rider + bike mass in kg. */
    val totalMassKg: Double = rider.massKg + bike.massKg

    /** Drag area CdA in m². */
    val cdaM2: Double = dragAreaM2(rider, position)

    /**
     * Resistive force (N) at speed v (m/s) on a grade in % (rise/run*100):
     * m·g·(Crr·cosθ + sinθ) + ½·ρ·CdA·v², θ = atan(grade/100).
     * No wind, no drafting.
     */
    fun resistiveForceN(speedMps: Double, gradePercent: Double): Double {
        val theta = atan(gradePercent / 100.0)
        return totalMassKg * PhysicsConstants.GRAVITY *
            (PhysicsConstants.ROLLING_RESISTANCE * cos(theta) + sin(theta)) +
            0.5 * PhysicsConstants.AIR_DENSITY * cdaM2 * speedMps * speedMps
    }

    /** Power (W) needed to hold speed v steadily: v · resistiveForceN. */
    fun steadyPowerW(speedMps: Double, gradePercent: Double): Double =
        speedMps * resistiveForceN(speedMps, gradePercent)

    /**
     * Steady speed (m/s) for a given power (W, >= 0) and grade: the root v >= 0 of
     * steadyPowerW(v) = power, found by bisection on [0, 40] m/s to 1e-6.
     * If even v = 0 needs more than `power` (steep climb, power too low) -> 0.0.
     * Downhill with power 0 -> coasting speed (positive root).
     */
    fun steadySpeedMps(powerW: Double, gradePercent: Double): Double {
        require(powerW >= 0.0) { "power must be >= 0 W, was $powerW" }
        // Gravity component of the resistive force at v = 0: negative means the slope is
        // propulsive (steeper downhill than the rolling resistance). With power 0 on a
        // non-propulsive slope the only root is v = 0 (the bisection floor would return a
        // tiny positive value instead of the exact 0.0).
        val theta = atan(gradePercent / 100.0)
        val gravityForceN = totalMassKg * PhysicsConstants.GRAVITY *
            (PhysicsConstants.ROLLING_RESISTANCE * cos(theta) + sin(theta))
        if (powerW == 0.0 && gravityForceN >= 0.0) return 0.0
        var lo = 0.0
        var hi = 40.0
        while (hi - lo > 1e-6) {
            val mid = (lo + hi) / 2.0
            if (steadyPowerW(mid, gradePercent) < powerW) lo = mid else hi = mid
        }
        return (lo + hi) / 2.0
    }
}
