package app.pouifte.domain.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import app.pouifte.domain.i18n.Lang
import org.junit.Test

class WorkoutTest {
    @Test
    fun everyWorkoutHasTheAnnouncedDuration() {
        for (w in WorkoutCatalog.all(Lang.FR)) {
            assertEquals(w.id, w.totalMin * 60, w.durationS)
            assertTrue(w.id, w.steps.all { it.durationS > 0 })
        }
        assertEquals(30, WorkoutCatalog.all(Lang.FR).size)
    }

    @Test
    fun framedExceptFifteenMinutes() {
        for (style in WorkoutCatalog.GRID_STYLES) {
            val short = WorkoutCatalog.build(style, 15, Lang.FR)
            assertTrue(short.steps.none { it.kind == StepKind.WARMUP || it.kind == StepKind.COOLDOWN })
            for (m in listOf(30, 45, 60, 90)) {
                val w = WorkoutCatalog.build(style, m, Lang.FR)
                assertEquals(StepKind.WARMUP, w.steps.first().kind)
                assertEquals(300, w.steps.first().durationS)
                assertEquals(StepKind.COOLDOWN, w.steps.last().kind)
                assertEquals(300, w.steps.last().durationS)
            }
        }
    }

    @Test
    fun intensityIsCoherent() {
        val endurance = WorkoutCatalog.build(WorkoutStyle.ENDURANCE, 60, Lang.FR).averageFraction
        val intense = WorkoutCatalog.build(WorkoutStyle.INTENSE, 60, Lang.FR).averageFraction
        assertTrue(intense > endurance - 0.2)
        for (w in WorkoutCatalog.all(Lang.FR)) assertTrue(w.id, w.steps.all { it.endFraction <= 1.31 && it.startFraction <= 1.31 })
    }

    @Test
    fun idsAreFoundAgain() {
        assertNotNull(WorkoutCatalog.byId("intervals-45", Lang.FR))
        assertNull(WorkoutCatalog.byId("nope-45", Lang.FR))
    }

    @Test
    fun runnerFindsTheStepAndRoundsTo5W() {
        val w = WorkoutCatalog.build(WorkoutStyle.ENDURANCE, 30, Lang.FR)
        val r = WorkoutRunner(w, 200)
        val p0 = r.at(0.0)!!
        assertEquals("Échauffement", p0.step.label)
        assertEquals(90, p0.targetW)            // 45 % of 200
        assertEquals(300, p0.stepRemainingS)
        assertEquals(1800, p0.totalRemainingS)
        assertEquals(130, p0.nextTargetW)       // endurance 65 %
        val mid = r.at(150.0)!!                 // half of the warm-up ramp: 57.5 % -> 115 W
        assertEquals(115, mid.targetW)
        val work = r.at(400.0)!!
        assertEquals("Endurance", work.step.label)
        assertEquals(130, work.targetW)
        assertNull(r.at(1800.0))
    }

    @Test
    fun cooldownRampsDown() {
        val w = WorkoutCatalog.build(WorkoutStyle.TEMPO, 45, Lang.FR)
        val r = WorkoutRunner(w, 250)
        val start = r.at(w.durationS - 300.0)!!
        val end = r.at(w.durationS - 1.0)!!
        assertTrue(start.targetW > end.targetW)
    }

    @Test
    fun workBlocksAskForACadence() {
        for (w in WorkoutCatalog.all(Lang.FR)) {
            for (step in w.steps) {
                if (step.kind == StepKind.WORK) {
                    val c = step.cadence
                    assertNotNull("${w.id} ${step.label}", c)
                    assertTrue(c!!.first in 60..120 && c.last in 60..120 && c.first < c.last)
                }
                if (step.kind == StepKind.RECOVERY) assertNull("${w.id} ${step.label}", step.cadence)
            }
        }
    }

    @Test
    fun ftpTestIsFreeDuringTheEffortAndWorksWithoutFtp() {
        val test = WorkoutCatalog.byId("ftp-test", Lang.FR)!!
        assertTrue(test.isFtpTest)
        assertEquals(test.totalMin * 60, test.durationS)
        val unknown = WorkoutRunner(test, 0)
        assertEquals(0, unknown.at(10.0)!!.targetW) // warm-up has no target without an FTP
        val known = WorkoutRunner(test, 200)
        assertTrue(known.at(10.0)!!.targetW > 0)
        val effortStart = test.steps.takeWhile { !it.free }.sumOf { it.durationS }
        assertEquals(0, known.at(effortStart + 10.0)!!.targetW)
        assertNull(WorkoutCatalog.all(Lang.FR).firstOrNull { it.isFtpTest })
    }

    @Test
    fun englishWorkoutsContainNoFrenchStepLabel() {
        val frenchLabels = listOf("Échauffement", "Retour au calme", "Récupération", "Souple")
        val workouts = WorkoutCatalog.all(Lang.EN) + WorkoutCatalog.ftpTest(Lang.EN)
        for (w in workouts) {
            for (step in w.steps) {
                assertFalse("${w.id} ${step.label}", step.label in frenchLabels)
                assertFalse("${w.id} ${step.label}", step.label.contains("Récupération"))
                assertFalse("${w.id} ${step.label}", step.label.contains("à fond"))
            }
        }
    }

