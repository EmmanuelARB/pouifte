package app.pouifte.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import app.pouifte.PouifteApp
import app.pouifte.R
import app.pouifte.data.KeysStore
import app.pouifte.data.MbtilesWriter
import app.pouifte.data.StoredImage
import app.pouifte.data.saveImages
import app.pouifte.data.TripRepository
import app.pouifte.data.TripStatus
import app.pouifte.domain.map.LonLat
import app.pouifte.domain.route.GeoPoint
import app.pouifte.domain.trip.MapillaryImages
import app.pouifte.domain.trip.OrsRouter
import app.pouifte.domain.trip.PhotonGeocoder
import app.pouifte.domain.trip.PreparedTrip
import app.pouifte.domain.trip.PrepPhase
import app.pouifte.domain.trip.ProtomapsBuilds
import app.pouifte.domain.trip.TripPreparer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Prepares one trip in the foreground (type dataSync): routing, corridor, offline map extraction
 * into MBTiles, places, images. The trip row goes DRAFT -> PREPARING -> READY, or back to DRAFT
 * with an error notification. Runs even if the screen is closed; the BLE session service will
 * follow the same pattern.
 */
class TripPrepareService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val tripId = intent?.getLongExtra(EXTRA_TRIP_ID, -1L) ?: -1L
        if (tripId <= 0L) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(getString(R.string.prep_notification_initial)))
        // A second tap while this trip is being prepared must change nothing: two runs would fight
        // over the MBTiles file ("database is locked") and the loser used to stop the service,
        // cancelling the run that was working.
        if (!preparing.add(tripId)) return START_NOT_STICKY
        scope.launch {
            try {
                prepare(tripId)
            } finally {
                preparing.remove(tripId)
                PreparationProgress.clear(tripId)
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun prepare(tripId: Long) {
        val repository = (applicationContext as PouifteApp).tripRepository
        val keysStore = (applicationContext as PouifteApp).keysStore
        val trip = repository.get(tripId)
        if (trip == null) {
            stopSelf()
            return
        }
        repository.updateStatus(tripId, TripStatus.PREPARING)
        PreparationProgress.set(tripId, getString(R.string.prep_progress_starting))

        val keys = keysStore.load()
        if (keys == null) {
            fail(repository, tripId, getString(R.string.prep_error_no_keys))
            return
        }
        val waypoints = repository.waypoints(tripId).sortedBy { it.indexInTrip }
        if (waypoints.size < 2) {
            fail(repository, tripId, getString(R.string.prep_error_no_waypoints))
            return
        }

        var writer: MbtilesWriter? = null
        try {
            val file = repository.files.mapFile(tripId)
            file.parentFile?.mkdirs()

            // Resumable preparation: files on disk are the state.
            val existingRoute = repository.files.loadRoute(tripId)
            val presentTiles = repository.files.presentTileIds(tripId)
            val existingPlaces = repository.files.loadPlaces(tripId)
            val hadImages = java.io.File(repository.files.dir(tripId), "images.json").exists()
            if (presentTiles.isNotEmpty() || existingRoute != null) {
                Log.i(TAG, "resuming: route=${existingRoute != null} tiles=${presentTiles.size} places=${existingPlaces.size} images=$hadImages")
            }
            writer = MbtilesWriter(file.absolutePath)

            val imageStepKm = (applicationContext as PouifteApp).settings.imageStepKm()
            var buildUrl: String? = null
            var bounds: String? = null
            var streamedTiles = 0
            val preparer = TripPreparer(
                existingRoute = existingRoute,
                tileFilter = { wanted -> java.util.TreeSet(wanted.filterNot { it in presentTiles }) },
                skipPlaces = true, // decoded from the archive below, see PlacesFromArchive
                existingPlaces = existingPlaces,
                skipImages = hadImages,
                imageStepKm = imageStepKm,
                routeLegs = {
                    OrsRouter.route(
                        waypoints.map { GeoPoint(it.lat, it.lon) },
                        keys.orsApiKey,
                    )
                },
                buildUrl = { ProtomapsBuilds.latestBuildUrl().also { buildUrl = it } },
                searchImages = { point: LonLat, _ ->
                    MapillaryImages.searchAt(point.lat, point.lon, keys.mapillaryToken)
                },
                onProgress = { phase, done, total ->
                    updateNotification(tripId, phase, done, total)
                },
                onTile = { _, (z, x, y), bytes ->
                    writer!!.insert(z, x, y, bytes)
                    streamedTiles++
                },
            )
            val prepared = withContext(Dispatchers.IO) { preparer.prepare() }
            bounds = prepared.bounds

            writer.metadata(
                mapOf(
                    "name" to trip.name,
                    "format" to "pbf",
                    "minzoom" to "0",
                    "maxzoom" to "14",
                    "bounds" to bounds,
                    "json" to prepared.mapMetadataJson,
                    "attribution" to "© OpenStreetMap contributors, Protomaps",
                ),
            )
            writer.finish()
            writer = null

            repository.files.saveRoute(tripId, prepared.route)
            // Places come from the finished archive, so a resumed run still gets every town.
            val places = app.pouifte.data.PlacesFromArchive.read(tripId, repository.files, prepared.route)
            repository.files.savePlaces(tripId, places)
            saveImages(
                this,
                tripId,
                prepared.images.mapNotNull { km ->
                    km.choice?.let { c ->
                        StoredImage(
                            kmIndex = km.kmIndex,
                            imageId = c.image.id,
                            kind = c.kind.name,
                            isPano = c.image.isPano,
                            compassDeg = c.image.computedCompassDeg ?: c.image.compassDeg,
                            lat = c.image.lat,
                            lon = c.image.lon,
                            stepKm = imageStepKm,
                        )
                    }
                },
            )
            runCatching { app.pouifte.data.LowZoomFill.ensure(repository.files, tripId, prepared.route) }
                .onFailure { Log.w(TAG, "low zoom fill skipped: ${it.message}") }
            val buildKey = buildUrl?.substringAfterLast('/') ?: ""
            repository.setPrepared(tripId, prepared.route.lengthM, prepared.route.profile.ascentM, buildKey)
            notifyDone(trip.name, prepared)
            Log.i(TAG, "prepared trip $tripId: ${prepared.route.lengthM} m, ${prepared.corridorTiles} tiles")
        } catch (t: Throwable) {
            // Keep what was already stored: relaunching the preparation resumes from there
            // instead of downloading the corridor again.
            writer?.abort()
            val kept = repository.files.presentTileIds(tripId).size
            Log.e(TAG, "preparation of trip $tripId failed after $kept tiles, kept for resume", t)
            fail(
                repository,
                tripId,
                getString(
                    R.string.prep_error_interrupted,
                    t.message ?: t.javaClass.simpleName,
                    kept,
                ),
            )
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun fail(repository: TripRepository, tripId: Long, message: String) {
        repository.updateStatus(tripId, TripStatus.DRAFT)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(
            FAILED_ID,
            notification(message),
        )
    }

    private fun updateNotification(tripId: Long, phase: PrepPhase, done: Int, total: Int) {
        val text = when (phase) {
            PrepPhase.ROUTING -> getString(R.string.prep_phase_routing)
            PrepPhase.CORRIDOR -> getString(R.string.prep_phase_corridor)
            PrepPhase.PLAN -> getString(R.string.prep_phase_plan)
            PrepPhase.TILES -> getString(R.string.prep_phase_tiles, done, total)
            PrepPhase.PLACES -> getString(R.string.prep_phase_places)
            PrepPhase.IMAGES -> getString(R.string.prep_phase_images, done, total)
            PrepPhase.DONE -> getString(R.string.prep_phase_done)
        }
        PreparationProgress.set(
            tripId,
            text.removeSuffix("…").removeSuffix("."),
            if (total > 0 && (phase == PrepPhase.TILES || phase == PrepPhase.IMAGES)) done.toFloat() / total else null,
        )
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text))
    }

    private fun notifyDone(name: String, prepared: PreparedTrip) {
        getSystemService(NotificationManager::class.java).notify(
            DONE_ID,
            notification(
                getString(
                    R.string.prep_done_notification,
                    name,
                    prepared.route.lengthM / 1000,
                    prepared.corridorTiles,
                ),
            ),
        )
    }

    private fun notification(text: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.prep_channel_name), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        return builder
            .setContentTitle("Pouifte")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mapmode)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TripPrepareService"
        private const val CHANNEL_ID = "trip_preparation"
        private const val NOTIFICATION_ID = 20
        private const val DONE_ID = 21
        private const val FAILED_ID = 22
        const val EXTRA_TRIP_ID = "tripId"

        /** Trips being prepared right now, one run per trip. */
        private val preparing = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

        fun start(context: Context, tripId: Long) {
            val intent = Intent(context, TripPrepareService::class.java)
                .putExtra(EXTRA_TRIP_ID, tripId)
            context.startForegroundService(intent)
        }
    }
}
