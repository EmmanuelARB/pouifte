package app.pouifte.domain.session

import app.pouifte.domain.physics.Bike
import app.pouifte.domain.physics.Position
import app.pouifte.domain.physics.RideModel
import app.pouifte.domain.physics.Rider
import app.pouifte.domain.physics.SpeedIntegrator
import app.pouifte.domain.route.FrozenRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Synthetic routes run along the equator, where one degree of longitude is exactly
 * EARTH_RADIUS_M · (π/180) metres, so the geometry is exactly known.
 */
private const val EARTH_RADIUS_M = 6_371_008.8

/** A route of [lengthM] metres along the equator, [stepM] per vertex, elevation from [elevationAt]. */
private fun syntheticRoute(lengthM: Double, stepM: Double, elevationAt: (Double) -> Double): FrozenRoute {
    val n = (lengthM / stepM).toInt() + 1
    val lonStepDeg = stepM / EARTH_RADIUS_M * 180.0 / PI
    val lats = DoubleArray(n) { 0.0 }
    val lons = DoubleArray(n) { i -> i * lonStepDeg }
    val elevations = DoubleArray(n) { i -> elevationAt(i * stepM) }
    return FrozenRoute(lats, lons, elevations)
}

private fun flatRoute(lengthM: Double, stepM: Double = 100.0): FrozenRoute =
    syntheticRoute(lengthM, stepM) { 0.0 }

private fun climbRoute(lengthM: Double, gradePercent: Double, stepM: Double = 100.0): FrozenRoute =
    syntheticRoute(lengthM, stepM) { d -> d * gradePercent / 100.0 }

/**
 * Ticks every 100 ms from [fromTMs] to [untilTMs], feeding [powerW] just before each tick
 * (call [SessionEngine.onPower] separately for other power patterns). Returned events are
 * appended to [events] with their tick timestamps in [eventTs]; stops early as soon as
 * [stopAt] returns true.
 */
private fun ride(
    engine: SessionEngine,
    powerW: Int,
    fromTMs: Long,
    untilTMs: Long,
    events: MutableList<SessionEvent>? = null,
    eventTs: MutableList<Long>? = null,
    stopAt: (List<SessionEvent>) -> Boolean = { false },
): Long {
    var t = fromTMs
    while (t <= untilTMs) {
        engine.onPower(powerW, t)
        val tickEvents = engine.tick(t)
        events?.addAll(tickEvents)
        repeat(tickEvents.size) { eventTs?.add(t) }
        if (stopAt(tickEvents)) return t
        t += 100
    }
    return t
}

class SessionEngineTest {
    private val model = RideModel(Rider(75.0, 1.78), Bike(10.0), Position.HOODS)

    @Test
    fun `flat 10 km at 200 W for 10 min converges to the steady speed with 600 samples`() {
        val engine = SessionEngine(flatRoute(10_000.0), model, 0.0)
        val events = engine.start(0)
        assertEquals(listOf<SessionEvent>(SessionEvent.TrainerGrade(0.0)), events)
        ride(engine, 200, 100, 600_000)

        val steady = model.steadySpeedMps(200.0, 0.0)
        assertEquals(steady, engine.state.speedMps, steady * 0.005)
        assertEquals(600, engine.samples.size)
        assertEquals(600_000, engine.state.movingTimeMs)

        // The session distance is the sum of the integrator's per-tick distances.
        val reference = SpeedIntegrator(model)
        var referenceDistance = 0.0
        repeat(6000) { referenceDistance += reference.step(200.0, 0.0, 0.1) }
        assertEquals(referenceDistance, engine.state.sessionDistanceM, 1e-6)

        val summary = engine.finish(600_000)
        assertEquals(200, summary.avgPowerW)
        assertEquals(200, summary.maxPowerW)
        assertEquals(120.0, summary.energyKj, 0.5)
        assertEquals(600, summary.movingTimeS)
        assertEquals(0.0, summary.ascentM, 1e-9)
    }

