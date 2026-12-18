package app.pouifte.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import app.pouifte.MainActivity
import app.pouifte.PouifteApp
import app.pouifte.R
import app.pouifte.data.SessionEntity
import app.pouifte.data.SessionSampleEntity
import app.pouifte.data.TripStatus
import app.pouifte.data.StoredImage
import app.pouifte.session.MIN_SESSION_M
import app.pouifte.session.MIN_SESSION_S
import app.pouifte.data.cropPanoForward
import app.pouifte.data.loadImages
import app.pouifte.domain.imagery.panoForwardCrop
import app.pouifte.domain.route.FrozenRoute
import app.pouifte.domain.fit.FitActivityWriter
import app.pouifte.domain.hr.HrZones
import app.pouifte.domain.physics.Energy
import app.pouifte.domain.fit.FitSample
import app.pouifte.domain.fit.FitSummary
import app.pouifte.domain.physics.Bike
import app.pouifte.domain.physics.Position
import app.pouifte.domain.physics.RideModel
import app.pouifte.domain.physics.Rider
import app.pouifte.domain.route.PlaceIndex
import app.pouifte.domain.session.SessionConfig
import app.pouifte.domain.workout.PowerHrSample
import app.pouifte.domain.workout.ThresholdCheck
import app.pouifte.domain.workout.WorkoutCatalog
import app.pouifte.domain.workout.WorkoutDifficulty
import app.pouifte.session.RideCharts
import app.pouifte.session.SessionResult
import app.pouifte.ui.currentLang
import app.pouifte.domain.workout.WorkoutRunner
import app.pouifte.domain.session.SessionEngine
import app.pouifte.domain.session.SessionEvent
import app.pouifte.domain.trip.MapillaryImages
import app.pouifte.session.LinkState
import app.pouifte.session.LinkStatus
import app.pouifte.session.SessionState
import app.pouifte.trainer.CadenceConnection
import app.pouifte.trainer.HeartRateConnection
import app.pouifte.trainer.TrainerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.time.Instant
import kotlin.math.roundToInt

/**
 * A ride in progress: BLE link to the trainer, the domain session engine, the on-screen state.
 * Foreground service of type connectedDevice so Android keeps the Bluetooth link alive with the
 * screen off (requirement of the specification).
 */
class SessionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tickLoop: Job? = null
    private var trainer: TrainerConnection? = null
    private var heartRate: HeartRateConnection? = null
    private var cadenceSensor: CadenceConnection? = null
    private var lastSensorCadenceMs = 0L

    // Training mode (ERG): the trainer is held at target watts instead of simulating the grade.
    private var workoutRunner: WorkoutRunner? = null
    private var workoutId: String? = null
    private var workoutDifficulty = WorkoutDifficulty.NORMAL
    private var workoutOver = false
    private var lastTargetW = -1
    private var lastTargetSentMs = 0L
    private var lastGradeCommand = 0.0

    // Training mode stops by itself when the rider stops pedalling (0 W), and restarts when he does.
    private var lastRawPowerW = 0
    private var lastRawPowerMs = 0L
    private var autoPaused = false
    private var zeroSinceMs: Long? = null
    private var pedallingSinceMs: Long? = null
    private var maxHeartRateBpm = 0
    private var engine: SessionEngine? = null
    private var tripId = 0L
    private var profileId = 0L
    private var sessionId = 0L
    private var startedAtMs = 0L
    private var mapillaryToken: String? = null
    private var imagesByKm = mapOf<Int, StoredImage>()
    private var statusBeforeRide = TripStatus.READY
    private var imageRoute: FrozenRoute? = null
    private var placeIndex: PlaceIndex? = null
    private var prefetchKm: Int? = null

    private val app get() = application as PouifteApp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                tripId = intent.getLongExtra(EXTRA_TRIP_ID, 0L)
                profileId = intent.getLongExtra(EXTRA_PROFILE_ID, 0L)
                workoutId = intent.getStringExtra(EXTRA_WORKOUT_ID)?.takeIf { it.isNotEmpty() }
                workoutDifficulty = WorkoutDifficulty.fromKey(intent.getStringExtra(EXTRA_WORKOUT_DIFFICULTY))
                if (tripId <= 0L || profileId <= 0L) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundSafely()
                scope.launch { startSession() }
            }
            ACTION_BEGIN -> scope.launch { beginRide() }
            ACTION_RESCAN -> rescan()
            ACTION_PAUSE -> if (!SessionState.flow.value.lobby) { autoPaused = false; pause() }
            ACTION_RESUME -> if (!SessionState.flow.value.lobby) resume()
            ACTION_END -> scope.launch {
                if (SessionState.flow.value.lobby) cancelLobby() else endSession()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundSafely() {
        val notification = notificationBuilder(getString(R.string.svc_connecting_to_trainer)).build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private suspend fun startSession() {
        val trip = app.tripRepository.get(tripId)
        val profile = app.database.profileDao().getById(profileId)
        val route = app.tripRepository.files.loadRoute(tripId)
        if (trip == null || profile == null || route == null) {
            notifyFailure(getString(R.string.svc_trip_or_profile_missing))
            stopSelf()
            return
        }
        workoutRunner = null
        workoutOver = false
        lastTargetW = -1
        workoutId?.let { id ->
            val workout = WorkoutCatalog.byId(id, applicationContext.currentLang())
                ?.withDifficulty(workoutDifficulty)
            if (workout == null || (profile.ftpW <= 0 && !workout.isFtpTest)) {
                notifyFailure(getString(R.string.svc_workout_needs_ftp))
                stopSelf()
                return
            }
            workoutRunner = WorkoutRunner(workout, profile.ftpW)
        }
        mapillaryToken = app.keysStore.load()?.mapillaryToken
        val storedImages = loadImages(this, tripId)
        imagesByKm = storedImages.associateBy { it.kmIndex }
        imageRoute = route
        val imageStepKm = storedImages.firstOrNull()?.stepKm ?: 1.0
        placeIndex = PlaceIndex(app.tripRepository.files.loadPlaces(tripId))

        val model = RideModel(
            Rider(profile.riderMassKg, profile.riderHeightM),
            Bike(profile.bikeMassKg),
            Position.HOODS, // user decision 2026-12-06
        )
        val engine = SessionEngine(
            route = route,
            model = model,
            startProgressM = trip.progressM.coerceIn(0.0, route.lengthM),
            config = SessionConfig(
                difficultyPercent = profile.difficultyPercent,
                powerCorrection = profile.powerCorrection,
                imageEveryKm = imageStepKm,
            ),
        )
        this.engine = engine
        maxHeartRateBpm = profile.maxHeartRateBpm
        SessionState.reset()
        // Map data for the session screen: route polyline every 50 m and the elevation strip.
        val step = 50.0
        val routeGeoJson = buildString {
            append("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[""")
            var d = 0.0
            var first = true
            while (d <= route.lengthM) {
                val p = route.positionAt(d)
                if (!first) append(',')
                append("[%.6f,%.6f]".format(p.lon, p.lat))
                first = false
                d += step
            }
            append("]}}")
        }
        val elevations = DoubleArray((route.lengthM / step).toInt() + 1) { route.profile.elevationAt(it * step) }
        SessionState.update {
            it.copy(
                mapPath = app.tripRepository.files.mapFile(tripId).absolutePath,
                routeGeoJson = routeGeoJson,
                profileId = profileId,
                riderFemale = profile.riderFemale,
                profileElevations = elevations,
                lobby = true,
                running = false,
                workout = workoutRunner?.workout,
                ftpW = profile.ftpW,
                tripTotalKm = route.lengthM / 1000,
                tripDoneKm = engine.state.progressM / 1000,
                tripRemainingKm = (route.lengthM - engine.state.progressM) / 1000,
                trainerLink = LinkState(LinkStatus.SEARCHING, getString(R.string.svc_link_searching_trainer)),
            )
        }

        trainer = TrainerConnection(
            context = applicationContext,
            onPower = { watts, cadence, tMs ->
                engine.onPower(watts, tMs)
                lastRawPowerW = watts
                lastRawPowerMs = tMs
                // A dedicated cadence sensor wins over the trainer's own value while it reports.
                val sensorActive = tMs - lastSensorCadenceMs < SENSOR_PRIORITY_MS
                if (cadence != null && !sensorActive) engine.onCadence(cadence, tMs)
            },
            onLinkState = { state -> SessionState.update { it.copy(trainerLink = state) } },
        ).also { it.startScan() }

        // Cardio strap: independent link, a missing strap must never disturb the ride.
        heartRate = HeartRateConnection(
            context = applicationContext,
            onHeartRate = { bpm, tMs ->
                engine.onHeartRate(bpm, tMs)
                SessionState.update {
                    it.copy(
                        heartRateBpm = bpm,
                        hrZoneLabel = HrZones.zoneFor(bpm, maxHeartRateBpm)?.label,
                    )
                }
            },
            onLinkState = { state -> SessionState.update { it.copy(hrLink = state) } },
        ).also { it.startScan() }

        // Cadence sensor (BLE CSC): optional, like the strap.
        cadenceSensor = CadenceConnection(
            context = applicationContext,
            onCadence = { rpm, tMs ->
                lastSensorCadenceMs = tMs
                engine.onCadence(rpm, tMs)
            },
            onLinkState = { state -> SessionState.update { it.copy(cadenceLink = state) } },
        ).also { it.startScan() }

        updateNotification()
    }

    /** "Commencer" on the wake-up screen: the session row exists from here, the engine starts. */
    private suspend fun beginRide() {
        val engine = engine ?: return
        if (!SessionState.flow.value.lobby || tickLoop != null) return
        startedAtMs = System.currentTimeMillis()
        sessionId = app.database.sessionDao().insert(
            SessionEntity(
                tripId = tripId,
                profileId = profileId,
                startedAtMs = startedAtMs,
                endedAtMs = null,
                movingTimeS = 0,
                startProgressM = engine.state.progressM,
                endProgressM = engine.state.progressM,
                distanceM = 0.0,
                avgPowerW = 0,
                maxPowerW = 0,
                energyKj = 0.0,
                ascentM = 0.0,
                trainerName = "Xplova Noza S",
                workoutId = workoutId,
            ),
        )
        statusBeforeRide = app.tripRepository.get(tripId)?.let { TripStatus.fromString(it.status) } ?: TripStatus.READY
        app.tripRepository.updateStatus(tripId, TripStatus.FROZEN)
        SessionState.update { it.copy(lobby = false, running = true) }
        val events = engine.start(SystemClock.elapsedRealtime())
        handleEvents(events)
        // The engine only announces the next km: show the image of the place where the ride starts.
        val stepM = (imagesByKm.values.firstOrNull()?.stepKm ?: 1.0) * 1000.0
        val startKm = Math.round(engine.state.progressM / stepM).toInt()
        val firstKm = imagesByKm.keys.filter { it <= startKm }.maxOrNull() ?: imagesByKm.keys.minOrNull()
        if (firstKm != null) scope.launch { loadImageForKm(firstKm) }
        tickLoop = scope.launch { tick() }
        updateNotification()
    }

    /** Wake-up screen, "Relancer la recherche": only the devices that are not connected yet. */
    private fun rescan() {
        val state = SessionState.flow.value
        if (!state.lobby) return
        if (!state.trainerConnected) trainer?.let { it.disconnect(); it.startScan() }
        if (!state.hrConnected) heartRate?.let { it.disconnect(); it.startScan() }
        if (!state.cadenceConnected) cadenceSensor?.let { it.disconnect(); it.startScan() }
    }

    /** Leaving the wake-up screen: nothing was recorded, just drop the links. */
    private fun cancelLobby() {
        trainer?.disconnect()
        heartRate?.disconnect()
        cadenceSensor?.disconnect()
        SessionState.reset()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun tick() {
        while (true) {
            delay(TICK_MS)
            val engine = engine ?: break
            val now = SystemClock.elapsedRealtime()
            val events = engine.tick(now)
            handleEvents(events)
            autoPauseCheck(now)
            driveWorkout(now, engine.state.movingTimeMs)
            val s = engine.state
            val places = placeIndex
            SessionState.update {
                it.copy(
                    powerW = s.powerW,
                    cadenceRpm = s.cadenceRpm,
                    speedKmh = s.speedMps * 3.6,
                    gradePercent = s.gradePercent,
                    sessionKm = s.sessionDistanceM / 1000,
                    movingTimeS = (s.movingTimeMs / 1000).toInt(),
                    tripDoneKm = s.progressM / 1000,
                    tripRemainingKm = s.remainingM / 1000,
                    nearestPlace = places?.nearest(s.progressM)?.name,
                    nextPlace = places?.next(s.progressM)?.name,
                    riderLat = s.position.lat,
                    riderLon = s.position.lon,
                    headingDeg = s.headingDeg,
                    heartRateBpm = s.heartRateBpm,
                    hrZoneLabel = s.heartRateBpm?.let {
                        HrZones.zoneFor(it, maxHeartRateBpm)?.label
                    },
                    caloriesKcal = Energy.kcalFromWorkKj(s.energyKj),
                )
            }
            updateNotification()
        }
    }

    private fun handleEvents(events: List<SessionEvent>) {
        for (event in events) {
            when (event) {
                is SessionEvent.TrainerGrade -> {
                    lastGradeCommand = event.gradePercent
                    // In a workout the trainer holds watts; the grade only moves the cyclist on screen.
                    if (workoutRunner == null || workoutOver) trainer?.setGrade(event.gradePercent)
                    SessionState.update { it.copy(trainerGradePercent = event.gradePercent) }
                }
                is SessionEvent.ImageDue -> scope.launch { loadImageForKm(event.kmIndex) }
                SessionEvent.TripFinished -> scope.launch {
                    notifyText(getString(R.string.svc_notify_trip_finished))
                }
            }
        }
    }

    /** Image of the km just reached; the previous one stays on screen until the new bytes arrive. */
    private suspend fun loadImageForKm(kmIndex: Int) {
        val token = mapillaryToken ?: return
        val image = imagesByKm[kmIndex] ?: return
        val bytes = fetchImageBytes(image, token)
        if (bytes != null) {
            SessionState.update { it.copy(imageKmIndex = kmIndex, imageBytes = bytes) }
        }
    }

    /**
     * Image bytes ready to show. A 360° panorama is fetched at 2048 px and cut to the view along the
     * road (a 90° window of a 1024 px panorama would be 256 px wide, and uncut it is a flat, blurry
     * band of sky and ground).
     */
    private suspend fun fetchImageBytes(image: StoredImage, token: String): ByteArray? =
        withContext(Dispatchers.IO) {
            runCatching {
                val size = if (image.isPano) 2048 else 1024
                val url = MapillaryImages.imageUrl(image.imageId, token, size) ?: return@runCatching null
                val bytes = URL(url).openConnection().apply {
                    setRequestProperty("User-Agent", "pouifte/0.1")
                    connectTimeout = 15_000
                    readTimeout = 20_000
                }.getInputStream().use { it.readBytes() }
                if (!image.isPano) return@runCatching bytes
                val heading = imageRoute?.headingAt(image.kmIndex * image.stepKm * 1000.0) ?: 0.0
                val crop = panoForwardCrop(image.compassDeg ?: heading, heading)
                cropPanoForward(bytes, crop) ?: bytes
            }.onFailure { Log.w(TAG, "image ${image.imageId} failed: ${it.message}") }.getOrNull()
        }

    /** Sends the current target to the trainer (on change, or every 5 s) and publishes the position. */
    private fun driveWorkout(nowMs: Long, movingMs: Long) {
        val runner = workoutRunner ?: return
        if (workoutOver) return
        val elapsedS = movingMs / 1000.0
        val position = runner.at(elapsedS)
        SessionState.update { it.copy(workoutElapsedS = elapsedS) }
        if (position == null) {
            workoutOver = true
            trainer?.setGrade(lastGradeCommand)
            SessionState.update { it.copy(workoutDone = true) }
            notifyText(getString(R.string.svc_notify_workout_done))
            return
        }
        if (position.targetW != lastTargetW || nowMs - lastTargetSentMs >= TARGET_RESEND_MS) {
            lastTargetW = position.targetW
            lastTargetSentMs = nowMs
            // Free step (FTP test effort, or unknown FTP): flat simulation, the rider sets the effort.
            if (position.targetW > 0) trainer?.setTargetPower(position.targetW) else trainer?.setGrade(0.0)
        }
    }

    /**
     * Training mode: 0 W for [AUTO_PAUSE_ZERO_MS] pauses the workout (clock, progress, trainer goes
     * easy so the restart is gentle); it resumes after [AUTO_RESUME_PEDAL_MS] above [AUTO_RESUME_W].
     * A pause the rider asked for is never undone by pedalling.
     */
    private fun autoPauseCheck(nowMs: Long) {
        if (workoutRunner == null || workoutOver || SessionState.flow.value.lobby) return
        val power = if (nowMs - lastRawPowerMs > 3_000) 0 else lastRawPowerW
        val running = SessionState.flow.value.running
        if (running) {
            zeroSinceMs = if (power <= 0) (zeroSinceMs ?: nowMs) else null
            if (zeroSinceMs?.let { nowMs - it >= AUTO_PAUSE_ZERO_MS } == true) {
                zeroSinceMs = null
                autoPaused = true
                pause()
                SessionState.update { it.copy(autoPaused = true) }
            }
        } else if (autoPaused) {
            pedallingSinceMs = if (power >= AUTO_RESUME_W) (pedallingSinceMs ?: nowMs) else null
            if (pedallingSinceMs?.let { nowMs - it >= AUTO_RESUME_PEDAL_MS } == true) {
                pedallingSinceMs = null
                resume()
            }
        }
    }

    private fun pause() {
        val engine = engine ?: return
        if (workoutRunner != null && !workoutOver) trainer?.setGrade(0.0) // easy spin while paused
        engine.pause(SystemClock.elapsedRealtime())
        SessionState.update { it.copy(running = false) }
        notifyText(getString(R.string.svc_paused))
    }

    private fun resume() {
        val engine = engine ?: return
        lastTargetSentMs = 0L // the target goes out again on the next tick
        autoPaused = false
        zeroSinceMs = null
        SessionState.update { it.copy(autoPaused = false) }
        handleEvents(engine.resume(SystemClock.elapsedRealtime()))
        SessionState.update { it.copy(running = true) }
        updateNotification()
    }

    private suspend fun endSession() {
        val engine = engine ?: return
        tickLoop?.cancel()
        val summary = engine.finish(SystemClock.elapsedRealtime())
        val sessionDao = app.database.sessionDao()
        if (summary.movingTimeS < MIN_SESSION_S && summary.distanceM < MIN_SESSION_M) {
            // Too short to mean anything (a test, a mis-tap): no session, no FIT, no progress.
            sessionDao.deleteSession(sessionId)
            app.tripRepository.updateStatus(tripId, statusBeforeRide)
            SessionState.update { it.copy(running = false, finished = true, discarded = true, result = null) }
            trainer?.disconnect()
            heartRate?.disconnect()
            cadenceSensor?.disconnect()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        sessionDao.finishSession(
            id = sessionId,
            endedAtMs = System.currentTimeMillis(),
            movingTimeS = summary.movingTimeS,
            startProgressM = summary.startProgressM,
            endProgressM = summary.endProgressM,
            distanceM = summary.distanceM,
            avgPowerW = summary.avgPowerW,
            maxPowerW = summary.maxPowerW,
            energyKj = summary.energyKj,
            ascentM = summary.ascentM,
            avgHeartRateBpm = summary.avgHeartRateBpm,
            maxHeartRateBpm = summary.maxHeartRateBpm,
            caloriesKcal = summary.caloriesKcal,
        )
        val samples = engine.samples
        samples.chunked(500).forEach { chunk ->
            sessionDao.insertSamples(
                chunk.map { s ->
                    SessionSampleEntity(
                        sessionId = sessionId, tS = s.tS, powerW = s.powerW, cadenceRpm = s.cadenceRpm,
                        speedMps = s.speedMps, distanceM = s.sessionDistanceM, progressM = s.progressM,
                        gradePercent = s.gradePercent, elevationM = s.elevationM, lat = s.lat, lon = s.lon,
                        heartRateBpm = s.heartRateBpm,
                    )
                },
            )
        }
        // Trip progress and status.
        val trip = app.tripRepository.get(tripId)
        if (trip != null) {
            val routeLength = app.tripRepository.files.loadRoute(tripId)?.lengthM ?: trip.totalDistanceM
            app.database.tripDao().updateProgress(tripId, summary.endProgressM)
            val finished = summary.endProgressM >= routeLength - 1.0
            app.tripRepository.updateStatus(
                tripId,
                if (finished) TripStatus.FINISHED else TripStatus.FROZEN,
            )
        }
        writeFitFile(summary, engine)
        val result = runCatching { evaluateRide(summary, samples) }
            .onFailure { Log.e(TAG, "threshold check failed", it) }
            .getOrNull()
        SessionState.update { it.copy(running = false, finished = true, result = result) }
        notifyText(getString(R.string.svc_session_done_km, summary.distanceM / 1000))
        trainer?.disconnect()
        heartRate?.disconnect()
        cadenceSensor?.disconnect()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * End-of-ride review: FTP test outcome, and warnings when this ride (with the recent ones of the
     * profile) suggests that the FTP or the max HR stored in the profile is off.
     */
    private suspend fun evaluateRide(
        summary: app.pouifte.domain.session.Summary,
        samples: List<app.pouifte.domain.session.Sample>,
    ): SessionResult {
        val profile = app.database.profileDao().getById(profileId)
        val lang = applicationContext.currentLang()
        val workout = workoutRunner?.workout
            ?: workoutId?.let { WorkoutCatalog.byId(it, lang)?.withDifficulty(workoutDifficulty) }
        val current = samples.map { PowerHrSample(it.tS, it.powerW, it.heartRateBpm) }
        val sessionDao = app.database.sessionDao()
        val since = System.currentTimeMillis() - HISTORY_DAYS * 86_400_000L
        val previous = sessionDao.recentFinished(profileId, sessionId, since, HISTORY_SESSIONS).map { s ->
            sessionDao.samplesForSession(s.id).map { PowerHrSample(it.tS, it.powerW, it.heartRateBpm) }
        }
        val test = workout?.let { ThresholdCheck.ftpTestResult(it, current) }
        val warnings = ThresholdCheck.evaluate(
            // The test has its own verdict: no FTP comparison on top of it.
            ftpW = if (workout?.isFtpTest == true) 0 else profile?.ftpW ?: 0,
            maxHrBpm = profile?.maxHeartRateBpm ?: 0,
            workout = workout,
            current = current,
            previous = previous,
            lang = lang,
        )
        return SessionResult(
            profileId = profileId,
            distanceKm = summary.distanceM / 1000,
            movingTimeS = summary.movingTimeS,
            avgPowerW = summary.avgPowerW,
            ftpTest = test,
            ftpTestIncomplete = workout?.isFtpTest == true && test == null,
            warnings = warnings,
            charts = rideCharts(samples),
        )
    }

    private fun rideCharts(samples: List<app.pouifte.domain.session.Sample>): RideCharts {
        val runner = workoutRunner
        return RideCharts(
            powerW = samples.map { it.powerW.toFloat() },
            targetW = runner?.let {
                samples.map { s -> runner.at(s.tS.toDouble())?.targetW?.takeIf { it > 0 }?.toFloat() ?: Float.NaN }
            },
            heartRateBpm = samples.mapNotNull { it.heartRateBpm?.toFloat() },
            cadenceRpm = samples.mapNotNull { it.cadenceRpm?.toFloat() },
        )
    }

    /** FIT export from v1 (specification): written next to the trip, shareable from the history. */
    private fun writeFitFile(summary: app.pouifte.domain.session.Summary, engine: SessionEngine) {
        runCatching {
            val start = Instant.ofEpochMilli(startedAtMs)
            val samples = engine.samples.map {
                FitSample(
                    timestamp = start.plusSeconds(it.tS.toLong()),
                    powerW = it.powerW,
                    cadenceRpm = it.cadenceRpm,
                    speedMps = it.speedMps,
                    distanceM = it.sessionDistanceM,
                    gradePercent = it.gradePercent,
                    altitudeM = it.elevationM,
                    lat = it.lat,
                    lon = it.lon,
                    heartRateBpm = it.heartRateBpm,
                )
            }
            if (samples.isEmpty()) return@runCatching
            val fit = FitActivityWriter.write(
                samples,
                FitSummary(
                    start = start,
                    end = start.plusSeconds(summary.movingTimeS.toLong()),
                    timerTimeS = summary.movingTimeS.toDouble(),
                    distanceM = summary.distanceM,
                    avgPowerW = summary.avgPowerW,
                    maxPowerW = summary.maxPowerW,
                    avgSpeedMps = if (summary.movingTimeS > 0) summary.distanceM / summary.movingTimeS else 0.0,
                    maxSpeedMps = engine.samples.maxOf { it.speedMps },
                    ascentM = summary.ascentM,
                    avgHeartRateBpm = summary.avgHeartRateBpm,
                    maxHeartRateBpm = summary.maxHeartRateBpm,
                    caloriesKcal = summary.caloriesKcal,
                    avgCadenceRpm = engine.samples.mapNotNull { it.cadenceRpm }.takeIf { it.isNotEmpty() }
                        ?.average()?.roundToInt(),
                    maxCadenceRpm = engine.samples.mapNotNull { it.cadenceRpm }.maxOrNull(),
                ),
            )
            val dir = File(filesDir, "exports").apply { mkdirs() }
            File(dir, "session-$sessionId.fit").writeBytes(fit)
        }.onFailure { Log.e(TAG, "FIT export failed", it) }
    }

    // ---- notification ----

    private fun notificationBuilder(text: String): Notification.Builder {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.svc_channel_sessions), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(action: String, label: String): Notification.Action {
            val intent = Intent(this, SessionService::class.java).setAction(action)
            val pending = PendingIntent.getService(
                this, action.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return Notification.Action.Builder(null, label, pending).build()
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder
            .setContentTitle(getString(R.string.svc_notification_title))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(action(ACTION_PAUSE, getString(R.string.svc_action_pause)))
            .addAction(action(ACTION_RESUME, getString(R.string.svc_action_resume)))
            .addAction(action(ACTION_END, getString(R.string.svc_action_end)))
    }

    private fun updateNotification() {
        val s = SessionState.flow.value
        val text = "%d W · %.1f km/h · %.0f / %.0f km".format(
            s.powerW, s.speedKmh, s.tripDoneKm, s.tripTotalKm,
        )
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notificationBuilder(text).build())
    }

    private fun notifyText(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notificationBuilder(text).build())
    }

    private fun notifyFailure(text: String) {
        getSystemService(NotificationManager::class.java).notify(
            FAILED_ID,
            Notification.Builder(this, CHANNEL_ID_FALLBACK).setContentTitle("Pouifte").setContentText(text)
                .setSmallIcon(android.R.drawable.stat_notify_error).build(),
        )
    }

    override fun onDestroy() {
        trainer?.disconnect()
        heartRate?.disconnect()
        cadenceSensor?.disconnect()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SessionService"
        private const val CHANNEL_ID = "session"
        private const val CHANNEL_ID_FALLBACK = "session"
        private const val NOTIFICATION_ID = 10
        private const val FAILED_ID = 11
        private const val TICK_MS = 200L
        private const val HISTORY_DAYS = 60L
        private const val HISTORY_SESSIONS = 10
        private const val SENSOR_PRIORITY_MS = 3_000L
        private const val TARGET_RESEND_MS = 5_000L
        private const val AUTO_PAUSE_ZERO_MS = 3_000L
        private const val AUTO_RESUME_PEDAL_MS = 1_000L
        private const val AUTO_RESUME_W = 15
        const val ACTION_START = "app.pouifte.START_SESSION"
        const val ACTION_BEGIN = "app.pouifte.BEGIN_RIDE"
        const val ACTION_RESCAN = "app.pouifte.RESCAN_DEVICES"
        const val ACTION_PAUSE = "app.pouifte.PAUSE_SESSION"
        const val ACTION_RESUME = "app.pouifte.RESUME_SESSION"
        const val ACTION_END = "app.pouifte.END_SESSION"
        const val EXTRA_TRIP_ID = "tripId"
        const val EXTRA_PROFILE_ID = "profileId"
        const val EXTRA_WORKOUT_ID = "workoutId"
        const val EXTRA_WORKOUT_DIFFICULTY = "workoutDifficulty"

        fun start(
            context: Context,
            tripId: Long,
            profileId: Long,
            workoutId: String? = null,
            workoutDifficulty: WorkoutDifficulty = WorkoutDifficulty.NORMAL,
        ) {
            context.startForegroundService(
                Intent(context, SessionService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_TRIP_ID, tripId)
                    .putExtra(EXTRA_PROFILE_ID, profileId)
                    .putExtra(EXTRA_WORKOUT_ID, workoutId ?: "")
                    .putExtra(EXTRA_WORKOUT_DIFFICULTY, workoutDifficulty.key),
            )
        }

        fun command(context: Context, action: String) {
            context.startService(Intent(context, SessionService::class.java).setAction(action))
        }
    }
}
