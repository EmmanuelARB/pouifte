package app.pouifte.domain.map

import java.util.zip.GZIPInputStream
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.sinh

/**
 * A decoded point feature of a Mapbox Vector Tile layer, with its properties
 * (String, Long, Double or Boolean) and its WGS84 position.
 */
data class MvtPoint(val properties: Map<String, Any>, val lat: Double, val lon: Double)

/** Decompresses [bytes] when they start with the gzip magic (1f 8b), otherwise returns them unchanged. */
fun gunzipIfNeeded(bytes: ByteArray): ByteArray {
    if (bytes.size < 2 || bytes[0] != 0x1f.toByte() || bytes[1] != 0x8b.toByte()) return bytes
    return GZIPInputStream(bytes.inputStream()).use { it.readBytes() }
}

/** MVT geometry command ids (low 3 bits of a CommandInteger). */
private const val CMD_MOVE_TO = 1
private const val CMD_LINE_TO = 2
private const val CMD_CLOSE_PATH = 7

private const val FEATURE_TYPE_POINT = 1

/**
 * Point features of the layer named [layerName] in a raw (not gzip) MVT 2.1 [tileBytes]
 * tile, with pixel coordinates converted to WGS84 for tile (z, x, y).
 * Returns an empty list when the tile has no such layer.
 */
fun decodePointLayer(tileBytes: ByteArray, layerName: String, z: Int, x: Int, y: Int): List<MvtPoint> {
    val reader = ProtoReader(tileBytes, 0, tileBytes.size)
    while (!reader.atEnd) {
        val key = reader.varint()
        val field = (key ushr 3).toInt()
        val wireType = (key and 0x7).toInt()
        if (field == 3 && wireType == 2) {
            val layerBytes = reader.bytes()
            val layer = parseLayer(layerBytes) ?: continue
            if (layer.name == layerName) return decodeLayerPoints(layer, z, x, y)
        } else {
            reader.skip(wireType)
        }
    }
    return emptyList()
}

/** One decoded MVT layer: keys, values and raw feature messages. */
private class Layer(
    val name: String,
    val extent: Long,
    val keys: List<String>,
    val values: List<Any>,
    val features: List<ByteArray>,
)

/** Parses a Layer message; null when it has no name. */
private fun parseLayer(bytes: ByteArray): Layer? {
    val reader = ProtoReader(bytes, 0, bytes.size)
    var name: String? = null
    var extent = 4096L // spec default
    val keys = ArrayList<String>()
    val values = ArrayList<Any>()
    val features = ArrayList<ByteArray>()
    while (!reader.atEnd) {
        val key = reader.varint()
        val field = (key ushr 3).toInt()
        val wireType = (key and 0x7).toInt()
        when {
            field == 15 && wireType == 0 -> reader.varint() // version: read and ignore
            field == 1 && wireType == 2 -> name = String(reader.bytes(), Charsets.UTF_8)
            field == 2 && wireType == 2 -> features.add(reader.bytes())
            field == 3 && wireType == 2 -> keys.add(String(reader.bytes(), Charsets.UTF_8))
            field == 4 && wireType == 2 -> values.add(decodeValue(reader.bytes()))
            field == 5 && wireType == 0 -> extent = reader.varint()
            else -> reader.skip(wireType)
        }
    }
    return name?.let { Layer(it, extent, keys, values, features) }
}

/** Properties of one feature as key/value index pairs (packed uint32 tags). */
private fun decodeTags(bytes: ByteArray, keys: List<String>, values: List<Any>): Map<String, Any> {
    val reader = ProtoReader(bytes, 0, bytes.size)
    val tags = ArrayList<Int>()
    while (!reader.atEnd) tags.add(reader.varint().toInt())
    val properties = HashMap<String, Any>()
    var i = 0
    while (i + 1 < tags.size) {
        val key = keys.getOrNull(tags[i])
        val value = values.getOrNull(tags[i + 1])
        if (key != null && value != null) properties[key] = value
        i += 2
    }
    return properties
}

/**
 * Point features of one layer: for each feature of type 1 (point), decodes the
 * MoveTo commands of the geometry into tile pixels and converts them to lat/lon.
 */