    @Test
    fun `power timeout zeroes the power after 3 s and the rider decelerates`() {
        val engine = SessionEngine(flatRoute(10_000.0), model, 0.0)
        engine.start(0)
        engine.onPower(200, 0)
        // Power is received only once, at t = 0: the ticks run without feeding it again.
        var t = 100L
        while (t <= 3_000) {
            engine.tick(t)
            t += 100
        }
        assertEquals(200, engine.state.powerW) // 3 s exactly: still within the timeout
        val speedWithPower = engine.state.speedMps
        assertTrue("rider should be moving, speed $speedWithPower", speedWithPower > 1.0)

        // The first tick past the 3 s timeout must use 0 W, and the rider decelerates.
        while (t <= 20_000) {
            engine.tick(t)
            t += 100
        }
        assertEquals(0, engine.state.powerW)
        var previous = engine.state.speedMps
        while (t <= 20_000) {
            engine.tick(t)
            assertTrue(
                "speed rose from $previous to ${engine.state.speedMps} with no power",
                engine.state.speedMps <= previous,
            )
            previous = engine.state.speedMps
            t += 100
        }
        assertTrue(
            "speed ${engine.state.speedMps} did not decrease from $speedWithPower",
            engine.state.speedMps < speedWithPower,
        )
    }

    @Test
    fun `power correction 1_1 uses 220 W`() {
        val engine = SessionEngine(flatRoute(10_000.0), model, 0.0, SessionConfig(powerCorrection = 1.1))
        engine.start(0)
        engine.onPower(200, 0)
        ride(engine, 200, 100, 1_000)
        assertEquals(220, engine.state.powerW)
        assertEquals(220, engine.samples.last().powerW)
    }

    @Test
    fun `difficulty 50 on a constant 6 percent climb sends grade 3_0 and resends every 5 s`() {
        val engine = SessionEngine(climbRoute(10_000.0, 6.0), model, 0.0, SessionConfig(difficultyPercent = 50))
        val startEvents = engine.start(0)
        assertEquals(listOf<SessionEvent>(SessionEvent.TrainerGrade(3.0)), startEvents)
        val events = ArrayList<SessionEvent>()
        val eventTs = ArrayList<Long>()
        ride(engine, 200, 100, 20_000, events, eventTs)

        // The real grade stays 6 %, so the command never changes: resent exactly every 5 s,
        // never in between.
        val gradeTs = events.zip(eventTs)
            .filter { it.first is SessionEvent.TrainerGrade }
            .map { it.second }
        assertEquals(listOf(5_000L, 10_000L, 15_000L, 20_000L), gradeTs)
        assertEquals(6.0, engine.state.gradePercent, 1e-9)
    }

    @Test
    fun `a 30 percent climb at 100 percent difficulty is clamped to grade 20`() {
        val engine = SessionEngine(climbRoute(10_000.0, 30.0), model, 0.0)
        val events = engine.start(0)
        assertEquals(listOf<SessionEvent>(SessionEvent.TrainerGrade(20.0)), events)
    }

    @Test
    fun `image events at each km on a 3_5 km route ridden to the end`() {
        val route = flatRoute(3_500.0)
        val engine = SessionEngine(route, model, 0.0)
        engine.start(0)
        val events = ArrayList<SessionEvent>()
        ride(engine, 200, 100, 1_000_000, events) { it.any { e -> e is SessionEvent.TripFinished } }

        assertEquals(listOf(1, 2, 3), imageKmIndices(events))
        assertEquals(1, events.count { it is SessionEvent.TripFinished })
        assertEquals(route.lengthM, engine.state.progressM, 0.0)
        assertEquals(0.0, engine.state.remainingM, 1e-9)
    }

    @Test
    fun `progress never exceeds the route length`() {
        val route = flatRoute(3_500.0)
        val engine = SessionEngine(route, model, 0.0)
        engine.start(0)
        ride(engine, 200, 100, 1_000_000) { it.any { e -> e is SessionEvent.TripFinished } }
        // Keep ticking well past the end: progress stays clamped.
        ride(engine, 200, 1_000_100, 1_003_000)
        assertTrue(engine.state.progressM <= route.lengthM)
        for (sample in engine.samples) assertTrue(sample.progressM <= route.lengthM)
    }

