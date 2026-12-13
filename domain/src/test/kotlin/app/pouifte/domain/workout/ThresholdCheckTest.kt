package app.pouifte.domain.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import app.pouifte.domain.i18n.Lang
import org.junit.Test

class ThresholdCheckTest {
    private fun ride(seconds: Int, power: Int, hr: Int? = null) =
        (1..seconds).map { PowerHrSample(it, power, hr) }

    @Test
    fun bestMeanPowerFindsTheBestWindow() {
        val s = ride(600, 100) + (601..1200).map { PowerHrSample(it, 300, null) }
        assertEquals(300.0, ThresholdCheck.bestMeanPower(s, 600)!!, 1e-9)
        assertNull(ThresholdCheck.bestMeanPower(ride(100, 100), 600))
    }

    @Test
    fun ftpEstimateIs95PercentOfBest20Min() {
        assertEquals(238, ThresholdCheck.ftpEstimate(ride(1500, 250)))
        assertNull(ThresholdCheck.ftpEstimate(ride(900, 250)))
    }

    @Test
    fun warnsWhenThisRideShowsAHigherFtp() {
        val w = ThresholdCheck.evaluate(200, 0, null, ride(1500, 250), emptyList(), Lang.FR)
        assertEquals(1, w.size)
        assertEquals(ThresholdIssue.FTP_TOO_LOW, w[0].issue)
        assertEquals(240, w[0].suggestedValue)
        assertFalse(w[0].basedOnHistory)
        assertTrue(w[0].message.contains("plus élevée"))
    }

    @Test
    fun historyIsMentionedWhenPreviousRidesAgree() {
        val w = ThresholdCheck.evaluate(200, 0, null, ride(1500, 250), listOf(ride(1500, 255)), Lang.FR)
        assertTrue(w[0].basedOnHistory)
        assertTrue(w[0].message.contains("et des précédents"))
    }

    @Test
    fun quietWhenFtpIsConsistent() {
        assertTrue(ThresholdCheck.evaluate(250, 180, null, ride(1500, 250, 150), listOf(ride(1500, 240)), Lang.FR).isEmpty())
        // Unknown FTP: nothing to compare with.
        assertTrue(ThresholdCheck.evaluate(0, 0, null, ride(1500, 400), emptyList(), Lang.FR).isEmpty())
    }

    @Test
    fun maxHeartRateBelowWhatWasHeld() {
        val s = ride(60, 150, 150) + (61..80).map { PowerHrSample(it, 150, 188) }
        val w = ThresholdCheck.evaluate(0, 180, null, s, emptyList(), Lang.FR)
        assertEquals(ThresholdIssue.MAX_HR_TOO_LOW, w.single().issue)
        assertEquals(188, w.single().suggestedValue)
    }

    @Test
    fun aSingleHeartRateSpikeIsIgnored() {
        val s = ride(60, 150, 150).toMutableList()
        s[30] = PowerHrSample(31, 150, 220)
        assertTrue(ThresholdCheck.evaluate(0, 180, null, s, emptyList(), Lang.FR).isEmpty())
    }

    @Test
    fun sustainedBlockNearMaxHrMeansFtpTooHigh() {
        val workout = WorkoutCatalog.build(WorkoutStyle.ENDURANCE, 30, Lang.FR) // 20 min at 65 %
        val ftp = 200
        val samples = (1..workout.durationS).map {
            val inWork = it in 301..1500
            PowerHrSample(it, if (inWork) 130 else 80, if (inWork) 175 else 120)
        }
        val w = ThresholdCheck.evaluate(ftp, 185, workout, samples, emptyList(), Lang.FR)
        assertEquals(listOf(ThresholdIssue.FTP_TOO_HIGH), w.map { it.issue })
        assertTrue(w[0].message.contains("plus basse"))
    }

    @Test
    fun veryLowHeartRateOnTempoMeansFtpTooLow() {
        val workout = WorkoutCatalog.build(WorkoutStyle.TEMPO, 30, Lang.FR)
        val samples = (1..workout.durationS).map { PowerHrSample(it, 180, 110) }
        val w = ThresholdCheck.evaluate(200, 190, workout, samples, emptyList(), Lang.FR)
        assertEquals(listOf(ThresholdIssue.FTP_TOO_LOW), w.map { it.issue })
        assertNull(w[0].suggestedValue)
    }

    @Test
    fun ftpTestResultUsesTheTwentyMinuteEffort() {
        val test = WorkoutCatalog.ftpTest(Lang.FR)
        var start = 0
        for (s in test.steps) { if (s.free) break; start += s.durationS }
        val samples = (1..test.durationS).map { PowerHrSample(it, if (it in (start + 1)..(start + 1200)) 240 else 100, null) }
        val r = ThresholdCheck.ftpTestResult(test, samples)
        assertNotNull(r)
        assertEquals(240, r!!.avgPowerW)
        assertEquals(228, r.ftpW)
        // Stopped after 10 min of effort: no result.
        assertNull(ThresholdCheck.ftpTestResult(test, samples.filter { it.tS <= start + 600 }))
        assertNull(ThresholdCheck.ftpTestResult(WorkoutCatalog.build(WorkoutStyle.ENDURANCE, 30, Lang.FR), samples))
    }

    /** Triggers each [ThresholdIssue] once, with the samples that make the evidence clear. */
    private fun warningsPerIssue(lang: Lang): Map<ThresholdIssue, String> {
        val tooLow = ThresholdCheck.evaluate(200, 0, null, ride(1500, 250), emptyList(), lang).single()
        val tooHigh = ThresholdCheck.evaluate(200, 185, WorkoutCatalog.build(WorkoutStyle.ENDURANCE, 30, lang),
            (1..1800).map { PowerHrSample(it, if (it in 301..1500) 130 else 80, if (it in 301..1500) 175 else 120) },
            emptyList(), lang).single()
        val hr = ride(60, 150, 150) + (61..80).map { PowerHrSample(it, 150, 188) }
        val maxHr = ThresholdCheck.evaluate(0, 180, null, hr, emptyList(), lang).single()
        return mapOf(tooLow.issue to tooLow.message, tooHigh.issue to tooHigh.message, maxHr.issue to maxHr.message)
    }

    @Test
    fun everyThresholdIssueHasAMessageInBothLanguages() {
        val fr = warningsPerIssue(Lang.FR)
        val en = warningsPerIssue(Lang.EN)
        assertEquals(ThresholdIssue.entries.toSet(), fr.keys)
        assertEquals(ThresholdIssue.entries.toSet(), en.keys)
        for (issue in ThresholdIssue.entries) {
            assertTrue(fr.getValue(issue).isNotBlank())
            assertTrue(en.getValue(issue).isNotBlank())
            assertTrue("$issue", fr.getValue(issue) != en.getValue(issue))
        }
        assertTrue(en.getValue(ThresholdIssue.FTP_TOO_LOW).contains("probably higher"))
        assertTrue(en.getValue(ThresholdIssue.FTP_TOO_HIGH).contains("probably lower"))
        assertTrue(en.getValue(ThresholdIssue.MAX_HR_TOO_LOW).contains("max heart rate is probably higher"))
    }
}
