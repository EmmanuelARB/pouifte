package app.pouifte.domain.map

import java.io.File
import java.util.TreeSet
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sinh
import kotlin.math.tan

/** A position in degrees. */
data class LonLat(val lon: Double, val lat: Double)

/**
 * Tile cover of [polygons] at [maxZoom]: every tile whose Web-Mercator
 * bounding box intersects at least one polygon (only the outer ring, index 0,
 * of each polygon is used), plus every ancestor of a covered tile down to
 * zoom 0. Returns tile ids.
 */
fun coverTiles(polygons: List<List<List<LonLat>>>, maxZoom: Int): TreeSet<Long> {
    require(maxZoom in 0..26) { "zoom $maxZoom out of supported range 0..26" }
    val side = 1L shl maxZoom
    val sideD = side.toDouble()
    val covered = TreeSet<Long>()
    for (polygon in polygons) {
        val ring = polygon[0]
        var lonMin = Double.POSITIVE_INFINITY
        var lonMax = Double.NEGATIVE_INFINITY
        var latMin = Double.POSITIVE_INFINITY
        var latMax = Double.NEGATIVE_INFINITY
        for (p in ring) {
            if (p.lon < lonMin) lonMin = p.lon
            if (p.lon > lonMax) lonMax = p.lon
            if (p.lat < latMin) latMin = p.lat
            if (p.lat > latMax) latMax = p.lat
        }
        val xMin = clampSide(floor(lonToTileX(lonMin, sideD)).toLong(), side)
        val xMax = clampSide(floor(lonToTileX(lonMax, sideD)).toLong(), side)
        val yMin = clampSide(floor(latToTileY(latMax, sideD)).toLong(), side)
        val yMax = clampSide(floor(latToTileY(latMin, sideD)).toLong(), side)
        for (x in xMin..xMax) {
            for (y in yMin..yMax) {
                if (tileIntersectsRing(ring, x, y, sideD)) covered.add(zxyToTileId(maxZoom, x.toInt(), y.toInt()))
            }
        }
    }
    // Every ancestor of every covered tile down to zoom 0.
    val withAncestors = TreeSet<Long>(covered)
    for (id in covered) {
        var (z, x, y) = tileIdToZxy(id)
        while (z > 0) {
            x /= 2
            y /= 2
            z--
            withAncestors.add(zxyToTileId(z, x, y))
        }
    }
    return withAncestors
}

/**
 * Reads a GeoJSON FeatureCollection of MultiPolygon (or Polygon) features into
 * polygons as lists of rings. Only the geometry coordinates are interpreted;
 * every other member is ignored. Minimal hand-written JSON parsing for this
 * specific shape.
 */
fun readMultiPolygonGeoJson(file: File): List<List<List<LonLat>>> {
    val root = MiniJson(file.readText()).parse() as? Map<*, *> ?: error("GeoJSON root is not an object")
    val features = root["features"] as? List<*> ?: error("GeoJSON has no features array")
    val polygons = ArrayList<List<List<LonLat>>>()
    for (feature in features) {
        val geometry = (feature as? Map<*, *>)?.get("geometry") as? Map<*, *> ?: continue
        when (geometry["type"]) {
            "MultiPolygon" -> for (polygon in geometry["coordinates"] as List<*>) {
                polygons.add(readPolygonRings(polygon))
            }
            "Polygon" -> polygons.add(readPolygonRings(geometry["coordinates"]))
        }
    }
    return polygons
}

private fun readPolygonRings(raw: Any?): List<List<LonLat>> {
    raw as List<*>
    return raw.map { ring ->
        (ring as List<*>).map { position ->
            position as List<*>
            LonLat((position[0] as Number).toDouble(), (position[1] as Number).toDouble())
        }
    }
}

private fun lonToTileX(lon: Double, side: Double): Double = (lon + 180.0) / 360.0 * side

/** North-edge latitude of tile row [y] (y grows southwards). */
private fun tileYToLat(y: Double, side: Double): Double =
    Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * y / side))))

/** Inverse of [tileYToLat]. */
private fun latToTileY(lat: Double, side: Double): Double =
    (1.0 - asinh(tan(Math.toRadians(lat))) / PI) / 2.0 * side

private fun tileXToLon(x: Double, side: Double): Double = x / side * 360.0 - 180.0

private fun clampSide(v: Long, side: Long): Long = when {
    v < 0 -> 0
    v > side - 1 -> side - 1
    else -> v
}

/**
 * Whether the bounding box of tile (x, y) intersects [ring]:
 * a ring vertex inside the tile, a tile corner inside the ring, or a ring
 * edge crossing a tile edge.
 */
