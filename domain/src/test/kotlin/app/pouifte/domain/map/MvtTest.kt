package app.pouifte.domain.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.GZIPOutputStream

private fun encodeVarint(value: Long): ByteArray {
    val out = ByteArrayOutputStream()
    var v = value
    while (true) {
        if (v and 0x7F.inv() == 0L) {
            out.write(v.toInt())
            return out.toByteArray()
        }
        out.write(((v and 0x7F) or 0x80).toInt())
        v = v ushr 7
    }
}

private fun tag(field: Int, wireType: Int): ByteArray = encodeVarint(((field shl 3) or wireType).toLong())

private fun varintField(field: Int, value: Long): ByteArray = tag(field, 0) + encodeVarint(value)

private fun lengthDelimited(field: Int, payload: ByteArray): ByteArray =
    tag(field, 2) + encodeVarint(payload.size.toLong()) + payload

private fun bytesOf(s: String): ByteArray = s.toByteArray(Charsets.UTF_8)

/** Value message carrying a proto3 string (field 1). */
private fun stringValue(s: String): ByteArray = tag(1, 2) + encodeVarint(bytesOf(s).size.toLong()) + bytesOf(s)

/** Value message carrying a proto3 int64 (field 4). */
private fun int64Value(v: Long): ByteArray = tag(4, 0) + encodeVarint(v)

/** Value message carrying a proto3 sint64 (field 6, zigzag encoded). */
private fun sint64Value(v: Long): ByteArray = tag(6, 0) + encodeVarint((v shl 1) xor (v shr 63))

/** Value message carrying a proto3 double (field 3, 64-bit little endian). */
private fun doubleValue(v: Double): ByteArray =
    tag(3, 1) + ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putLong(java.lang.Double.doubleToLongBits(v)).array()

/** Value message carrying a proto3 float (field 2, 32-bit little endian). */
private fun floatValue(v: Float): ByteArray =
    tag(2, 5) + ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putInt(java.lang.Float.floatToIntBits(v)).array()

/** Value message carrying a proto3 bool (field 7). */
private fun boolValue(v: Boolean): ByteArray = tag(7, 0) + encodeVarint(if (v) 1L else 0L)

/** A one-point feature whose geometry is MoveTo(5, -3) from the (0,0) cursor. */
private fun pointFeature(vararg tagPairs: Int): ByteArray {
    val packedTags = tagPairs.fold(ByteArray(0)) { acc, t -> acc + encodeVarint(t.toLong()) }
    val geometry = encodeVarint(9L) + encodeVarint(10L) + encodeVarint(5L) // MoveTo count=1, dz=5, dy zigzag -3
    return lengthDelimited(2, packedTags) + varintField(3, 1) + lengthDelimited(4, geometry)
}

class MvtTest {

    private val reader by lazy { PmtilesReader(FileRangeSource(File("fixtures/paris-small.pmtiles"))) }

    @Test
    fun `gunzipIfNeeded decompresses gzip and passes other bytes through`() {
        val original = "tile-bytes-\u00e9\u00e0".toByteArray(Charsets.UTF_8)
        val gzipBuffer = ByteArrayOutputStream()
        GZIPOutputStream(gzipBuffer).use { it.write(original) }
        val gzipped = gzipBuffer.toByteArray()
        assertTrue(gzipped[0] == 0x1f.toByte() && gzipped[1] == 0x8b.toByte())
        assertEquals("same content after decompression", "tile-bytes-\u00e9\u00e0", String(gunzipIfNeeded(gzipped), Charsets.UTF_8))
        val untouched = byteArrayOf(0x0a, 0x05, 0x68, 0x65, 0x6c, 0x6c, 0x6f)
        assertSame("non-gzip bytes must be returned unchanged", untouched, gunzipIfNeeded(untouched))
    }

    @Test
    fun `places layer of tile 12 2074 1409 decodes 114 named places`() {
        val raw = reader.tile(12, 2074, 1409)!!
        val tile = gunzipIfNeeded(raw)
        val points = decodePointLayer(tile, "places", 12, 2074, 1409)
        assertEquals(114, points.size)

        val paris = points.first { it.properties["name"] == "Paris" }
        assertEquals("locality", paris.properties["kind"])
        assertEquals(2133111L, paris.properties["population"])
        assertEquals(48.85349, paris.lat, 1e-4)
        assertEquals(2.34839, paris.lon, 1e-4)

        val kremlin = points.first { it.properties["name"] == "Le Kremlin-Bicêtre" }
        assertEquals(24380L, kremlin.properties["population"])

        val ivry = points.first { it.properties["name"] == "Ivry-sur-Seine" }
        assertEquals(48.81223, ivry.lat, 1e-4)
        assertEquals(2.38725, ivry.lon, 1e-4)
    }

    @Test
    fun `returns empty list when the tile has no such layer`() {
        val raw = reader.tile(12, 2074, 1409)!!
        val points = decodePointLayer(gunzipIfNeeded(raw), "no-such-layer", 12, 2074, 1409)
        assertTrue(points.isEmpty())
    }

    @Test
    fun `decodes string int64 sint64 double float and bool values and skips unknown fields`() {
        // Keys/values of the synthetic layer: one key per value type.
        val keys = listOf("name", "count", "delta", "ratio", "ratioF", "flag")
        val values = listOf(
            stringValue("hello"), int64Value(1234567890123L), sint64Value(-42L),
            doubleValue(3.25), floatValue(1.5f), boolValue(true),
        )
        val feature = pointFeature(0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5)
        var layer = varintField(15, 15) + lengthDelimited(1, bytesOf("value_types"))
        for (key in keys) layer += lengthDelimited(3, bytesOf(key))
        for (value in values) layer += lengthDelimited(4, value)
        layer += lengthDelimited(2, feature)
        layer += varintField(5, 256) // extent
        layer += varintField(98, 7777L) // unknown varint field in the layer, must be skipped
        layer += tag(100, 1) + ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putLong(0L).array() // unknown 64-bit field, skipped

        var tile = lengthDelimited(3, layer)
        tile += varintField(99, 123456789L) // unknown varint field in the tile, must be skipped
        tile += lengthDelimited(101, byteArrayOf(0x01, 0x02)) // unknown length-delimited field, skipped

        val points = decodePointLayer(tile, "value_types", 10, 500, 300)
        assertEquals(1, points.size)
        val p = points[0]
        assertEquals("hello", p.properties["name"])
        assertEquals(1234567890123L, p.properties["count"])
        assertEquals(-42L, p.properties["delta"])
        assertEquals(3.25, p.properties["ratio"] as Double, 0.0)
        assertEquals(1.5, p.properties["ratioF"] as Double, 1e-6)
        assertEquals(true, p.properties["flag"])

        // MoveTo dz=5 dy=-3 in tile (10, 500, 300) with extent 256.
        assertEquals(-4.2118835, p.lon, 1e-6)
        assertEquals(59.5364068, p.lat, 1e-6)
    }
}
