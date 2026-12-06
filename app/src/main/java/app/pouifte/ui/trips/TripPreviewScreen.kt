package app.pouifte.ui.trips

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.pouifte.data.LowZoomFill
import app.pouifte.data.TripEntity
import app.pouifte.data.TripStatus
import app.pouifte.domain.route.FrozenRoute
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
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
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource

/** Everything the preview needs, loaded off the main thread by the caller. */
class TripPreviewData(
    val trip: TripEntity,
    val route: FrozenRoute,
    val stats: TripStats,
    val mapPath: String,
)

private val DONE_COLOR = Color(0xFF2B8A3E)
private val TODO_COLOR = Color(0xFFD6336C)

/**
 * Whole-trip overview opened from the trips list: the route on the offline map (done part and
 * what is left), the elevation profile with the rider's position, and the statistics that matter
 * for deciding whether to ride today.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripPreviewScreen(
    data: TripPreviewData?,
    onBack: () -> Unit,
    onRide: (TripEntity) -> Unit,
    onWorkout: (TripEntity) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(data?.trip?.name ?: "Voyage") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { padding ->
        if (data == null) {
            Text("Chargement…", Modifier.padding(padding).padding(24.dp))
            return@Scaffold
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize()) {
                    PreviewMap(data, Modifier.weight(1.5f).fillMaxHeight())
                    Details(data, onRide, onWorkout, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    PreviewMap(data, Modifier.weight(1f).fillMaxWidth())
                    Details(data, onRide, onWorkout, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Details(data: TripPreviewData, onRide: (TripEntity) -> Unit, onWorkout: (TripEntity) -> Unit, modifier: Modifier) {
    val s = data.stats
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "%.0f / %.0f km  ·  %.0f %%".format(s.doneKm, s.totalKm, s.percentDone),
            fontSize = 22.sp, fontWeight = FontWeight.Bold,
        )
        LinearProgressIndicator(progress = { (s.percentDone / 100).toFloat() }, Modifier.fillMaxWidth())

        val finished = TripStatus.fromString(data.trip.status) == TripStatus.FINISHED
        if (!finished) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onRide(data.trip) }, Modifier.weight(1f)) {
                    Text(if (s.doneKm > 0.05) "Reprendre" else "Rouler")
                }
                androidx.compose.material3.OutlinedButton(onClick = { onWorkout(data.trip) }, Modifier.weight(1f)) {
                    Text("Entraînement")
                }
            }
        } else {
            Text("Voyage terminé.", style = MaterialTheme.typography.bodyLarge)
        }

        ElevationChart(s)

        Stat("Reste", "%.0f km".format(s.remainingKm))
        Stat("Dénivelé positif", "%.0f m (%.0f faits, %.0f à faire)".format(s.ascentTotalM, s.ascentDoneM, s.ascentRemainingM))
        Stat("Dénivelé négatif", "%.0f m".format(s.descentTotalM))
        Stat("Altitude", "min %.0f · max %.0f · ici %.0f m".format(s.minAltM, s.maxAltM, s.currentAltM))
        Stat("Pente max", "%.1f %% au km %.0f".format(s.steepestGradePercent, s.steepestAtKm))
        if (s.sessionCount > 0) {
            Stat("Séances", "%d · %s · %.0f km".format(s.sessionCount, duration(s.rideTimeS), s.rideKm))
            s.avgSpeedKmh?.let { Stat("Vitesse moyenne", "%.1f km/h".format(it)) }
            s.etaRemainingS?.let { Stat("Reste à pédaler", "environ ${duration(it)} à ce rythme") }
        } else {
            Stat("Séances", "aucune pour l'instant")
        }

        if (s.nextPlaces.isNotEmpty()) {
            Text("Prochaines villes", style = MaterialTheme.typography.titleSmall)
            s.nextPlaces.forEach { p ->
                Stat(p.name, "dans %.0f km".format(p.progressM / 1000 - s.doneKm))
            }
        }

    }
}

private fun duration(totalS: Int): String {
    val h = totalS / 3600
    val m = (totalS % 3600) / 60
    return if (h > 0) "%d h %02d".format(h, m) else "%d min".format(m)
}

@Composable
private fun Stat(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
    }
}

/** Elevation area over the whole trip: the part ridden in green, the rest in pink, a line at the rider. */
@Composable
private fun ElevationChart(s: TripStats) {
    val e = s.elevations
    if (e.size < 2) return
    val minE = s.minAltM
    val span = (s.maxAltM - minE).coerceAtLeast(1.0)
    val progress = (s.doneKm / s.totalKm).toFloat().coerceIn(0f, 1f)
    Canvas(Modifier.fillMaxWidth().height(110.dp).background(Color(0xFFF7F5F0))) {
        val w = size.width
        val h = size.height
        fun x(i: Int) = w * i / (e.size - 1)
        fun y(i: Int) = h * (1f - ((e[i] - minE) / span).toFloat()) * 0.88f + h * 0.06f
        fun area(from: Int, to: Int, color: Color) {
            if (to <= from) return
            val path = Path().apply {
                moveTo(x(from), h)
                for (i in from..to) lineTo(x(i), y(i))
                lineTo(x(to), h)
                close()
            }
            drawPath(path, color)
        }
        val split = (progress * (e.size - 1)).toInt().coerceIn(0, e.size - 1)
        area(0, split, DONE_COLOR.copy(alpha = 0.55f))
        area(split, e.size - 1, TODO_COLOR.copy(alpha = 0.35f))
        drawLine(DONE_COLOR, Offset(w * progress, 0f), Offset(w * progress, h), strokeWidth = 3f)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("0 km", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("%.0f m – %.0f m".format(s.minAltM, s.maxAltM), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("%.0f km".format(s.totalKm), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Offline map framed on the whole route, done part and remaining part in two colours. */
@Composable
private fun PreviewMap(data: TripPreviewData, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val mapView = remember { MapView(context) }
    var ready by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        mapView.onCreate(null)
        mapView.onStart()
        onDispose {
            mapView.onStop()
            mapView.onDestroy()
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier)

    LaunchedEffect(data) {
        mapView.getMapAsync { m ->
            val styleJson = withOverzoomedBase(
                context.assets.open("style.json").bufferedReader().readText()
                    .replace("__TILES_URL__", "mbtiles://${data.mapPath}"),
            )
            m.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                val route = data.route
                val progressM = data.stats.doneKm * 1000
                val step = 100.0
                fun line(from: Double, to: Double): String? {
                    if (to - from < 1.0) return null
                    val pts = ArrayList<String>()
                    var d = from
                    while (d < to) {
                        route.positionAt(d).let { pts.add("[%.6f,%.6f]".format(java.util.Locale.ROOT, it.lon, it.lat)) }
                        d += step
                    }
                    route.positionAt(to).let { pts.add("[%.6f,%.6f]".format(java.util.Locale.ROOT, it.lon, it.lat)) }
                    return """{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[${pts.joinToString(",")}]}}"""
                }
                line(progressM, route.lengthM)?.let {
                    style.addSource(GeoJsonSource("todo", it))
                    style.addLayer(LineLayer("todo-line", "todo").withProperties(lineColor("#d6336c"), lineWidth(4f), lineCap("round")))
                }
                line(0.0, progressM)?.let {
                    style.addSource(GeoJsonSource("done", it))
                    style.addLayer(LineLayer("done-line", "done").withProperties(lineColor("#2b8a3e"), lineWidth(4f), lineCap("round")))
                }
                fun dot(id: String, d: Double, color: String, radius: Float) {
                    val p = route.positionAt(d)
                    style.addSource(GeoJsonSource(id, org.maplibre.geojson.Point.fromLngLat(p.lon, p.lat)))
                    style.addLayer(
                        CircleLayer("$id-dot", id).withProperties(
                            circleRadius(radius), circleColor(color), circleStrokeColor("#ffffff"), circleStrokeWidth(3f),
                        ),
                    )
                }
                dot("start", 0.0, "#212529", 6f)
                dot("end", route.lengthM, "#f08c00", 6f)
                if (progressM > 50) dot("rider", progressM, "#1c7ed6", 8f)

                val bounds = LatLngBounds.Builder().apply {
                    var d = 0.0
                    while (d < route.lengthM) {
                        route.positionAt(d).let { include(LatLng(it.lat, it.lon)) }
                        d += 1000.0
                    }
                    route.positionAt(route.lengthM).let { include(LatLng(it.lat, it.lon)) }
                }.build()
                m.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, 60))
                ready = true
            }
        }
    }
}


/**
 * Outside the corridor the archive only has tiles up to zoom [LowZoomFill.MAX_ZOOM]; MapLibre shows
 * nothing where a tile is missing. A second source on the same file, capped at that zoom, makes
 * the coarse tiles stretch instead (overzoom), and the fill/line layers are drawn once more from
 * it underneath the real ones. The detailed tiles of the corridor still cover it where they exist.
 */
private fun withOverzoomedBase(styleJson: String): String {
    val style = org.json.JSONObject(styleJson)
    val sources = style.getJSONObject("sources")
    val base = sources.getJSONObject("protomaps")
    sources.put(
        "protomaps-low",
        org.json.JSONObject(base.toString()).put("maxzoom", app.pouifte.data.LowZoomFill.MAX_ZOOM),
    )
    val layers = style.getJSONArray("layers")
    val out = org.json.JSONArray()
    val copies = ArrayList<org.json.JSONObject>()
    for (i in 0 until layers.length()) {
        val l = layers.getJSONObject(i)
        if (l.optString("source") == "protomaps" && l.optString("type") in setOf("fill", "line")) {
            copies.add(
                org.json.JSONObject(l.toString())
                    .put("id", l.getString("id") + "-low")
                    .put("source", "protomaps-low"),
            )
        }
    }
    var inserted = false
    for (i in 0 until layers.length()) {
        val l = layers.getJSONObject(i)
        if (!inserted && l.optString("source") == "protomaps") {
            copies.forEach { out.put(it) }
            inserted = true
        }
        out.put(l)
    }
    return style.put("layers", out).toString()
}
