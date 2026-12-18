package app.pouifte.domain.workout

import app.pouifte.domain.i18n.Lang
import kotlin.math.roundToInt

enum class WorkoutStyle(val key: String) {
    ENDURANCE("endurance"),
    TEMPO("tempo"),
    INTERVALS("intervals"),
    INTENSE("intense"),
    RAMP("ramp"),
    PYRAMID("pyramid"),
    FTP_TEST("ftp-test");

    /** Short name of the style, in [lang]. */
    fun label(lang: Lang): String = when (lang) {
        Lang.FR -> when (this) {
            ENDURANCE -> "Endurance"
            TEMPO -> "Tempo"
            INTERVALS -> "Fractionné"
            INTENSE -> "Intense"
            RAMP -> "Montée progressive"
            PYRAMID -> "Pyramide"
            FTP_TEST -> "Test FTP"
        }
        Lang.EN -> when (this) {
            ENDURANCE -> "Endurance"
            TEMPO -> "Tempo"
            INTERVALS -> "Intervals"
            INTENSE -> "Intense"
            RAMP -> "Progressive ramp"
            PYRAMID -> "Pyramid"
            FTP_TEST -> "FTP test"
        }
        Lang.ES -> when (this) {
            ENDURANCE -> "Resistencia"
            TEMPO -> "Tempo"
            INTERVALS -> "Intervalos"
            INTENSE -> "Intenso"
            RAMP -> "Rampa progresiva"
            PYRAMID -> "Pirámide"
            FTP_TEST -> "Test de FTP"
        }
        Lang.DE -> when (this) {
            ENDURANCE -> "Grundlagenausdauer"
            TEMPO -> "Tempo"
            INTERVALS -> "Intervalle"
            INTENSE -> "Intensiv"
            RAMP -> "Progressive Rampe"
            PYRAMID -> "Pyramide"
            FTP_TEST -> "FTP-Test"
        }
        Lang.IT -> when (this) {
            ENDURANCE -> "Resistenza"
            TEMPO -> "Tempo"
            INTERVALS -> "Intervalli"
            INTENSE -> "Intenso"
            RAMP -> "Rampa progressiva"
            PYRAMID -> "Piramide"
            FTP_TEST -> "Test FTP"
        }
    }