private fun tileIntersectsRing(ring: List<LonLat>, x: Long, y: Long, side: Double): Boolean {
    val lonMin = tileXToLon(x.toDouble(), side)
    val lonMax = tileXToLon(x + 1.0, side)
    val latMax = tileYToLat(y.toDouble(), side)
    val latMin = tileYToLat(y + 1.0, side)

    for (p in ring) {
        if (p.lon in lonMin..lonMax && p.lat in latMin..latMax) return true
    }
    val corners = listOf(
        LonLat(lonMin, latMax), LonLat(lonMax, latMax),
        LonLat(lonMax, latMin), LonLat(lonMin, latMin),
    )
    for (corner in corners) {
        if (pointInRing(corner, ring)) return true
    }
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[(i + 1) % ring.size]
        for (j in corners.indices) {
            if (segmentsIntersect(a, b, corners[j], corners[(j + 1) % corners.size])) return true
        }
    }
    return false
}

/** Ray casting along +lon; handles boundary-touching edges. */
private fun pointInRing(p: LonLat, ring: List<LonLat>): Boolean {
    var inside = false
    var j = ring.size - 1
    for (i in ring.indices) {
        val a = ring[j]
        val b = ring[i]
        if ((b.lat > p.lat) != (a.lat > p.lat)) {
            val xCross = (a.lon - b.lon) * (p.lat - b.lat) / (a.lat - b.lat) + b.lon
            if (p.lon < xCross) inside = !inside
        }
        j = i
    }
    return inside
}

private fun direction(o: LonLat, a: LonLat, b: LonLat): Double =
    (a.lon - o.lon) * (b.lat - o.lat) - (a.lat - o.lat) * (b.lon - o.lon)

private fun onSegment(o: LonLat, a: LonLat, p: LonLat): Boolean =
    p.lon >= minOf(o.lon, a.lon) && p.lon <= maxOf(o.lon, a.lon) &&
        p.lat >= minOf(o.lat, a.lat) && p.lat <= maxOf(o.lat, a.lat)

private fun segmentsIntersect(p1: LonLat, p2: LonLat, p3: LonLat, p4: LonLat): Boolean {
    val d1 = direction(p3, p4, p1)
    val d2 = direction(p3, p4, p2)
    val d3 = direction(p1, p2, p3)
    val d4 = direction(p1, p2, p4)
    if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return true
    if (d1 == 0.0 && onSegment(p3, p4, p1)) return true
    if (d2 == 0.0 && onSegment(p3, p4, p2)) return true
    if (d3 == 0.0 && onSegment(p1, p2, p3)) return true
    if (d4 == 0.0 && onSegment(p1, p2, p4)) return true
    return false
}

/** Minimal JSON parser: objects, arrays, strings, numbers, booleans, null. */
private class MiniJson(private val text: String) {
    private var i = 0

    fun parse(): Any? {
        val value = parseValue()
        return value
    }

    private fun parseValue(): Any? {
        skipWhitespace()
        return when (text[i]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> { i += 4; true }
            'f' -> { i += 5; false }
            'n' -> { i += 4; null }
            else -> parseNumber()
        }
    }

    private fun parseObject(): LinkedHashMap<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        i++ // '{'
        skipWhitespace()
        if (text[i] == '}') {
            i++
            return result
        }
        while (true) {
            skipWhitespace()
            val key = parseString()
            skipWhitespace()
            i++ // ':'
            result[key] = parseValue()
            skipWhitespace()
            when (text[i]) {
                ',' -> i++
                '}' -> { i++; return result }
                else -> error("malformed object at offset $i")
            }
        }
    }

    private fun parseArray(): ArrayList<Any?> {
        val result = ArrayList<Any?>()
        i++ // '['
        skipWhitespace()
        if (text[i] == ']') {
            i++
            return result
        }
        while (true) {
            result.add(parseValue())
            skipWhitespace()
            when (text[i]) {
                ',' -> i++
                ']' -> { i++; return result }
                else -> error("malformed array at offset $i")
            }
        }
    }

    private fun parseString(): String {
        i++ // opening quote
        val sb = StringBuilder()
        while (true) {
            when (val c = text[i++]) {
                '"' -> return sb.toString()
                '\\' -> sb.append(escape())
                else -> sb.append(c)
            }
        }
    }

    private fun escape(): Char {
        val c = text[i++]
        return when (c) {
            'u' -> {
                val hex = text.substring(i, i + 4)
                i += 4
                hex.toInt(16).toChar()
            }
            'n' -> '\n'
            't' -> '\t'
            'r' -> '\r'
            'b' -> '\b'
            else -> c
        }
    }

    private fun parseNumber(): Double {
        val start = i
        while (i < text.length && text[i] in "0123456789+-.eE") i++
        return text.substring(start, i).toDouble()
    }

    private fun skipWhitespace() {
        while (i < text.length && text[i].isWhitespace()) i++
    }
}
