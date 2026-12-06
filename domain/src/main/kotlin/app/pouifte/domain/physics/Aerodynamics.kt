package app.pouifte.domain.physics

import kotlin.math.pow

/**
 * Frontal area of the rider.
 * Bassett et al., Med Sci Sports Exerc 1999;31:1665-1676:
 * A = 0.0293·H^0.725·M^0.425 + 0.0604 (H in m, M in kg).
 */
fun frontalAreaM2(rider: Rider): Double =
    0.0293 * rider.heightM.pow(0.725) * rider.massKg.pow(0.425) + 0.0604

/** Drag area CdA in m² = position.dragCoefficient * frontalAreaM2. */
fun dragAreaM2(rider: Rider, position: Position = Position.HOODS): Double =
    position.dragCoefficient * frontalAreaM2(rider)