    /** One-sentence description of the style, in [lang], with power percentages scaled by [difficulty]. */
    fun description(lang: Lang, difficulty: WorkoutDifficulty = WorkoutDifficulty.NORMAL): String = when (lang) {
        Lang.FR -> when (this) {
            ENDURANCE -> "Un seul effort facile et régulier, à ${workoutPercent(0.65, difficulty)} de la FTP et 85–95 rpm."
            TEMPO -> "Longs blocs soutenus à ${workoutPercent(0.90, difficulty)} de la FTP et 85–95 rpm, coupés de courtes récupérations."
            INTERVALS -> "30 s à fond (${workoutPercent(1.30, difficulty)}) à 105–115 rpm puis 30 s tranquille, en séries de 8 minutes."
            INTENSE -> "Blocs de 3 min à ${workoutPercent(1.15, difficulty)} de la FTP et 90–100 rpm avec 3 min de récupération."
            RAMP -> "La puissance monte en continu de ${workoutPercent(0.55, difficulty)} à ${workoutPercent(1.05, difficulty)} de la FTP, à 85–95 rpm."
            PYRAMID -> "Efforts de plus en plus longs puis de plus en plus courts, à ${workoutPercent(1.05, difficulty)} et 90–100 rpm."
            FTP_TEST ->
                "Échauffement, puis 20 min à fond sur le plat (le trainer ne tient pas de cible, tu gères ton effort) : " +
                    "FTP = 95 % de ta puissance moyenne."
        }
        Lang.EN -> when (this) {
            ENDURANCE -> "One single easy and steady effort, at ${workoutPercent(0.65, difficulty)} of your FTP and 85–95 rpm."
            TEMPO -> "Long sustained blocks at ${workoutPercent(0.90, difficulty)} of your FTP and 85–95 rpm, broken up by short recoveries."
            INTERVALS -> "30 s all-out (${workoutPercent(1.30, difficulty)}) at 105–115 rpm, then 30 s easy, in 8-minute sets."
            INTENSE -> "3 min blocks at ${workoutPercent(1.15, difficulty)} of your FTP and 90–100 rpm, with 3 min of recovery."
            RAMP -> "The power climbs continuously from ${workoutPercent(0.55, difficulty)} to ${workoutPercent(1.05, difficulty)} of your FTP, at 85–95 rpm."
            PYRAMID -> "Efforts getting longer and longer, then shorter and shorter, at ${workoutPercent(1.05, difficulty)} and 90–100 rpm."
            FTP_TEST ->
                "Warm-up, then 20 min all-out on the flat (the trainer holds no target, you pace your own effort): " +
                    "FTP = 95 % of your average power."
        }
        Lang.ES -> when (this) {
            ENDURANCE -> "Un único esfuerzo fácil y constante, al ${workoutPercent(0.65, difficulty)} de tu FTP y a 85–95 rpm."
            TEMPO -> "Bloques largos y sostenidos al ${workoutPercent(0.90, difficulty)} de tu FTP y a 85–95 rpm, separados por recuperaciones cortas."
            INTERVALS -> "30 s a tope (${workoutPercent(1.30, difficulty)}) a 105–115 rpm y luego 30 s suave, en series de 8 minutos."
            INTENSE -> "Bloques de 3 min al ${workoutPercent(1.15, difficulty)} de tu FTP y a 90–100 rpm, con 3 min de recuperación."
            RAMP -> "La potencia sube de forma continua del ${workoutPercent(0.55, difficulty)} al ${workoutPercent(1.05, difficulty)} de tu FTP, a 85–95 rpm."
            PYRAMID -> "Esfuerzos cada vez más largos y luego cada vez más cortos, al ${workoutPercent(1.05, difficulty)} y a 90–100 rpm."
            FTP_TEST ->
                "Calentamiento y luego 20 min a tope en llano (el rodillo no mantiene ningún objetivo, tú dosificas tu esfuerzo): " +
                    "FTP = 95 % de tu potencia media."
        }
        Lang.DE -> when (this) {
            ENDURANCE -> "Eine einzige lockere, gleichmäßige Belastung bei ${workoutPercent(0.65, difficulty)} deiner FTP und 85–95 rpm."
            TEMPO -> "Lange, anhaltende Blöcke bei ${workoutPercent(0.90, difficulty)} deiner FTP und 85–95 rpm, unterbrochen von kurzen Erholungsphasen."
            INTERVALS -> "30 s Vollgas (${workoutPercent(1.30, difficulty)}) bei 105–115 rpm, dann 30 s locker, in Sätzen von 8 Minuten."
            INTENSE -> "3-Minuten-Blöcke bei ${workoutPercent(1.15, difficulty)} deiner FTP und 90–100 rpm, mit 3 Minuten Erholung."
            RAMP -> "Die Leistung steigt kontinuierlich von ${workoutPercent(0.55, difficulty)} auf ${workoutPercent(1.05, difficulty)} deiner FTP, bei 85–95 rpm."
            PYRAMID -> "Belastungen, die immer länger und dann immer kürzer werden, bei ${workoutPercent(1.05, difficulty)} und 90–100 rpm."
            FTP_TEST ->
                "Aufwärmen, dann 20 min Vollgas auf flacher Strecke (der Trainer hält kein Ziel, du teilst deine Kraft selbst ein): " +
                    "FTP = 95 % deiner Durchschnittsleistung."
        }
        Lang.IT -> when (this) {
            ENDURANCE -> "Un unico sforzo facile e costante, al ${workoutPercent(0.65, difficulty)} della tua FTP e a 85–95 rpm."
            TEMPO -> "Lunghi blocchi sostenuti al ${workoutPercent(0.90, difficulty)} della tua FTP e a 85–95 rpm, interrotti da brevi recuperi."
            INTERVALS -> "30 s al massimo (${workoutPercent(1.30, difficulty)}) a 105–115 rpm, poi 30 s leggeri, in serie da 8 minuti."
            INTENSE -> "Blocchi da 3 min al ${workoutPercent(1.15, difficulty)} della tua FTP e a 90–100 rpm, con 3 min di recupero."
            RAMP -> "La potenza sale in modo continuo dal ${workoutPercent(0.55, difficulty)} al ${workoutPercent(1.05, difficulty)} della tua FTP, a 85–95 rpm."
            PYRAMID -> "Sforzi sempre più lunghi, poi sempre più brevi, al ${workoutPercent(1.05, difficulty)} e a 90–100 rpm."
            FTP_TEST ->
                "Riscaldamento, poi 20 min al massimo in piano (il rullo non mantiene alcun obiettivo, gestisci tu lo sforzo): " +
                    "FTP = 95 % della tua potenza media."
        }
    }
}