    @Test
    fun `pause stops moving time and samples, resume restarts from rest with a grade event`() {
        val engine = SessionEngine(flatRoute(10_000.0), model, 0.0)
        engine.start(0)
        ride(engine, 200, 100, 5_000)
        val samplesBefore = engine.samples.size
        val movingBefore = engine.state.movingTimeMs
        val distanceBefore = engine.state.sessionDistanceM
        assertTrue("expected samples before the pause", samplesBefore >= 4)

        engine.pause(5_000)
        ride(engine, 200, 5_100, 15_000) // ticks while paused are ignored
        assertEquals(samplesBefore, engine.samples.size)
        assertEquals(movingBefore, engine.state.movingTimeMs)
        assertEquals(distanceBefore, engine.state.sessionDistanceM, 0.0)
        assertEquals(0.0, engine.state.speedMps, 0.0)

        val resumeEvents = engine.resume(15_000)
        assertEquals(1, resumeEvents.size)
        assertTrue(resumeEvents[0] is SessionEvent.TrainerGrade)
        assertEquals(0.0, engine.state.speedMps, 0.0) // restarts from rest
        assertEquals(movingBefore, engine.state.movingTimeMs)

        ride(engine, 200, 15_100, 16_000)
        assertTrue("moving time should grow again after resume", engine.state.movingTimeMs > movingBefore)
        assertTrue(engine.state.speedMps > 0.0)
    }

    @Test
    fun `starting in the middle makes the first image event km 6`() {
        val engine = SessionEngine(flatRoute(10_000.0), model, 5_000.0)
        engine.start(0)
        val events = ArrayList<SessionEvent>()
        ride(engine, 200, 100, 1_000_000, events) { it.any { e -> e is SessionEvent.ImageDue } }
        assertEquals(6, imageKmIndices(events).first())
    }

    @Test
    fun `same inputs give the same samples and events`() {
        fun run(): Pair<List<Sample>, List<SessionEvent>> {
            val route = syntheticRoute(2_000.0, 50.0) { d -> 20.0 + 5.0 * sin(d / 300.0) }
            val engine = SessionEngine(route, model, 100.0)
            val events = ArrayList<SessionEvent>()
            events.addAll(engine.start(0))
            var t = 100L
            while (t <= 60_000) {
                if (t == 30_000L) engine.pause(t)
                if (t == 35_000L) events.addAll(engine.resume(t))
                if (t % 500L == 0L) engine.onCadence(90, t)
                if (t % 10_000L == 0L) engine.onPower(150, t) else engine.onPower(180, t)
                events.addAll(engine.tick(t))
                t += 100
            }
            return engine.samples to events
        }
        val (samples1, events1) = run()
        val (samples2, events2) = run()
        assertTrue(samples1.isNotEmpty())
        assertEquals(samples1, samples2)
        assertEquals(events1, events2)
    }

    @Test
    fun `ticks with dt of zero or less and ticks while paused are ignored`() {
        val engine = SessionEngine(flatRoute(10_000.0), model, 0.0)
        engine.start(0)
        engine.onPower(200, 0)
        assertEquals(emptyList<SessionEvent>(), engine.tick(0)) // dt = 0
        assertEquals(emptyList<SessionEvent>(), engine.tick(-100)) // dt < 0
        assertEquals(0L, engine.state.movingTimeMs)
        ride(engine, 200, 100, 1_000)
        assertEquals(1_000, engine.state.movingTimeMs)
        engine.pause(1_000)
        assertEquals(emptyList<SessionEvent>(), engine.tick(2_000))
        assertEquals(1_000, engine.state.movingTimeMs)
    }

    private fun imageKmIndices(events: List<SessionEvent>): List<Int> =
        events.filterIsInstance<SessionEvent.ImageDue>().map { it.kmIndex }
}

class SessionConfigValidationTest {
    @org.junit.Test(expected = IllegalArgumentException::class)
    fun difficultyAbove200IsRejected() {
        SessionConfig(difficultyPercent = 250)
    }

    @org.junit.Test(expected = IllegalArgumentException::class)
    fun nonPositiveImageStepIsRejected() {
        SessionConfig(imageEveryKm = 0.0)
    }
}
