package app.pouifte.domain.workout

import kotlin.math.roundToInt

enum class WorkoutStyle(val key: String, val label: String, val description: String) {
    ENDURANCE("endurance", "Endurance", "Un seul effort facile et régulier, à 65 % de la FTP et 85–95 rpm."),
    TEMPO("tempo", "Tempo", "Longs blocs soutenus à 90 % de la FTP et 85–95 rpm, coupés de courtes récupérations."),
    INTERVALS("intervals", "Fractionné", "30 s à fond (130 %) à 105–115 rpm puis 30 s tranquille, en séries de 8 minutes."),
    INTENSE("intense", "Intense", "Blocs de 3 min à 115 % de la FTP et 90–100 rpm avec 3 min de récupération."),
    RAMP("ramp", "Montée progressive", "La puissance monte en continu de 55 % à 105 % de la FTP, à 85–95 rpm."),
    PYRAMID("pyramid", "Pyramide", "Efforts de plus en plus longs puis de plus en plus courts, à 105 % et 90–100 rpm."),
    FTP_TEST(
        "ftp-test", "Test FTP",
        "Échauffement, puis 20 min à fond sur le plat (le trainer ne tient pas de cible, tu gères ton effort) : " +
            "FTP = 95 % de ta puissance moyenne.",
    ),
}

/**
 * The workouts offered: every [WorkoutStyle] at every [DURATIONS_MIN]. The total duration includes
 * the 5 min warm-up and the 5 min cool-down, except for the 15 min workouts which have neither.
 */
object WorkoutCatalog {
    val DURATIONS_MIN = listOf(15, 30, 45, 60, 90)
    private const val WARMUP_S = 300
    private const val COOLDOWN_S = 300

    /** Styles offered at every duration (the FTP test has its own fixed length). */
    val GRID_STYLES = WorkoutStyle.entries.filter { it != WorkoutStyle.FTP_TEST }

    fun all(): List<Workout> = DURATIONS_MIN.flatMap { m -> GRID_STYLES.map { build(it, m) } }

    fun byId(id: String): Workout? =
        if (id == FTP_TEST_ID) ftpTest() else all().firstOrNull { it.id == id }

    const val FTP_TEST_ID = "ftp-test"
    /** Length of the all-out effort whose average power gives the FTP (95 %). */
    const val FTP_TEST_EFFORT_S = 1200

    /**
     * 20 min FTP test: 10 min progressive warm-up, two 1 min openers, 5 min easy, then 20 min all-out
     * (free), 5 min cool-down. Warm-up targets need a known FTP; without one they are free too.
     */
    fun ftpTest(): Workout {
        val steps = listOf(
            WorkoutStep("Échauffement", StepKind.WARMUP, 600, 0.45, 0.75, cadence = 80..90),
            on("Ouverture 1", 60, 1.05, SPIN_CADENCE),
            off("Souple", 60),
            on("Ouverture 2", 60, 1.05, SPIN_CADENCE),
            off("Souple avant le test", 300, 0.50),
            WorkoutStep("Test 20 min : à fond, régulier", StepKind.WORK, FTP_TEST_EFFORT_S, 1.0, free = true),
            WorkoutStep("Retour au calme", StepKind.COOLDOWN, COOLDOWN_S, 0.60, 0.40),
        )
        return Workout(FTP_TEST_ID, WorkoutStyle.FTP_TEST, steps.sumOf { it.durationS } / 60, steps)
    }

    fun id(style: WorkoutStyle, totalMin: Int) = "${style.key}-$totalMin"

    fun build(style: WorkoutStyle, totalMin: Int): Workout {
        require(style != WorkoutStyle.FTP_TEST) { "use ftpTest()" }
        require(totalMin in DURATIONS_MIN) { "unsupported duration $totalMin" }
        val framed = totalMin > 15
        val workS = if (framed) totalMin * 60 - WARMUP_S - COOLDOWN_S else totalMin * 60
        val steps = ArrayList<WorkoutStep>()
        if (framed) steps.add(WorkoutStep("Échauffement", StepKind.WARMUP, WARMUP_S, 0.45, 0.70, cadence = 80..90))
        steps.addAll(work(style, workS))
        if (framed) steps.add(WorkoutStep("Retour au calme", StepKind.COOLDOWN, COOLDOWN_S, 0.60, 0.40))
        check(steps.sumOf { it.durationS } == totalMin * 60) { "$style $totalMin: ${steps.sumOf { it.durationS }} s" }
        return Workout(id(style, totalMin), style, totalMin, steps)
    }

