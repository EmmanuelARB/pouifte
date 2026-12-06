package app.pouifte.spike.map

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.json.JSONObject
import org.maplibre.android.MapLibre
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
import org.maplibre.geojson.Point
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

private const val TAG = "PouifteMap"
private const val RIDER_SPEED_MPS = 30 / 3.6

/** The camera points at the route this far ahead, so it turns before a bend, not at each vertex. */
private const val LOOK_AHEAD_M = 300.0

/** Bearing smoothing time constant: the camera closes ~63 % of the heading gap in this time. */
private const val BEARING_TAU_S = 1.5

/**
 * Map spike: offline PMTiles corridor + route line, a camera that follows the route like a
 * session would, and frame-interval statistics. Files are pushed by adb into filesDir:
 * corridor.pmtiles and route.geojson (see the spike README).
 */
class MainActivity : ComponentActivity() {
    private lateinit var mapView: MapView
    private lateinit var stats: TextView
    private var map: MapLibreMap? = null

    private var route: List<LatLng> = emptyList()
    private var cumulative: DoubleArray = DoubleArray(0)
    private var distanceM = 0.0
    private var speedFactor = 10.0
    private var zoom = 17.0
    private var dataFile = "corridor.pmtiles"
    private var tilt = 60.0
    private var rider: GeoJsonSource? = null
    private var bearing = Double.NaN

    private var lastFrameNs = 0L
    private val intervalsMs = ArrayList<Double>()
    private var windowStartNs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        MapLibre.getInstance(this)

