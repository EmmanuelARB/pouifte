package app.pouifte.ui.session

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.pouifte.session.SessionUiState
import app.pouifte.ui.components.ElevationProfile
import app.pouifte.ui.theme.MapColors
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Zones
import androidx.compose.ui.graphics.toArgb
import app.pouifte.ui.workout.StepCountdown
import app.pouifte.ui.workout.WorkoutPanel
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point

private object Scrim {
    val medium = Color(0x99000000)
    val strong = Color(0xCC000000)
}

private const val SESSION_ZOOM = 17.0
private const val SESSION_TILT = 60.0

/**
 * The ride screen, in the order the specification asks for: numbers, map with the route, street
 * image, elevation strip. Camera: zoom 17 / tilt 60°, the view the rider chose in spike 02.
 */
@Composable
fun SessionScreen(
    state: SessionUiState,
    pip: Boolean,
    onEnterPip: () -> Unit,
    onBegin: () -> Unit,
    onRescan: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
    onApplyThreshold: (profileId: Long, issue: app.pouifte.domain.workout.ThresholdIssue, value: Int) -> Unit,
    onClose: () -> Unit,
) {
    if (state.finished) {
        SessionSummaryScreen(state, onApply = onApplyThreshold, onClose = onClose)
        return
    }
    if (state.lobby) {
        WakeUpScreen(state, onBegin = onBegin, onRescan = onRescan, onCancel = onEnd)
        return
    }
    if (pip) {
        PipLayout(state)
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            RouteMap(state)
            Cyclist3D(state.cadenceRpm, state.running, state.riderFemale)
            Column(Modifier.align(Alignment.TopStart)) {
                state.workout?.let { w ->
                    WorkoutPanel(w, state.ftpW, state.workoutElapsedS, state.powerW, state.cadenceRpm, state.workoutDone, Modifier.fillMaxWidth(0.55f))
                }
                NumbersOverlay(state)
            }
            if (state.running) {
                state.workout?.let { w ->
                    StepCountdown(w, state.ftpW, state.workoutElapsedS, Modifier.align(Alignment.Center))
                }
            }
            if (!state.running) {
                Text(
                    if (state.autoPaused) "En pause : pédale pour reprendre" else "En pause",
                    Modifier.align(Alignment.Center).background(Scrim.strong, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    color = Color.White,
                )
            }
        }
        StreetImageStrip(state)
        ElevationStrip(state)
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.running) {
                OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) { Text("Pause") }
            } else {
                Button(onClick = onResume, modifier = Modifier.weight(1f)) { Text("Reprendre") }
            }
            OutlinedButton(onClick = onEnterPip) { Text("Petite fenêtre") }
            Button(onClick = onEnd, modifier = Modifier.weight(1f)) { Text("Terminer") }
        }
    }
}

/**
 * Floating-window layout (PiP windows are not interactive, pause/end stay in the notification):
 * the map with the cyclist, and the three numbers that matter at a glance.
 */
