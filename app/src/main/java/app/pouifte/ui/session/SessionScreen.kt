package app.pouifte.ui.session

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.Image as ImageIcon
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.pouifte.R
import app.pouifte.data.RideLayoutPrefs
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.viewinterop.AndroidView
import app.pouifte.domain.workout.Workout
import app.pouifte.domain.workout.WorkoutRunner
import app.pouifte.session.LinkState
import app.pouifte.session.LinkStatus
import app.pouifte.session.SessionUiState
import app.pouifte.ui.components.ElevationProfile
import app.pouifte.ui.theme.DarkSurface
import app.pouifte.ui.theme.MapColors
import app.pouifte.ui.theme.Numerals
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Spacing
import app.pouifte.ui.theme.Zones
import app.pouifte.ui.workout.COUNTDOWN_S
import app.pouifte.ui.workout.StepCountdown
import app.pouifte.ui.workout.WorkoutPanel
import androidx.compose.ui.layout.onSizeChanged
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconPitchAlignment
import org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment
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
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point

private const val SESSION_ZOOM = 17.0
private const val CYCLIST_FRAMES = 24
private const val SESSION_TILT = 60.0

/** Without a touch on the map for this long, the camera goes back to the rider. */
private const val EXPLORE_TIMEOUT_MS = 20_000L

/** Live numbers change every second: short fades/slides, cheap enough to run continuously. */
private const val NUMBER_MS = 150

/** Panels appearing or disappearing over the map: a little slower so they read as overlays. */
private const val PANEL_MS = 250

/** Dark scrims over the map and the street image. */
private object Scrim {
    val medium = Color(0x99000000)
    val strong = Color(0xCC000000)
}

