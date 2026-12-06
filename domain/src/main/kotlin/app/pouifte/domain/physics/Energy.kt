package app.pouifte.domain.physics

object Energy {
    /** Gross metabolic efficiency of cycling, as used by bicycle computers. */
    const val GROSS_EFFICIENCY = 0.24

    /**
     * kcal burnt for [workKj] kilojoules of mechanical work: workKj / GROSS_EFFICIENCY / 4.184.
     * The result is ≈ workKj, because 0.24 × 4.184 ≈ 1.004 — the well-known "1 kJ ≈ 1 kcal" of
     * bicycle computers. Negative input -> 0.
     */
    fun kcalFromWorkKj(workKj: Double): Double {
        if (workKj <= 0.0) return 0.0
        return workKj / GROSS_EFFICIENCY / 4.184
    }
}