private fun decodeLayerPoints(layer: Layer, z: Int, x: Int, y: Int): List<MvtPoint> {
    val points = ArrayList<MvtPoint>()
    for (featureBytes in layer.features) {
        val reader = ProtoReader(featureBytes, 0, featureBytes.size)
        var tags: ByteArray? = null
        var type = 0L
        var geometry: ByteArray? = null
        while (!reader.atEnd) {
            val key = reader.varint()
            val field = (key ushr 3).toInt()
            val wireType = (key and 0x7).toInt()
            when {
                field == 1 && wireType == 0 -> reader.varint() // id
                field == 2 && wireType == 2 -> tags = reader.bytes()
                field == 3 && wireType == 0 -> type = reader.varint()
                field == 4 && wireType == 2 -> geometry = reader.bytes()
                else -> reader.skip(wireType)
            }
        }
        if (type != FEATURE_TYPE_POINT.toLong()) continue
        val g = geometry ?: continue
        val properties = if (tags != null) decodeTags(tags, layer.keys, layer.values) else emptyMap()
        val extent = layer.extent.toDouble()
        for ((px, py) in decodePointGeometries(g)) {
            val lon = (x + px / extent) / (1L shl z) * 360.0 - 180.0
            val lat = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * (y + py / extent) / (1L shl z)))))
            points.add(MvtPoint(properties, lat, lon))
        }
    }
    return points
}

/** Cursor-relative MoveTo points of a geometry command stream, in tile pixels. */
private fun decodePointGeometries(geometry: ByteArray): List<Pair<Double, Double>> {
    val reader = ProtoReader(geometry, 0, geometry.size)
    val packed = ArrayList<Long>()
    while (!reader.atEnd) packed.add(reader.varint())
    val points = ArrayList<Pair<Double, Double>>()
    var cursorX = 0L
    var cursorY = 0L
    var i = 0
    while (i < packed.size) {
        val command = packed[i++]
        val id = (command and 0x7).toInt()
        val count = (command ushr 3).toInt()
        when (id) {
            CMD_MOVE_TO -> repeat(count) {
                if (i + 1 >= packed.size) return points
                cursorX += zigzagDecode(packed[i])
                cursorY += zigzagDecode(packed[i + 1])
                i += 2
                points.add(cursorX.toDouble() to cursorY.toDouble())
            }
            CMD_LINE_TO -> i += 2 * count // line vertices are not points
            CMD_CLOSE_PATH -> {} // no parameters
            else -> return points // unknown command id: stop, the stream is not decodable
        }
    }
    return points
}

/** Zigzag decode: (n >>> 1) XOR -(n AND 1). */
private fun zigzagDecode(n: Long): Long = (n ushr 1) xor -(n and 1L)

/** Decodes a Value message (proto3 oneof: exactly one of its fields is set) into String/Long/Double/Boolean. */
private fun decodeValue(bytes: ByteArray): Any {
    val reader = ProtoReader(bytes, 0, bytes.size)
    while (!reader.atEnd) {
        val key = reader.varint()
        val field = (key ushr 3).toInt()
        val wireType = (key and 0x7).toInt()
        when {
            field == 1 && wireType == 2 -> return String(reader.bytes(), Charsets.UTF_8)
            field == 2 && wireType == 5 -> return Float.fromBits(reader.fixed32()).toDouble()
            field == 3 && wireType == 1 -> return Double.fromBits(reader.fixed64())
            field == 4 && wireType == 0 -> return reader.varint() // int64
            field == 5 && wireType == 0 -> return reader.varint() // uint64
            field == 6 && wireType == 0 -> return zigzagDecode(reader.varint()) // sint64
            field == 7 && wireType == 0 -> return reader.varint() != 0L // bool
            else -> reader.skip(wireType)
        }
    }
    return "" // Value with no set field decodes as the proto3 default (empty string)
}

/** Minimal protobuf wire-format reader over a byte range; skips unknown fields of any wire type. */
private class ProtoReader(private val buf: ByteArray, private var pos: Int, private val end: Int) {

    val atEnd: Boolean get() = pos >= end

    fun varint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            check(pos < end) { "truncated varint at offset $pos" }
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            check(shift <= 63) { "varint too long" }
        }
    }

    fun bytes(): ByteArray {
        val length = varint().toInt()
        check(length >= 0 && pos + length <= end) { "truncated length-delimited field" }
        val result = buf.copyOfRange(pos, pos + length)
        pos += length
        return result
    }

    fun fixed64(): Long {
        check(pos + 8 <= end) { "truncated 64-bit field" }
        var result = 0L
        for (k in 7 downTo 0) result = (result shl 8) or (buf[pos + k].toLong() and 0xFF)
        pos += 8
        return result
    }

    fun fixed32(): Int {
        check(pos + 4 <= end) { "truncated 32-bit field" }
        var result = 0
        for (k in 3 downTo 0) result = (result shl 8) or (buf[pos + k].toInt() and 0xFF)
        pos += 4
        return result
    }

    /** Skips a field of [wireType] (0 varint, 1 64-bit, 2 length-delimited, 5 32-bit). */
    fun skip(wireType: Int) {
        when (wireType) {
            0 -> varint()
            1 -> fixed64()
            2 -> bytes()
            5 -> fixed32()
            else -> throw IllegalArgumentException("unsupported protobuf wire type $wireType")
        }
    }
}