/**
 * The ride screen: a dark dashboard (link pills, power, speed/cadence/heart rate/grade, trip
 * figures) beside the map with the route and the 3D cyclist, the street image, the elevation
 * profile and the controls. Camera: zoom 17 / tilt 60°, the view the rider chose in spike 02.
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
    DarkSurface {
        if (pip) {
            PipLayout(state)
        } else {
            RideLayout(state, onEnterPip, onPause, onResume, onEnd)
        }
    }
}

@Composable
private fun RideLayout(
    state: SessionUiState,
    onEnterPip: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
) {
    // The whole ride dashboard (dp and sp alike) is drawn at RIDE_UI_SCALE of the normal size, which
    // leaves more room to the map. Wrapping the density keeps every proportion identical.
    val density = LocalDensity.current
    val scaled = remember(density) { Density(density.density * RIDE_UI_SCALE, density.fontScale) }
    // Street image: shown or not, and its size (width beside the map / height under it), adjustable by dragging.
    // Remembered per profile: loaded once, saved when a drag ends or the image is toggled.
    val settings = (LocalContext.current.applicationContext as app.pouifte.PouifteApp).settings
    val saveScope = rememberCoroutineScope()
    val defaults = remember { RideLayoutPrefs() }
    var imageShown by remember { mutableStateOf(defaults.imageShown) }
    var imageWidthDp by remember { mutableStateOf(defaults.imageWidthDp) }
    var panelWidthDp by remember { mutableStateOf(defaults.panelWidthDp) }
    var imageHeightDp by remember { mutableStateOf(defaults.imageHeightDp) }
    var panelVertical by remember { mutableStateOf(defaults.panelVertical) }
    LaunchedEffect(state.profileId) {
        if (state.profileId <= 0L) return@LaunchedEffect
        val saved = settings.rideLayout(state.profileId)
        imageShown = saved.imageShown
        imageWidthDp = saved.imageWidthDp
        panelWidthDp = saved.panelWidthDp
        imageHeightDp = saved.imageHeightDp
        panelVertical = saved.panelVertical
    }
    fun saveLayout(shown: Boolean = imageShown, vertical: Boolean = panelVertical) {
        if (state.profileId <= 0L) return
        val layout = RideLayoutPrefs(panelWidthDp, imageWidthDp, imageHeightDp, shown, vertical)
        saveScope.launch { settings.setRideLayout(state.profileId, layout) }
    }
    CompositionLocalProvider(LocalDensity provides scaled) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        if (maxWidth > maxHeight) {
            // Wide layout: numbers in a band across the top, then the map at full width, so no
            // column of stretched tiles is left half empty beside it.
            Column(Modifier.fillMaxSize()) {
                NumbersBand(state, Modifier.fillMaxWidth().height(148.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    // Training: the workout panel is a column left of the map, resizable like the image.
                    state.workout?.takeIf { panelVertical }?.let { w ->
                        WorkoutPanel(
                            w, state.ftpW, state.workoutElapsedS, state.powerW, state.cadenceRpm, state.workoutDone,
                            Modifier.width(panelWidthDp.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                            vertical = true,
                        )
                        ResizeHandle(vertical = true, onDrag = { panelWidthDp = (panelWidthDp + it).coerceIn(PANEL_MIN_DP, PANEL_MAX_DP) }, onDone = { saveLayout() })
                    }
                    MapArea(state, Modifier.weight(1f).fillMaxHeight(), workoutOverlay = !panelVertical)
                    if (imageShown) {
                        ResizeHandle(vertical = true, onDrag = { imageWidthDp = (imageWidthDp - it).coerceIn(IMAGE_MIN_DP, IMAGE_MAX_DP) }, onDone = { saveLayout() })
                        StreetImageStrip(
                            state, Modifier.width(imageWidthDp.dp).fillMaxHeight(),
                            onHide = { imageShown = false; saveLayout(false) },
                        )
                    }
                }
                ElevationStrip(state)
                Controls(
                    state, onEnterPip, onPause, onResume, onEnd, showLinks = true,
                    imageShown = imageShown, onToggleImage = { imageShown = !imageShown; saveLayout(imageShown) },
                    panelVertical = panelVertical,
                    onTogglePanel = if (state.workout != null) {
                        { panelVertical = !panelVertical; saveLayout(vertical = panelVertical) }
                    } else null,
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                NumbersStrip(state)
                MapArea(state, Modifier.weight(1f).fillMaxWidth())
                if (imageShown) {
                    ResizeHandle(vertical = false, onDrag = { imageHeightDp = (imageHeightDp - it).coerceIn(IMAGE_MIN_DP, IMAGE_MAX_DP) }, onDone = { saveLayout() })
                    StreetImageStrip(
                        state, Modifier.fillMaxWidth().height(imageHeightDp.dp),
                        onHide = { imageShown = false; saveLayout(false) },
                    )
                }
                ElevationStrip(state)
                Controls(
                    state, onEnterPip, onPause, onResume, onEnd,
                    imageShown = imageShown, onToggleImage = { imageShown = !imageShown; saveLayout(imageShown) },
                )
            }
        }
    }
    }
}

/** Street image sizes (dp at the ride scale): small by default, the rider drags the handle to resize. */
private const val PANEL_MIN_DP = 180f
private const val PANEL_MAX_DP = 700f
private const val IMAGE_MIN_DP = 80f
private const val IMAGE_MAX_DP = 600f

/**
 * Grip between the map and the street image. Dragging it towards the map grows the image;
 * [onDrag] gets the movement in dp (positive = towards the right / the bottom).
 */
@Composable
private fun ResizeHandle(vertical: Boolean, onDrag: (Float) -> Unit, onDone: () -> Unit) {
    val density = LocalDensity.current.density
    val state = androidx.compose.foundation.gestures.rememberDraggableState { onDrag(it / density) }
    val orientation = if (vertical) androidx.compose.foundation.gestures.Orientation.Horizontal
    else androidx.compose.foundation.gestures.Orientation.Vertical
    Box(
        (if (vertical) Modifier.width(36.dp).fillMaxHeight() else Modifier.height(36.dp).fillMaxWidth())
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .draggable(state, orientation, onDragStopped = { onDone() }),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            (if (vertical) Modifier.width(6.dp).height(56.dp) else Modifier.height(6.dp).width(56.dp))
                .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
        )
    }
}

/** Size of the ride dashboard relative to the normal UI: about a third smaller. */
private const val RIDE_UI_SCALE = 0.68f