private fun workoutPercent(fraction: Double, difficulty: WorkoutDifficulty): String =
    "${(fraction * difficulty.powerFactor * 100).roundToInt()} %"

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

    fun all(lang: Lang): List<Workout> = DURATIONS_MIN.flatMap { m -> GRID_STYLES.map { build(it, m, lang) } }

    fun byId(id: String, lang: Lang): Workout? =
        if (id == FTP_TEST_ID) ftpTest(lang) else all(lang).firstOrNull { it.id == id }

    const val FTP_TEST_ID = "ftp-test"
    /** Length of the all-out effort whose average power gives the FTP (95 %). */
    const val FTP_TEST_EFFORT_S = 1200

    /**
     * 20 min FTP test: 10 min progressive warm-up, two 1 min openers, 5 min easy, then 20 min all-out
     * (free), 5 min cool-down. Warm-up targets need a known FTP; without one they are free too.
     */
    fun ftpTest(lang: Lang): Workout {
        val steps = listOf(
            WorkoutStep(tr(lang, "Échauffement", "Warm-up", "Calentamiento", "Aufwärmen", "Riscaldamento"), StepKind.WARMUP, 600, 0.45, 0.75, cadence = 80..90),
            on(tr(lang, "Ouverture 1", "Opener 1", "Activación 1", "Aktivierung 1", "Attivazione 1"), 60, 1.05, SPIN_CADENCE),
            off(tr(lang, "Souple", "Easy spin", "Rodaje suave", "Locker kurbeln", "Pedalata leggera"), 60),
            on(tr(lang, "Ouverture 2", "Opener 2", "Activación 2", "Aktivierung 2", "Attivazione 2"), 60, 1.05, SPIN_CADENCE),
            off(tr(lang, "Souple avant le test", "Easy spin before the test", "Rodaje suave antes del test", "Locker kurbeln vor dem Test", "Pedalata leggera prima del test"), 300, 0.50),
            WorkoutStep(tr(lang, "Test 20 min : à fond, régulier", "20 min test: all-out, steady", "Test de 20 min: a tope, constante", "20-Min-Test: Vollgas, gleichmäßig", "Test di 20 min: al massimo, costante"), StepKind.WORK, FTP_TEST_EFFORT_S, 1.0, free = true),
            WorkoutStep(tr(lang, "Retour au calme", "Cool-down", "Vuelta a la calma", "Ausfahren", "Defaticamento"), StepKind.COOLDOWN, COOLDOWN_S, 0.60, 0.40),
        )
        return Workout(FTP_TEST_ID, WorkoutStyle.FTP_TEST, steps.sumOf { it.durationS } / 60, steps, lang)
    }

    fun id(style: WorkoutStyle, totalMin: Int) = "${style.key}-$totalMin"

    fun build(style: WorkoutStyle, totalMin: Int, lang: Lang): Workout {
        require(style != WorkoutStyle.FTP_TEST) { "use ftpTest()" }
        require(totalMin in DURATIONS_MIN) { "unsupported duration $totalMin" }
        val framed = totalMin > 15
        val workS = if (framed) totalMin * 60 - WARMUP_S - COOLDOWN_S else totalMin * 60
        val steps = ArrayList<WorkoutStep>()
        if (framed) steps.add(WorkoutStep(tr(lang, "Échauffement", "Warm-up", "Calentamiento", "Aufwärmen", "Riscaldamento"), StepKind.WARMUP, WARMUP_S, 0.45, 0.70, cadence = 80..90))
        steps.addAll(work(style, workS, lang))
        if (framed) steps.add(WorkoutStep(tr(lang, "Retour au calme", "Cool-down", "Vuelta a la calma", "Ausfahren", "Defaticamento"), StepKind.COOLDOWN, COOLDOWN_S, 0.60, 0.40))
        check(steps.sumOf { it.durationS } == totalMin * 60) { "$style $totalMin: ${steps.sumOf { it.durationS }} s" }
        return Workout(id(style, totalMin), style, totalMin, steps, lang)
    }

    /** Picks the text in [lang]; each call site holds the whole phrase for each language. */
    private fun tr(lang: Lang, fr: String, en: String, es: String, de: String, it: String) = when (lang) {
        Lang.FR -> fr
        Lang.EN -> en
        Lang.ES -> es
        Lang.DE -> de
        Lang.IT -> it
    }

    private fun on(label: String, s: Int, f: Double, cadence: IntRange? = null) =
        WorkoutStep(label, StepKind.WORK, s, f, cadence = cadence)
    private fun off(label: String, s: Int, f: Double = 0.55) = WorkoutStep(label, StepKind.RECOVERY, s, f)

    // Cadence asked in the work blocks, in rpm: the usual road ranges (Zwift-style prescriptions).
    private val STEADY_CADENCE = 85..95
    private val SPIN_CADENCE = 105..115
    private val HARD_CADENCE = 90..100

    private fun work(style: WorkoutStyle, workS: Int, lang: Lang): List<WorkoutStep> = when (style) {
        WorkoutStyle.ENDURANCE -> listOf(on(tr(lang, "Endurance", "Endurance", "Resistencia", "Grundlagenausdauer", "Resistenza"), workS, 0.65, STEADY_CADENCE))
        WorkoutStyle.TEMPO -> tempo(workS, lang)
        WorkoutStyle.INTERVALS -> intervals(workS, lang)
        WorkoutStyle.INTENSE -> intense(workS, lang)
        WorkoutStyle.RAMP -> listOf(WorkoutStep(tr(lang, "Montée progressive", "Progressive ramp", "Rampa progresiva", "Progressive Rampe", "Rampa progressiva"), StepKind.WORK, workS, 0.55, 1.05, cadence = STEADY_CADENCE))
        WorkoutStyle.PYRAMID -> pyramid(workS, lang)
        WorkoutStyle.FTP_TEST -> error("use ftpTest()")
    }

    /** Blocks of about 10 min at 90 % separated by 3 min of recovery; the time is shared evenly. */
    private fun tempo(workS: Int, lang: Lang): List<WorkoutStep> {
        val recovery = 180
        val blocks = ((workS + recovery) / (600 + recovery)).coerceAtLeast(1)
        val workTotal = workS - recovery * (blocks - 1)
        val each = workTotal / blocks
        val steps = ArrayList<WorkoutStep>()
        for (b in 0 until blocks) {
            val s = if (b == blocks - 1) workTotal - each * (blocks - 1) else each
            steps.add(on(tr(lang, "Tempo ${b + 1}/$blocks", "Tempo ${b + 1}/$blocks", "Tempo ${b + 1}/$blocks", "Tempo ${b + 1}/$blocks", "Tempo ${b + 1}/$blocks"), s, 0.90, STEADY_CADENCE))
            if (b < blocks - 1) steps.add(off(tr(lang, "Récupération", "Recovery", "Recuperación", "Erholung", "Recupero"), recovery))
        }
        return steps
    }

    /** 8 x (30 s at 130 % + 30 s at 50 %) sets, 3 min easy between sets, easy spin for what is left. */
    private fun intervals(workS: Int, lang: Lang): List<WorkoutStep> {
        val steps = ArrayList<WorkoutStep>()
        var remaining = workS
        var set = 1
        while (remaining >= 60) {
            val cycles = minOf(8, remaining / 60)
            for (c in 1..cycles) {
                steps.add(on(tr(lang, "Série $set · $c/$cycles à fond", "Set $set · $c/$cycles all-out", "Serie $set · $c/$cycles a tope", "Satz $set · $c/$cycles Vollgas", "Serie $set · $c/$cycles al massimo"), 30, 1.30, SPIN_CADENCE))
                steps.add(off(tr(lang, "Série $set · $c/$cycles souple", "Set $set · $c/$cycles easy", "Serie $set · $c/$cycles suave", "Satz $set · $c/$cycles locker", "Serie $set · $c/$cycles leggera"), 30, 0.50))
            }
            remaining -= cycles * 60
            if (remaining >= 180 + 60) {
                steps.add(off(tr(lang, "Récupération entre séries", "Recovery between sets", "Recuperación entre series", "Erholung zwischen den Sätzen", "Recupero tra le serie"), 180))
                remaining -= 180
                set++
            } else {
                break
            }
        }
        if (remaining > 0) steps.add(off(tr(lang, "Souple", "Easy spin", "Rodaje suave", "Locker kurbeln", "Pedalata leggera"), remaining))
        return steps
    }

    /** 3 min at 115 % / 3 min at 50 % repeated; time left after the last effort is an easy spin. */
    private fun intense(workS: Int, lang: Lang): List<WorkoutStep> {
        val steps = ArrayList<WorkoutStep>()
        var remaining = workS
        var n = 1
        while (remaining >= 180) {
            steps.add(on(tr(lang, "Effort $n", "Effort $n", "Esfuerzo $n", "Belastung $n", "Sforzo $n"), 180, 1.15, HARD_CADENCE))
            remaining -= 180
            if (remaining >= 180 + 180) {
                steps.add(off(tr(lang, "Récupération $n", "Recovery $n", "Recuperación $n", "Erholung $n", "Recupero $n"), 180, 0.50))
                remaining -= 180
                n++
            } else {
                break
            }
        }
        if (remaining > 0) steps.add(off(tr(lang, "Souple", "Easy spin", "Rodaje suave", "Locker kurbeln", "Pedalata leggera"), remaining, 0.50))
        return steps
    }

    /** 1-2-3-4-3-2-1 unit efforts at 105 %, each followed by a recovery of the same length. */
    private fun pyramid(workS: Int, lang: Lang): List<WorkoutStep> {
        val units = listOf(1, 2, 3, 4, 3, 2, 1)
        val unit = workS / (2.0 * units.sum())
        val steps = ArrayList<WorkoutStep>()
        var used = 0
        for ((i, u) in units.withIndex()) {
            val s = (u * unit / 5).roundToInt() * 5
            steps.add(on(tr(lang, "Effort ${i + 1}/${units.size}", "Effort ${i + 1}/${units.size}", "Esfuerzo ${i + 1}/${units.size}", "Belastung ${i + 1}/${units.size}", "Sforzo ${i + 1}/${units.size}"), s, 1.05, HARD_CADENCE))
            used += s
            if (i < units.size - 1) {
                steps.add(off(tr(lang, "Récupération ${i + 1}", "Recovery ${i + 1}", "Recuperación ${i + 1}", "Erholung ${i + 1}", "Recupero ${i + 1}"), s))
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