    private fun on(label: String, s: Int, f: Double, cadence: IntRange? = null) =
        WorkoutStep(label, StepKind.WORK, s, f, cadence = cadence)
    private fun off(label: String, s: Int, f: Double = 0.55) = WorkoutStep(label, StepKind.RECOVERY, s, f)

    // Cadence asked in the work blocks, in rpm: the usual road ranges (Zwift-style prescriptions).
    private val STEADY_CADENCE = 85..95
    private val SPIN_CADENCE = 105..115
    private val HARD_CADENCE = 90..100

    private fun work(style: WorkoutStyle, workS: Int): List<WorkoutStep> = when (style) {
        WorkoutStyle.ENDURANCE -> listOf(on("Endurance", workS, 0.65, STEADY_CADENCE))
        WorkoutStyle.TEMPO -> tempo(workS)
        WorkoutStyle.INTERVALS -> intervals(workS)
        WorkoutStyle.INTENSE -> intense(workS)
        WorkoutStyle.RAMP -> listOf(WorkoutStep("Montée progressive", StepKind.WORK, workS, 0.55, 1.05, cadence = STEADY_CADENCE))
        WorkoutStyle.PYRAMID -> pyramid(workS)
        WorkoutStyle.FTP_TEST -> error("use ftpTest()")
    }

    /** Blocks of about 10 min at 90 % separated by 3 min of recovery; the time is shared evenly. */
    private fun tempo(workS: Int): List<WorkoutStep> {
        val recovery = 180
        val blocks = ((workS + recovery) / (600 + recovery)).coerceAtLeast(1)
        val workTotal = workS - recovery * (blocks - 1)
        val each = workTotal / blocks
        val steps = ArrayList<WorkoutStep>()
        for (b in 0 until blocks) {
            val s = if (b == blocks - 1) workTotal - each * (blocks - 1) else each
            steps.add(on("Tempo ${b + 1}/$blocks", s, 0.90, STEADY_CADENCE))
            if (b < blocks - 1) steps.add(off("Récupération", recovery))
        }
        return steps
    }

    /** 8 x (30 s at 130 % + 30 s at 50 %) sets, 3 min easy between sets, easy spin for what is left. */
    private fun intervals(workS: Int): List<WorkoutStep> {
        val steps = ArrayList<WorkoutStep>()
        var remaining = workS
        var set = 1
        while (remaining >= 60) {
            val cycles = minOf(8, remaining / 60)
            for (c in 1..cycles) {
                steps.add(on("Série $set · $c/$cycles à fond", 30, 1.30, SPIN_CADENCE))
                steps.add(off("Série $set · $c/$cycles souple", 30, 0.50))
            }
            remaining -= cycles * 60
            if (remaining >= 180 + 60) {
                steps.add(off("Récupération entre séries", 180))
                remaining -= 180
                set++
            } else {
                break
            }
        }
        if (remaining > 0) steps.add(off("Souple", remaining))
        return steps
    }

    /** 3 min at 115 % / 3 min at 50 % repeated; time left after the last effort is an easy spin. */
    private fun intense(workS: Int): List<WorkoutStep> {
        val steps = ArrayList<WorkoutStep>()
        var remaining = workS
        var n = 1
        while (remaining >= 180) {
            steps.add(on("Effort $n", 180, 1.15, HARD_CADENCE))
            remaining -= 180
            if (remaining >= 180 + 180) {
                steps.add(off("Récupération $n", 180, 0.50))
                remaining -= 180
                n++
            } else {
                break
            }
        }
        if (remaining > 0) steps.add(off("Souple", remaining, 0.50))
        return steps
    }

    /** 1-2-3-4-3-2-1 unit efforts at 105 %, each followed by a recovery of the same length. */
    private fun pyramid(workS: Int): List<WorkoutStep> {
        val units = listOf(1, 2, 3, 4, 3, 2, 1)
        val unit = workS / (2.0 * units.sum())
        val steps = ArrayList<WorkoutStep>()
        var used = 0
        for ((i, u) in units.withIndex()) {
            val s = (u * unit / 5).roundToInt() * 5
            steps.add(on("Effort ${i + 1}/${units.size}", s, 1.05, HARD_CADENCE))
            used += s
            if (i < units.size - 1) {
                steps.add(off("Récupération ${i + 1}", s))
                used += s
            }
        }
        // Rounding drift goes to the final effort, so the total is exact.
        val drift = workS - used
        if (drift != 0) {
            val lastOn = steps.last()
            steps[steps.lastIndex] = lastOn.copy(durationS = lastOn.durationS + drift)
        }
        return steps
    }
}
