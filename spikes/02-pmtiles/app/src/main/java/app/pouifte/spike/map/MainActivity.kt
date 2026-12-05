package app.pouifte.spike.map

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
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
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

private const val TAG = "PouifteMap"
private const val RIDER_SPEED_MPS = 30 / 3.6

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
    private var zoom = 14.0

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
            listOf(10.0, 13.0, 15.0).forEach { z -> addView(button("z${z.toInt()}") { zoom = z; resetStats() }) }
        }
        setContentView(FrameLayout(this).apply {
            addView(mapView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(stats, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START))
            addView(controls, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        })

        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync { m ->
            map = m
            val pmtiles = File(filesDir, "corridor.pmtiles")
            val routeFile = File(filesDir, "route.geojson")
            if (!pmtiles.exists() || !routeFile.exists()) {
                stats.text = "Missing ${pmtiles.name} or ${routeFile.name} in $filesDir"
                return@getMapAsync
            }
            val styleJson = assets.open("style.json").bufferedReader().readText()
                .replace("__PMTILES_PATH__", pmtiles.absolutePath)
            val routeJson = routeFile.readText()
            m.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                style.addSource(GeoJsonSource("route", routeJson))
                style.addLayer(LineLayer("route-line", "route").withProperties(lineColor("#d6336c"), lineWidth(5f)))
                loadRoute(routeJson)
                Log.i(TAG, "style loaded, ${route.size} route points, ${"%.0f".format(cumulative.last() / 1000)} km")
                Choreographer.getInstance().postFrameCallback(frame)
            }
        }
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
            val (p, bearing) = pointAt(distanceM)
            map?.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder().target(p).zoom(zoom).bearing(bearing).tilt(30.0).build(),
                ),
            )
            if (frameTimeNanos - windowStartNs > 5_000_000_000L) report(frameTimeNanos)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun report(now: Long) {
        val sorted = intervalsMs.sorted()
        if (sorted.isEmpty()) return
        val seconds = (now - windowStartNs) / 1e9
        val line = "×%.0f z%.0f km %.1f | fps %.1f | p50 %.1f ms p95 %.1f ms max %.0f ms | >33ms %.1f %%".format(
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
