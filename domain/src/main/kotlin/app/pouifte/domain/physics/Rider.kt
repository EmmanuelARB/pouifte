package app.pouifte.domain.physics

/** The rider, with physical validation limits. */
data class Rider(val massKg: Double, val heightM: Double) {
    init {
        require(massKg in 20.0..250.0) { "rider mass must be in 20..250 kg, was $massKg" }
        require(heightM in 1.0..2.3) { "rider height must be in 1.0..2.3 m, was $heightM" }
    }
}

/** The bike. */
data class Bike(val massKg: Double = 10.0) {
    init {
        require(massKg in 3.0..40.0) { "bike mass must be in 3..40 kg, was $massKg" }
    }
}

/** Riding position, each with its drag coefficient Cd (dimensionless). */
enum class Position(val dragCoefficient: Double) {
    /**
     * Secondary sources only (airhub 2017, velosplit); typical road CdA 0.32-0.40 m².
     */
    HOODS(1.0),

    /**
     * Kyle, Cycling Science 1991, mean of 8 riders in a wind tunnel (cited by Coggan 2011).
     */
    AERO(0.7),
}

object PhysicsConstants {
    /** m/s², standard gravity. */
    const val GRAVITY = 9.80665

    /** kg/m³, ISA sea level 15 °C; altitude ignored on purpose. */
    const val AIR_DENSITY = 1.225

    /** Crr, good road tyres on asphalt (also the FTMS default). */
    const val ROLLING_RESISTANCE = 0.004
}