@Composable
private fun PipLayout(state: SessionUiState) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        RouteMap(state)
        Cyclist3D(state.cadenceRpm, state.running, state.riderFemale, heightFraction = 0.30f)
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Scrim.medium).padding(4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Text("%d W".format(state.powerW), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            val targetW = state.workout?.let { w ->
                app.pouifte.domain.workout.WorkoutRunner(w, state.ftpW).at(state.workoutElapsedS)?.targetW
            }
            if (targetW != null) {
                Text("→ $targetW W", color = Zones.hr(3), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            } else {
                Text("%.1f %%".format(state.gradePercent), color = Color.White, fontSize = 18.sp)
            }
            Text("%.0f km".format(state.tripRemainingKm), color = Color.White, fontSize = 18.sp)
        }
        if (state.running) {
            state.workout?.let { w ->
                StepCountdown(w, state.ftpW, state.workoutElapsedS, Modifier.align(Alignment.Center), compact = true)
            }
        }
        if (!state.running) {
            Text(
                "Pause", Modifier.align(Alignment.TopCenter).background(Scrim.strong).padding(4.dp),
                color = Color.White, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun NumbersOverlay(state: SessionUiState, modifier: Modifier = Modifier) {
    Card(
        modifier.padding(6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Text("%d W".format(state.powerW), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Vitesse %.1f km/h".format(state.speedKmh), fontSize = 12.sp)
            Text(
                "Cadence " + (state.cadenceRpm?.let { "$it rpm" } ?: "—"),
                fontSize = 12.sp,
            )
            Text(
                "Pente %.1f %%  (trainer %.1f %%)".format(state.gradePercent, state.trainerGradePercent),
                fontSize = 12.sp,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.heartRateBpm?.let { "$it bpm" } ?: "— bpm",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PouifteTheme.colors.danger,
                )
                state.hrZoneLabel?.let {
                    Text("  $it", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            Text("%.0f kcal".format(state.caloriesKcal), fontSize = 12.sp)
            Text("Séance %.2f km · %d min".format(state.sessionKm, state.movingTimeS / 60), fontSize = 12.sp)
            Text(
                "Voyage %.0f / %.0f km (reste %.0f)".format(
                    state.tripDoneKm, state.tripTotalKm, state.tripRemainingKm,
                ),
                fontSize = 12.sp,
            )
            state.nearestPlace?.let { Text(it, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
            Text(state.linkState, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(state.hrLinkState, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(state.cadenceLinkState, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Offline map of the trip, camera pinned behind the rider at the validated session view. */
@Composable
private fun RouteMap(state: SessionUiState) {
    val mapPath = state.mapPath ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    val mapView = remember { MapView(context) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val riderSource = remember { mutableStateOf<GeoJsonSource?>(null) }
    var styleLoaded by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        mapView.onCreate(null)
        onDispose { mapView.onDestroy() }
    }

    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

    LaunchedEffect(mapPath) {
        mapView.getMapAsync { m ->
            map = m
            val styleJson = context.assets.open("style.json").bufferedReader().readText()
                .replace("__TILES_URL__", "mbtiles://$mapPath")
            m.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                state.routeGeoJson?.let { geoJson ->
                    style.addSource(GeoJsonSource("route", geoJson))
                    style.addLayer(
                        LineLayer("route-line", "route").withProperties(lineColor(MapColors.route.toArgb()), lineWidth(5f)),
                    )
                }
                // The rider itself is the Cyclist3D overlay; this invisible-sized dot only keeps
                // the source alive for the position updates.
                val source = GeoJsonSource("rider")
                style.addSource(source)
                style.addLayer(
                    CircleLayer("rider-dot", "rider").withProperties(
                        circleRadius(3f),
                        circleColor(MapColors.rider.toArgb()),
                    ),
                )
                riderSource.value = source
                styleLoaded = true
            }
        }
    }

    // Camera follows the rider: re-runs when the style is ready (initial framing) and on every
    // position update. Keyed on the style flag too, otherwise a session that starts standing still
    // would stay at the world view.
    LaunchedEffect(styleLoaded, state.riderLat, state.riderLon, state.headingDeg) {
        if (!styleLoaded) return@LaunchedEffect
        val m = map ?: return@LaunchedEffect
        val p = riderPosition(state) ?: return@LaunchedEffect
        riderSource.value?.setGeoJson(Point.fromLngLat(p.longitude, p.latitude))
        m.moveCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(p).zoom(SESSION_ZOOM).tilt(SESSION_TILT).bearing(state.headingDeg)
                    .padding(0.0, mapView.height * 0.30, 0.0, 0.0)
                    .build(),
            ),
        )
    }
}

/** Current position/heading, produced by the service from the frozen route. */
private fun riderPosition(state: SessionUiState): LatLng? =
    state.riderLat?.let { lat -> state.riderLon?.let { lon -> LatLng(lat, lon) } }

@Composable
private fun StreetImageStrip(state: SessionUiState) {
    val bytes = state.imageBytes
    Box(Modifier.fillMaxWidth().height(160.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        if (bytes != null) {
            val bitmap = remember(bytes) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "Image de rue",
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            Text(
                "Image de rue : en attente",
                Modifier.align(Alignment.Center),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        state.imageKmIndex?.let { km ->
            Text(
                "km $km · © Mapillary contributors, CC BY-SA",
                Modifier.align(Alignment.BottomStart).background(Scrim.medium).padding(4.dp),
                color = Color.White,
                fontSize = 11.sp,
            )
        }
    }
}

/** Elevation profile of the whole trip with the rider's position marked. */
@Composable
private fun ElevationStrip(state: SessionUiState) {
    val elevations = state.profileElevations ?: return
    val progress = if (state.tripTotalKm > 0) (state.tripDoneKm / state.tripTotalKm).toFloat() else 0f
    ElevationProfile(elevations, progress, Modifier.background(PouifteTheme.colors.chartBackground), height = 64.dp)
}
