package app.pouifte.domain.fit

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/** Writes a sample FIT file for external validation: POUIFTE_FIT_OUT=/path ./gradlew :domain:test */
class FitSampleFileTest {
    @Test
    fun writeSampleFile() {
        val out = System.getenv("POUIFTE_FIT_OUT")
        assumeTrue(out != null)
        val start = Instant.parse("2026-12-06T08:00:00Z")
        val samples = (0 until 600).map { t ->
            FitSample(
                timestamp = start.plusSeconds(t.toLong()),
                powerW = if (t == 100) null else 150 + t % 50,
                cadenceRpm = null,
                speedMps = 8.0,
                distanceM = 8.0 * t,
                gradePercent = -2.5 + t % 10,
                altitudeM = 35.0 + t * 0.1,
                lat = 48.8566 + t * 1e-4,
                lon = 2.3522 + t * 1e-4,
                heartRateBpm = if (t % 7 == 0) null else 120 + t % 30,
            )
        }
        val summary = FitSummary(
            start = start, end = start.plusSeconds(600), timerTimeS = 600.0, distanceM = 4792.0,
            avgPowerW = 174, maxPowerW = 199, avgSpeedMps = 8.0, maxSpeedMps = 8.0, ascentM = 60.0,
            avgHeartRateBpm = 134, maxHeartRateBpm = 149, caloriesKcal = 407.0,
            avgCadenceRpm = 88, maxCadenceRpm = 96,
        )
        File(out!!).writeBytes(FitActivityWriter.write(samples, summary))
    }
}