    @Test
    fun idsDoNotDependOnTheLanguage() {
        val fr = WorkoutCatalog.all(Lang.FR) + WorkoutCatalog.ftpTest(Lang.FR)
        val en = WorkoutCatalog.all(Lang.EN) + WorkoutCatalog.ftpTest(Lang.EN)
        assertEquals(fr.map { it.id }, en.map { it.id })
        assertEquals(fr.size, en.size)
    }

    @Test
    fun workoutNameUsesTheRequestedLanguage() {
        assertEquals("Fractionné · 45 min", WorkoutCatalog.build(WorkoutStyle.INTERVALS, 45, Lang.FR).name)
        assertEquals("Intervals · 45 min", WorkoutCatalog.build(WorkoutStyle.INTERVALS, 45, Lang.EN).name)
    }

    @Test
    fun difficultyScalesEveryPowerAndKeepsTheStructure() {
        val normal = WorkoutCatalog.build(WorkoutStyle.INTERVALS, 45, Lang.FR)
        for (difficulty in WorkoutDifficulty.entries) {
            val scaled = normal.withDifficulty(difficulty)
            assertEquals(difficulty, scaled.difficulty)
            assertEquals(normal.durationS, scaled.durationS)
            assertEquals(normal.steps.size, scaled.steps.size)
            for ((original, adjusted) in normal.steps.zip(scaled.steps)) {
                assertEquals(original.label, adjusted.label)
                assertEquals(original.kind, adjusted.kind)
                assertEquals(original.durationS, adjusted.durationS)
                assertEquals(original.cadence, adjusted.cadence)
                assertEquals(original.free, adjusted.free)
                assertEquals(original.startFraction * difficulty.powerFactor, adjusted.startFraction, 0.000001)
                assertEquals(original.endFraction * difficulty.powerFactor, adjusted.endFraction, 0.000001)
            }
        }
    }

    @Test
    fun difficultyChangesRunnerTargetsAndCanBeChangedBack() {
        val normal = WorkoutCatalog.build(WorkoutStyle.ENDURANCE, 30, Lang.FR)
        val easy = normal.withDifficulty(WorkoutDifficulty.EASY)
        val hard = normal.withDifficulty(WorkoutDifficulty.HARD)

        assertEquals(130, WorkoutRunner(normal, 200).at(400.0)!!.targetW)
        assertEquals(105, WorkoutRunner(easy, 200).at(400.0)!!.targetW)
        assertEquals(155, WorkoutRunner(hard, 200).at(400.0)!!.targetW)
        assertEquals(105, WorkoutRunner(easy, 200).at(0.0)!!.nextTargetW)
        val backToNormal = easy.withDifficulty(WorkoutDifficulty.NORMAL)
        val hardFromEasy = easy.withDifficulty(WorkoutDifficulty.HARD)
        assertEquals(normal.averageFraction, backToNormal.averageFraction, 0.000001)
        assertEquals(hard.averageFraction, hardFromEasy.averageFraction, 0.000001)
        assertEquals(WorkoutDifficulty.NORMAL, backToNormal.difficulty)
        assertEquals(WorkoutDifficulty.HARD, hardFromEasy.difficulty)
    }

    @Test
    fun difficultyKeepsFreeEffortsFree() {
        val test = WorkoutCatalog.ftpTest(Lang.FR).withDifficulty(WorkoutDifficulty.HARD)
        val effortStart = test.steps.takeWhile { !it.free }.sumOf { it.durationS }
        val runner = WorkoutRunner(test, 200)
        assertEquals(0, runner.at(effortStart + 10.0)!!.targetW)
        assertTrue(test.steps.first().startFraction > WorkoutCatalog.ftpTest(Lang.FR).steps.first().startFraction)
    }

    @Test
    fun descriptionsScaleTheirPowerPercentages() {
        assertEquals(
            "Un seul effort facile et régulier, à 65 % de la FTP et 85–95 rpm.",
            WorkoutStyle.ENDURANCE.description(Lang.FR),
        )
        assertEquals(
            "Un seul effort facile et régulier, à 52 % de la FTP et 85–95 rpm.",
            WorkoutStyle.ENDURANCE.description(Lang.FR, WorkoutDifficulty.EASY),
        )
        assertEquals(
            "Un seul effort facile et régulier, à 78 % de la FTP et 85–95 rpm.",
            WorkoutStyle.ENDURANCE.description(Lang.FR, WorkoutDifficulty.HARD),
        )
        assertTrue(WorkoutStyle.INTERVALS.description(Lang.FR, WorkoutDifficulty.HARD).contains("156 %"))
        assertTrue(WorkoutStyle.RAMP.description(Lang.EN, WorkoutDifficulty.EASY).contains("from 44 % to 84 %"))
        assertEquals(
            WorkoutStyle.FTP_TEST.description(Lang.FR),
            WorkoutStyle.FTP_TEST.description(Lang.FR, WorkoutDifficulty.HARD),
        )
    }

    @Test
    fun unknownDifficultyFallsBackToNormal() {
        assertEquals(WorkoutDifficulty.NORMAL, WorkoutDifficulty.fromKey(null))
        assertEquals(WorkoutDifficulty.NORMAL, WorkoutDifficulty.fromKey("unknown"))
        assertEquals(WorkoutDifficulty.EASY, WorkoutDifficulty.fromKey("easy"))
        assertEquals(WorkoutDifficulty.HARD, WorkoutDifficulty.fromKey("hard"))
    }
}