        mapView = MapView(this)
        stats = TextView(this).apply {
            setBackgroundColor(Color.argb(180, 255, 255, 255))
            setTextColor(Color.BLACK)
            textSize = 13f
            setPadding(16, 8, 16, 8)
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf(1.0, 10.0, 100.0).forEach { f -> addView(button("×${f.toInt()}") { speedFactor = f; resetStats() }) }
            listOf(13.0, 15.0, 16.0, 17.0).forEach { z -> addView(button("z${z.toInt()}") { zoom = z; resetStats() }) }
            listOf(45.0, 60.0).forEach { t -> addView(button("${t.toInt()}°") { tilt = t }) }
            // Compare map detail: corridor.pmtiles (maxzoom 14) vs corridor-z15.pmtiles (maxzoom 15).
            addView(button("extract on device") { extractOnDevice() })
            addView(button("data mbtiles") {
                dataFile = "corridor.mbtiles"
                loadStyle()
            })
            addView(button("data z14/z15") {
                dataFile = if (dataFile == "corridor.pmtiles") "corridor-z15.pmtiles" else "corridor.pmtiles"
                loadStyle()
            })
        }
        // Android 15+ draws apps edge to edge: keep the overlays clear of the system bars.
        listOf(stats, controls).forEach { v ->
            v.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                (view.layoutParams as FrameLayout.LayoutParams).setMargins(bars.left, bars.top, bars.right, bars.bottom)
                view.requestLayout()
                insets
            }
        }
        setContentView(FrameLayout(this).apply {
            addView(mapView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(stats, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START))
            addView(controls, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        })

        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync { m ->
            map = m
            loadStyle()
        }
    }

    private fun loadStyle() {
        val m = map ?: return
        val pmtiles = File(filesDir, dataFile)
        val routeFile = File(filesDir, "route.geojson")
        if (!pmtiles.exists() || !routeFile.exists()) {
            stats.text = "Missing ${pmtiles.name} or ${routeFile.name} in $filesDir"
            return
        }
        val styleJson = assets.open("style.json").bufferedReader().readText()
            .replace(
                "__TILES_URL__",
                if (dataFile.endsWith(".mbtiles")) "mbtiles://${pmtiles.absolutePath}" else "pmtiles://file://${pmtiles.absolutePath}",
            )
        val routeJson = routeFile.readText()
        m.setStyle(Style.Builder().fromJson(styleJson)) { style ->
            style.addSource(GeoJsonSource("route", routeJson))
            // Below the labels, so the name of the road being ridden stays readable.
            style.addLayerBelow(
                LineLayer("route-line", "route").withProperties(lineColor("#d6336c"), lineWidth(5f)),
                "road-labels",
            )
            rider = GeoJsonSource("rider").also { style.addSource(it) }
            style.addLayer(
                CircleLayer("rider-dot", "rider").withProperties(
                    circleRadius(9f), circleColor("#1c7ed6"), circleStrokeColor("#ffffff"), circleStrokeWidth(3f),
                ),
            )
            if (route.isEmpty()) {
                loadRoute(routeJson)
                Choreographer.getInstance().postFrameCallback(frame)
            }
            Log.i(TAG, "style loaded with $dataFile, ${route.size} route points, ${"%.0f".format(cumulative.last() / 1000)} km")
        }
    }

    private fun extractOnDevice() {
        val corridor = File(filesDir, "corridor-5km.geojson")
        val out = File(filesDir, "corridor.mbtiles")
        Thread {
            val message = try {
                out.delete()
                val r = DeviceExtractor.extract(corridor, out) { p -> runOnUiThread { stats.text = p } }
                "EXTRACT done: ${r.tiles} tiles, ${r.requests} requests, ${"%.1f".format(r.downloadMb)} MB, " +
                    "${"%.0f".format(r.seconds)} s, file ${"%.1f".format(out.length() / 1e6)} MB, ${r.build}"
            } catch (t: Throwable) {
                Log.e(TAG, "extract failed", t)
                "EXTRACT failed: $t"
            }
            Log.i(TAG, message)
            runOnUiThread { stats.text = message }
        }.start()
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun loadRoute(json: String) {
        val coords = JSONObject(json).getJSONArray("features").getJSONObject(0)
            .getJSONObject("geometry").getJSONArray("coordinates")
        route = (0 until coords.length()).map { i ->
            val c = coords.getJSONArray(i)
            LatLng(c.getDouble(1), c.getDouble(0))
        }
        cumulative = DoubleArray(route.size)
        for (i in 1 until route.size) cumulative[i] = cumulative[i - 1] + metres(route[i - 1], route[i])
    }

    /** Equirectangular distance: accurate enough between consecutive route points. */
    private fun metres(a: LatLng, b: LatLng): Double {
        val x = Math.toRadians(b.longitude - a.longitude) * cos(Math.toRadians((a.latitude + b.latitude) / 2))
        val y = Math.toRadians(b.latitude - a.latitude)
        return sqrt(x * x + y * y) * 6_371_008.8
    }

    /** Position and heading at a distance along the route (binary search + interpolation). */
    private fun pointAt(d: Double): Pair<LatLng, Double> {
        var i = cumulative.binarySearch(d).let { if (it >= 0) it else -it - 2 }.coerceIn(0, route.size - 2)
        while (i < route.size - 2 && cumulative[i + 1] == cumulative[i]) i++
        val a = route[i]
        val b = route[i + 1]
        val span = cumulative[i + 1] - cumulative[i]
        val t = if (span > 0) ((d - cumulative[i]) / span).coerceIn(0.0, 1.0) else 0.0
        val p = LatLng(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)
        val bearing = Math.toDegrees(
            atan2(
                (b.longitude - a.longitude) * cos(Math.toRadians(a.latitude)),
                b.latitude - a.latitude,
            ),
        )
        return p to bearing
    }

    private fun headingDegrees(a: LatLng, b: LatLng): Double = Math.toDegrees(
        atan2((b.longitude - a.longitude) * cos(Math.toRadians(a.latitude)), b.latitude - a.latitude),
    )

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (lastFrameNs != 0L) {
                val dtMs = (frameTimeNanos - lastFrameNs) / 1e6
                intervalsMs.add(dtMs)
                distanceM = (distanceM + RIDER_SPEED_MPS * speedFactor * dtMs / 1000) % cumulative.last()
            } else {
                windowStartNs = frameTimeNanos
            }
            lastFrameNs = frameTimeNanos
            val dtS = if (intervalsMs.isEmpty()) 0.0 else intervalsMs.last() / 1000
            val p = pointAt(distanceM).first
            val ahead = pointAt((distanceM + LOOK_AHEAD_M).coerceAtMost(cumulative.last())).first
            val target = headingDegrees(p, ahead)
            bearing = if (bearing.isNaN()) target else {
                val gap = ((target - bearing + 540.0) % 360.0) - 180.0 // shortest way round
                (bearing + gap * (1 - kotlin.math.exp(-dtS / BEARING_TAU_S)) + 360.0) % 360.0
            }
            map?.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    // Third-person view: max tilt (60° in MapLibre 13.8) and the rider in the lower part
                    // of the screen, so most of the view shows the road ahead.
                    CameraPosition.Builder().target(p).zoom(zoom).bearing(bearing).tilt(tilt)
                        .padding(0.0, mapView.height * 0.5, 0.0, 0.0).build(),
                ),
            )
            rider?.setGeoJson(Point.fromLngLat(p.longitude, p.latitude))
            if (frameTimeNanos - windowStartNs > 5_000_000_000L) report(frameTimeNanos)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun report(now: Long) {
        val sorted = intervalsMs.sorted()
        if (sorted.isEmpty()) return
        val seconds = (now - windowStartNs) / 1e9
        val line = "$dataFile ×%.0f z%.0f km %.1f | fps %.1f | p50 %.1f ms p95 %.1f ms max %.0f ms | >33ms %.1f %%".format(
            speedFactor, zoom, distanceM / 1000, sorted.size / seconds,
            sorted[sorted.size / 2], sorted[(sorted.size * 95) / 100], sorted.last(),
            100.0 * sorted.count { it > 33.4 } / sorted.size,
        )
        stats.text = line
        Log.i(TAG, "STATS $line")
        resetStats(now)
    }

    private fun resetStats(now: Long = 0L) {
        intervalsMs.clear()
        windowStartNs = if (now != 0L) now else lastFrameNs
    }

    override fun onStart() { super.onStart(); mapView.onStart() }
    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() { mapView.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() {
        Choreographer.getInstance().removeFrameCallback(frame)
        mapView.onDestroy()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView.onSaveInstanceState(outState)
    }
}