/** Map with the cyclist, the workout panel on top and the pause banner in the middle. */
@Composable
private fun MapArea(state: SessionUiState, modifier: Modifier, workoutOverlay: Boolean = true) {
    Box(modifier) {
        RouteMap(state)
        // The overlays fade in/out; the workout ones keep their last content while they fade out,
        // otherwise a panel dropped from the state would vanish in a single frame.
        var lastWorkout by remember { mutableStateOf<Workout?>(null) }
        state.workout?.let { lastWorkout = it }
        AnimatedVisibility(
            visible = state.workout != null && workoutOverlay,
            enter = fadeIn(tween(PANEL_MS)) + slideInVertically(tween(PANEL_MS)) { -it / 3 },
            exit = fadeOut(tween(PANEL_MS)) + slideOutVertically(tween(PANEL_MS)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(0.72f),
        ) {
            lastWorkout?.let { w ->
                WorkoutPanel(
                    w, state.ftpW, state.workoutElapsedS, state.powerW, state.cadenceRpm, state.workoutDone,
                )
            }
        }
        AnimatedVisibility(
            visible = countdownActive(state),
            enter = fadeIn(tween(PANEL_MS)) + scaleIn(tween(PANEL_MS), initialScale = 0.9f),
            exit = fadeOut(tween(PANEL_MS)),
            modifier = Modifier.align(Alignment.CenterEnd).padding(Spacing.m),
        ) {
            lastWorkout?.let { w ->
                StepCountdown(w, state.ftpW, state.workoutElapsedS)
            }
        }
        AnimatedVisibility(
            visible = !state.running,
            enter = fadeIn(tween(PANEL_MS)) + slideInVertically(tween(PANEL_MS)) { -it / 3 },
            exit = fadeOut(tween(PANEL_MS)) + slideOutVertically(tween(PANEL_MS)) { -it / 3 },
            modifier = Modifier
                .align(if (state.workout != null) Alignment.TopEnd else Alignment.TopCenter)
                .padding(Spacing.m),
        ) {
            Row(
                Modifier.background(Scrim.strong, MaterialTheme.shapes.large)
                    .padding(horizontal = Spacing.xl, vertical = Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                Icon(Icons.Default.Pause, null, tint = Color.White)
                Text(
                    if (state.autoPaused) stringResource(R.string.ride_paused_pedal) else stringResource(R.string.ride_paused),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

/** The step countdown shows during the last [COUNTDOWN_S] seconds of a workout step. */
private fun countdownActive(state: SessionUiState): Boolean {
    if (!state.running) return false
    val workout = state.workout ?: return false
    val position = WorkoutRunner(workout, state.ftpW).at(state.workoutElapsedS) ?: return false
    return position.next != null && position.nextTargetW != null && position.stepRemainingS <= COUNTDOWN_S
}

/**
 * Floating-window layout (PiP windows are not interactive, pause/end stay in the notification):
 * the map with the cyclist, and the three numbers that matter at a glance.
 */
@Composable
private fun PipLayout(state: SessionUiState) {
    Box(Modifier.fillMaxSize()) {
        RouteMap(state, cyclistHeightFraction = 0.30f)
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Scrim.strong)))
                .padding(horizontal = Spacing.s, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
        ) {
            val powerColor = if (state.ftpW > 0) Zones.power(state.powerW.toDouble() / state.ftpW) else Color.White
            AnimatedNumber("%d W".format(state.powerW), Numerals.m, powerColor)
            val targetW = state.workout?.let { w ->
                app.pouifte.domain.workout.WorkoutRunner(w, state.ftpW).at(state.workoutElapsedS)?.targetW
            }
            if (targetW != null) {
                AnimatedNumber("→ $targetW W", Numerals.m, Zones.hr(3))
            } else {
                AnimatedNumber("%.1f %%".format(state.gradePercent), Numerals.m, Zones.grade(state.gradePercent))
            }
            AnimatedNumber("%.0f km".format(state.tripRemainingKm), Numerals.m, Color.White)
        }
        if (state.running) {
            state.workout?.let { w ->
                StepCountdown(w, state.ftpW, state.workoutElapsedS, Modifier.align(Alignment.Center), compact = true)
            }
        }
        AnimatedVisibility(
            visible = !state.running,
            enter = fadeIn(tween(PANEL_MS)) + slideInVertically(tween(PANEL_MS)) { -it / 3 },
            exit = fadeOut(tween(PANEL_MS)) + slideOutVertically(tween(PANEL_MS)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Text(
                stringResource(R.string.ride_pip_paused),
                Modifier.background(Scrim.strong, MaterialTheme.shapes.small)
                    .padding(horizontal = Spacing.s, vertical = Spacing.xs),
                color = Color.White, style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

// ---- Numbers ---------------------------------------------------------------------------------

/** Wide layout: power, the four main numbers and the trip figures in one row above the map. */
@Composable
private fun NumbersBand(state: SessionUiState, modifier: Modifier) {
    Row(modifier.padding(Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        PowerTile(state, Modifier.weight(1.5f).fillMaxHeight(), heroSize = 76.sp)
        MetricTile(stringResource(R.string.ride_speed_label), "%.1f".format(state.speedKmh), "km/h", Color.White, Modifier.weight(1f).fillMaxHeight())
        MetricTile(stringResource(R.string.ride_cadence_label), state.cadenceRpm?.toString() ?: "—", "rpm", Color.White, Modifier.weight(1f).fillMaxHeight())
        HeartRateTile(state, Modifier.weight(1f).fillMaxHeight())
        MetricTile(
            stringResource(R.string.ride_grade_label), "%.1f".format(state.gradePercent), "%", Zones.grade(state.gradePercent), Modifier.weight(1f).fillMaxHeight(),
            footnote = "trainer %.1f %%".format(state.trainerGradePercent),
        )
        TripFigures(state, Modifier.weight(1.6f).fillMaxHeight())
    }
}

/** Left dashboard of the wide layout: link pills, power, the four main numbers, trip figures. */
@Composable
private fun NumbersPanel(state: SessionUiState, modifier: Modifier) {
    Column(modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        LinkPills(state)
        PowerTile(state, Modifier.weight(1.35f).fillMaxWidth())
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            MetricTile(stringResource(R.string.ride_speed_label), "%.1f".format(state.speedKmh), "km/h", Color.White, Modifier.weight(1f).fillMaxHeight())
            MetricTile(stringResource(R.string.ride_cadence_label), state.cadenceRpm?.toString() ?: "—", "rpm", Color.White, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            HeartRateTile(state, Modifier.weight(1f).fillMaxHeight())
            MetricTile(
                stringResource(R.string.ride_grade_label), "%.1f".format(state.gradePercent), "%", Zones.grade(state.gradePercent), Modifier.weight(1f).fillMaxHeight(),
                footnote = "trainer %.1f %%".format(state.trainerGradePercent),
            )
        }
        TripFigures(state)
    }
}

/** Portrait fallback: the main numbers in one row, trip figures below. */
@Composable
private fun NumbersStrip(state: SessionUiState) {
    Column(Modifier.padding(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        LinkPills(state)
        Row(Modifier.fillMaxWidth().height(88.dp), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            val powerColor = if (state.ftpW > 0) Zones.power(state.powerW.toDouble() / state.ftpW) else Color.White
            MetricTile(stringResource(R.string.ride_power_label), "${state.powerW}", "W", powerColor, Modifier.weight(1.3f))
            MetricTile(stringResource(R.string.ride_speed_label), "%.1f".format(state.speedKmh), "km/h", Color.White, Modifier.weight(1f).fillMaxHeight())
            MetricTile(stringResource(R.string.ride_cadence_label), state.cadenceRpm?.toString() ?: "—", "rpm", Color.White, Modifier.weight(1f))
            HeartRateTile(state, Modifier.weight(1f))
            MetricTile(stringResource(R.string.ride_grade_label), "%.1f".format(state.gradePercent), "%", Zones.grade(state.gradePercent), Modifier.weight(1f))
        }
    }
}

@Composable
private fun PowerTile(state: SessionUiState, modifier: Modifier, heroSize: androidx.compose.ui.unit.TextUnit = 112.sp) {
    val target = if (state.ftpW > 0) Zones.power(state.powerW.toDouble() / state.ftpW) else Color.White
    val color by animateColorAsState(target, label = "power colour")
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
            .padding(horizontal = Spacing.l, vertical = Spacing.s),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.ride_power_label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedNumber(
                "${state.powerW}",
                Numerals.hero.copy(fontSize = heroSize, lineHeight = heroSize * 1.04f),
                color,
            )
            Text(
                "W", Modifier.padding(start = Spacing.s, bottom = 18.dp),
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HeartRateTile(state: SessionUiState, modifier: Modifier) {
    val zone = state.hrZoneLabel?.drop(1)?.toIntOrNull()
    val color = when {
        state.heartRateBpm == null -> MaterialTheme.colorScheme.onSurfaceVariant
        zone != null -> Zones.hr(zone)
        else -> Color.White
    }
    MetricTile(
        stringResource(R.string.ride_hr_label), state.heartRateBpm?.toString() ?: "—", "bpm", color, modifier,
        badge = state.hrZoneLabel,
    )
}

/** One number: small caps label, big tabular value with its unit, optional zone badge/footnote. */
@Composable
private fun MetricTile(
    label: String,
    value: String,
    unit: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    badge: String? = null,
    footnote: String? = null,
) {
    val color by animateColorAsState(valueColor, label = "$label colour")
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (badge != null) {
                Text(
                    badge,
                    Modifier.padding(start = Spacing.s).background(color, MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.background,
                )
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedNumber(value, Numerals.l, color)
            Text(
                unit, Modifier.padding(start = Spacing.xs, bottom = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, softWrap = false,
            )
        }
        if (footnote != null) {
            Text(footnote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One number as a quick crossfade: the old value slides up out, the new one slides in. */
@Composable
private fun AnimatedNumber(
    value: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            (fadeIn(tween(NUMBER_MS)) + slideInVertically(tween(NUMBER_MS)) { it / 4 })
                .togetherWith(fadeOut(tween(NUMBER_MS)) + slideOutVertically(tween(NUMBER_MS)) { it / 4 })
        },
        label = "number",
    ) { text ->
        Text(text, modifier, style = style, color = color, maxLines = 1)
    }
}

/** Session and trip figures, smaller than the live numbers. */
@Composable
private fun TripFigures(state: SessionUiState, modifier: Modifier = Modifier.fillMaxWidth()) {
    val fraction = if (state.tripTotalKm > 0) (state.tripDoneKm / state.tripTotalKm).toFloat().coerceIn(0f, 1f) else 0f
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterVertically),
    ) {
        FigureRow(stringResource(R.string.ride_trip_session), "%.2f km · %d min".format(state.sessionKm, state.movingTimeS / 60))
        FigureRow(stringResource(R.string.ride_trip_route), "%.0f / %.0f km".format(state.tripDoneKm, state.tripTotalKm))
        LinearProgressIndicator(
            progress = { fraction },
            Modifier.fillMaxWidth().height(4.dp),
            color = PouifteTheme.colors.routeDone,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {},
        )
        FigureRow(stringResource(R.string.ride_trip_energy), "%.0f kcal".format(state.caloriesKcal))
        state.nearestPlace?.let { place ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Place, null, Modifier.size(18.dp), tint = PouifteTheme.colors.route)
                Text(
                    place, Modifier.padding(start = Spacing.xs),
                    style = MaterialTheme.typography.titleSmall, maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FigureRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AnimatedNumber(value, Numerals.xs, MaterialTheme.colorScheme.onSurface)
    }
}

// ---- Sensor links ----------------------------------------------------------------------------

/** Trainer, heart-rate strap and cadence sensor as three coloured pills. */
@Composable
private fun LinkPills(state: SessionUiState) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        LinkPill(
            Icons.Default.PedalBike, stringResource(R.string.ride_link_trainer), state.trainerLink.status,
            state.trainerLink.text, required = true, Modifier.weight(1f),
        )
        LinkPill(
            Icons.Default.Favorite, stringResource(R.string.ride_hr_label), state.hrLink.status,
            state.hrLink.text, required = false, Modifier.weight(1f),
        )
        LinkPill(
            Icons.Default.Sync, stringResource(R.string.ride_link_cadence), state.cadenceLink.status,
            state.cadenceLink.text, required = false, Modifier.weight(1f),
        )
    }
}

@Composable
private fun LinkPill(
    icon: ImageVector,
    label: String,
    status: LinkStatus,
    detail: String,
    required: Boolean,
    modifier: Modifier,
) {
    val colors = PouifteTheme.colors
    val tint = when (status) {
        LinkStatus.OK -> colors.success
        LinkStatus.SEARCHING -> colors.warning
        LinkStatus.OFF -> if (required) colors.danger else MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier.background(tint.copy(alpha = 0.16f), CircleShape).padding(horizontal = Spacing.s, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = detail, Modifier.size(16.dp), tint = tint)
        Text(label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, softWrap = false)
    }
}

// ---- Controls --------------------------------------------------------------------------------

/** Pause / small window on the left, "Terminer" alone at the far end so it is not tapped by mistake. */
@Composable
private fun Controls(
    state: SessionUiState,
    onEnterPip: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
    showLinks: Boolean = false,
    imageShown: Boolean = true,
    onToggleImage: (() -> Unit)? = null,
    panelVertical: Boolean = true,
    onTogglePanel: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.running) {
            FilledTonalButton(onClick = onPause, Modifier.height(52.dp)) {
                Icon(Icons.Default.Pause, null)
                Text(stringResource(R.string.ride_pause_button), Modifier.padding(start = Spacing.s))
            }
        } else {
            Button(onClick = onResume, Modifier.height(52.dp)) {
                Icon(Icons.Default.PlayArrow, null)
                Text(stringResource(R.string.ride_resume_button), Modifier.padding(start = Spacing.s))
            }
        }
        OutlinedButton(onClick = onEnterPip, Modifier.height(52.dp)) {
            Icon(Icons.Default.PictureInPictureAlt, null)
            Text(stringResource(R.string.ride_pip_button), Modifier.padding(start = Spacing.s))
        }
        if (onToggleImage != null) {
            OutlinedButton(onClick = onToggleImage, Modifier.height(52.dp)) {
                Icon(Icons.Default.ImageIcon, null)
                Text(
                    if (imageShown) stringResource(R.string.ride_hide_image) else stringResource(R.string.ride_show_image),
                    Modifier.padding(start = Spacing.s),
                )
            }
        }
        if (onTogglePanel != null && showLinks) {
            OutlinedButton(onClick = onTogglePanel, Modifier.height(52.dp)) {
                Icon(if (panelVertical) Icons.Default.ViewAgenda else Icons.Default.ViewSidebar, null)
                Text(
                    if (panelVertical) stringResource(R.string.ride_panel_side) else stringResource(R.string.ride_panel_bottom),
                    Modifier.padding(start = Spacing.s),
                )
            }
        }
        if (showLinks) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(Modifier.widthIn(max = 420.dp)) { LinkPills(state) }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        OutlinedButton(
            onClick = onEnd,
            Modifier.height(52.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = PouifteTheme.colors.danger),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, PouifteTheme.colors.danger),
        ) {
            Icon(Icons.Default.Stop, null)
            Text(stringResource(R.string.ride_finish_button), Modifier.padding(start = Spacing.s))
        }
    }
}

// ---- Map -------------------------------------------------------------------------------------

/** Offline map of the trip, camera pinned behind the rider at the validated session view. */
@Composable
private fun RouteMap(state: SessionUiState, cyclistHeightFraction: Float = 0.15f) {
    val mapPath = state.mapPath ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    val mapView = remember { MapView(context) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val riderSource = remember { mutableStateOf<GeoJsonSource?>(null) }
    var styleLoaded by remember { mutableStateOf(false) }
    var viewHeightPx by remember { mutableStateOf(0) }
    val cyclistLayer = remember { mutableStateOf<SymbolLayer?>(null) }
    // Explore mode: the rider moved the map by hand, the camera stops following until the
    // "Recentrer" button is tapped or EXPLORE_TIMEOUT_MS pass without any touch on the map.
    var exploring by remember { mutableStateOf(false) }
    var lastTouchMs by remember { mutableStateOf(0L) }

    DisposableEffect(Unit) {
        mapView.onCreate(null)
        onDispose { mapView.onDestroy() }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize().onSizeChanged { viewHeightPx = it.height }
                .pointerInput(Unit) {
                    // Watches every touch without consuming it, to time the automatic return.
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            lastTouchMs = android.os.SystemClock.elapsedRealtime()
                        }
                    }
                },
        )
        AnimatedVisibility(
            visible = exploring,
            enter = fadeIn(tween(PANEL_MS)),
            exit = fadeOut(tween(PANEL_MS)),
            modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.m),
        ) {
            FilledTonalButton(onClick = { exploring = false }, Modifier.height(52.dp)) {
                Icon(Icons.Default.MyLocation, null)
                Text(stringResource(R.string.ride_recenter_button), Modifier.padding(start = Spacing.s))
            }
        }
    }

    // Back to the rider after a while without touching the map.
    LaunchedEffect(exploring) {
        while (exploring) {
            kotlinx.coroutines.delay(1_000)
            if (android.os.SystemClock.elapsedRealtime() - lastTouchMs >= EXPLORE_TIMEOUT_MS) exploring = false
        }
    }

    LaunchedEffect(mapPath) {
        mapView.getMapAsync { m ->
            map = m
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    lastTouchMs = android.os.SystemClock.elapsedRealtime()
                    exploring = true
                }
            }
            val styleJson = context.assets.open("style.json").bufferedReader().readText()
                .replace("__TILES_URL__", "mbtiles://$mapPath")
            m.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                state.routeGeoJson?.let { geoJson ->
                    style.addSource(GeoJsonSource("route", geoJson))
                    // A white casing under the route keeps it readable on green and blue map areas.
                    style.addLayer(
                        LineLayer("route-casing", "route").withProperties(
                            lineColor(MapColors.routeCasing.toArgb()), lineWidth(9f), lineOpacity(0.85f),
                            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                        ),
                    )
                    style.addLayer(
                        LineLayer("route-line", "route").withProperties(
                            lineColor(MapColors.route.toArgb()), lineWidth(5f),
                            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                        ),
                    )
                }
                // The rider: a dot under the cyclist, which is a symbol layer drawn by the map itself
                // (see the frames effect below) so that it stays on the dot during any gesture.
                val source = GeoJsonSource("rider")
                style.addSource(source)
                style.addLayer(
                    CircleLayer("rider-dot", "rider").withProperties(
                        circleRadius(3f),
                        circleColor(MapColors.rider.toArgb()),
                        circleStrokeColor(MapColors.riderStroke.toArgb()),
                        circleStrokeWidth(1f),
                    ),
                )
                val layer = SymbolLayer("rider-cyclist", "rider").withProperties(
                    iconAllowOverlap(true), iconIgnorePlacement(true),
                    iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
                    iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_VIEWPORT),
                    iconAnchor(Property.ICON_ANCHOR_CENTER),
                )
                style.addLayer(layer)
                cyclistLayer.value = layer
                riderSource.value = source
                styleLoaded = true
            }
        }
    }

    // The cyclist: one image per crank angle registered in the style, the layer switching between
    // them as the legs turn. Rebuilt when the map size, the rider's sex or the style change.
    val frameCount = CYCLIST_FRAMES
    val latestState by androidx.compose.runtime.rememberUpdatedState(state)
    LaunchedEffect(styleLoaded, viewHeightPx, state.riderFemale, cyclistHeightFraction) {
        val m = map ?: return@LaunchedEffect
        if (!styleLoaded || viewHeightPx <= 0) return@LaunchedEffect
        val frames = renderCyclistFrames(viewHeightPx * cyclistHeightFraction, state.riderFemale, frameCount)
        m.getStyle { style -> frames.forEachIndexed { i, bmp -> style.addImage("cyclist-$i", bmp) } }
        cyclistLayer.value?.setProperties(iconImage("cyclist-0"))
        var crank = 0.0
        var shown = 0
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                val rpm = if (latestState.running) (latestState.cadenceRpm ?: 0) else 0
                if (last != 0L && rpm > 0) crank = (crank + (now - last) / 1e9 * rpm / 60.0) % 1.0
                last = now
                val frame = (crank * frameCount).toInt() % frameCount
                if (frame != shown) {
                    shown = frame
                    cyclistLayer.value?.setProperties(iconImage("cyclist-$frame"))
                }
            }
        }
    }

    // Camera follows the rider: re-runs when the style is ready (initial framing) and on every
    // position update. Keyed on the style flag too, otherwise a session that starts standing still
    // would stay at the world view.
    LaunchedEffect(styleLoaded, state.riderLat, state.riderLon, state.headingDeg, exploring) {
        if (!styleLoaded) return@LaunchedEffect
        val m = map ?: return@LaunchedEffect
        val p = riderPosition(state) ?: return@LaunchedEffect
        // The dot and the cyclist keep following the rider even while the camera is free.
        riderSource.value?.setGeoJson(Point.fromLngLat(p.longitude, p.latitude))
        if (exploring) return@LaunchedEffect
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

// ---- Street image and elevation --------------------------------------------------------------

@Composable
private fun StreetImageStrip(
    state: SessionUiState,
    modifier: Modifier = Modifier.fillMaxWidth().height(150.dp),
    onHide: () -> Unit = {},
) {
    val bytes = state.imageBytes
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        val bitmap = remember(bytes) {
            bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.ride_street_image_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.ImageIcon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.ride_street_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        IconButton(
            onClick = onHide,
            Modifier.align(Alignment.TopEnd).padding(Spacing.xs).size(32.dp)
                .background(Scrim.medium, CircleShape),
        ) { Icon(Icons.Default.Close, stringResource(R.string.ride_hide_image), Modifier.size(18.dp), tint = Color.White) }
        state.imageKmIndex?.let { km ->
            // Caption on a gradient instead of a black band. The attribution is a licence requirement.
            Text(
                "km $km · © Mapillary contributors, CC BY-SA",
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Scrim.strong)))
                    .padding(start = Spacing.m, end = Spacing.m, top = Spacing.l, bottom = Spacing.xs),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** Elevation profile of the whole trip: ridden part filled, a marker at the rider's position. */
@Composable
private fun ElevationStrip(state: SessionUiState) {
    val elevations = state.profileElevations ?: return
    if (elevations.size < 2) return
    val progress = if (state.tripTotalKm > 0) (state.tripDoneKm / state.tripTotalKm).toFloat() else 0f
    Box(Modifier.fillMaxWidth().background(PouifteTheme.colors.chartBackground)) {
        ElevationProfile(elevations, progress, height = 72.dp)
        Text(
            "%.0f / %.0f km".format(state.tripDoneKm, state.tripTotalKm),
            Modifier.align(Alignment.TopStart).padding(horizontal = Spacing.s, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---- Previews --------------------------------------------------------------------------------

/** A plausible mid-ride state for the previews: linked sensors, numbers in motion. */
private fun sampleRideState(running: Boolean = true) = SessionUiState(
    lobby = false,
    running = running,
    trainerLink = LinkState(LinkStatus.OK, "Ready"),
    hrLink = LinkState(LinkStatus.OK, "Ready"),
    cadenceLink = LinkState(LinkStatus.OK, "88 rpm"),
    powerW = 210,
    cadenceRpm = 88,
    speedKmh = 25.3,
    gradePercent = 3.2,
    trainerGradePercent = 2.9,
    sessionKm = 12.34,
    movingTimeS = 1_860,
    tripDoneKm = 18.2,
    tripTotalKm = 42.0,
    tripRemainingKm = 23.8,
    nearestPlace = "Saint-Nectaire",
    heartRateBpm = 145,
    hrZoneLabel = "Z3",
    caloriesKcal = 310.0,
    ftpW = 250,
)

/** The left dashboard of the wide ride layout, as it looks mid-ride. */
@Preview
@Composable
private fun NumbersPanelPreview() {
    DarkSurface {
        NumbersPanel(sampleRideState(), Modifier.width(340.dp).fillMaxHeight())
    }
}

/** The bottom controls while paused: Reprendre is the prominent button. */
@Preview
@Composable
private fun ControlsPreview() {
    DarkSurface {
        Controls(sampleRideState(running = false), onEnterPip = {}, onPause = {}, onResume = {}, onEnd = {})
    }
}
