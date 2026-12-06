package app.pouifte.domain.session

import app.pouifte.domain.fit.FitActivityWriter
import app.pouifte.domain.fit.FitSample
import app.pouifte.domain.fit.FitSummary
import app.pouifte.domain.physics.Bike
import app.pouifte.domain.physics.Rider
import app.pouifte.domain.physics.RideModel
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.trainer.Fec
import app.pouifte.domain.trainer.FecPage
import app.pouifte.domain.trainer.parseFecPage
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/**
 * End to end on real data: FE-C power frames logged from the Noza S during spike 01, replayed
 * through the session engine on the Paris -> Berlin route, exported as FIT.
 * Local files only (logs and routes are gitignored): skipped elsewhere.
 */
class ReplayNozaLogTest {
    private val log = File("../spikes/01-ble-noza/logs/ble-20261205-173823.log")
    private val routeFile = File("../spikes/04-routing/out/ors-cycling-road.geojson")

    @Test
    fun replayRealPowerThroughEngineToFit() {
        assumeTrue(log.exists() && routeFile.exists())
        val frame = Regex("""^(\d\d):(\d\d):(\d\d)\.(\d{3}) RX FE-C rx \[([0-9A-F ]+)]""")
        val powers = log.readLines().mapNotNull { line ->
            val m = frame.find(line) ?: return@mapNotNull null
            val (h, mi, s, ms) = m.destructured
            val t = ((h.toLong() * 60 + mi.toLong()) * 60 + s.toLong()) * 1000 + ms.toLong()
            val bytes = m.groupValues[5].split(" ").map { it.toInt(16).toByte() }.toByteArray()
            val page = Fec.decode(bytes)?.let { parseFecPage(it.page) } as? FecPage.SpecificTrainerData
            page?.powerW?.let { t to it }
        }
        assumeTrue(powers.size > 100)

        val nums = Regex("""\[\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*]""")
            .findAll(routeFile.readText().substringAfter("\"coordinates\"").substringBefore("]]") + "]")
            .map { it.groupValues.drop(1).map(String::toDouble) }.toList()
        val route = FrozenRoute(
            nums.map { it[1] }.toDoubleArray(), nums.map { it[0] }.toDoubleArray(), nums.map { it[2] }.toDoubleArray(),
        )
        val engine = SessionEngine(route, RideModel(Rider(75.0, 1.78), Bike()), startProgressM = 0.0)
        val t0 = powers.first().first
        val tEnd = powers.last().first
        val grades = mutableListOf<Double>()
        engine.start(t0)
        var next = 0
        var t = t0
        while (t <= tEnd) {
            while (next < powers.size && powers[next].first <= t) {
                engine.onPower(powers[next].second, powers[next].first); next++
            }
            engine.tick(t).filterIsInstance<SessionEvent.TrainerGrade>().forEach { grades += it.gradePercent }
            t += 200
        }
        val summary = engine.finish(t)
        val start = Instant.parse("2026-12-05T16:38:00Z")
        val fit = FitActivityWriter.write(
            engine.samples.map {
                FitSample(start.plusSeconds(it.tS.toLong()), it.powerW, it.cadenceRpm, it.speedMps, it.sessionDistanceM,
                    it.gradePercent, it.elevationM, it.lat, it.lon)
            },
            FitSummary(start, start.plusSeconds(summary.movingTimeS.toLong()), summary.movingTimeS.toDouble(),
                summary.distanceM, summary.avgPowerW, summary.maxPowerW,
                summary.distanceM / summary.movingTimeS, engine.samples.maxOf { it.speedMps }, summary.ascentM),
        )
        File("build/replay-noza.fit").writeBytes(fit)
        println("frames=${powers.size} summary=$summary gradeCommands=${grades.size} fitBytes=${fit.size}")
        assertTrue(summary.movingTimeS > 60 && summary.distanceM > 100 && summary.avgPowerW > 0)
    }
}
