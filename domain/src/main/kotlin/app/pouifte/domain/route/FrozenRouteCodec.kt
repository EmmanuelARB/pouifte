package app.pouifte.domain.route

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Versioned little-endian binary format for a frozen route, so a frozen trip can be stored as a file:
 * magic "PRTE" (4 bytes), version uint8, point count int32, then lat[] and lon[] as float64,
 * elevations as float32.
 */
object FrozenRouteCodec {
    private val MAGIC = byteArrayOf(0x50, 0x52, 0x54, 0x45) // "PRTE"
    private const val VERSION: Int = 1
    private const val POINT_BYTES = 8 + 8 + 4
    private const val HEADER_BYTES = 4 + 1 + 4

    fun encode(route: FrozenRoute): ByteArray {
        val n = route.pointCount
        val out = ByteArrayOutputStream(HEADER_BYTES + n * POINT_BYTES)
        out.write(MAGIC)
        out.write(VERSION)
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array())
        val body = ByteBuffer.allocate(n * POINT_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) body.putDouble(route.latitudeAt(i))
        for (i in 0 until n) body.putDouble(route.longitudeAt(i))
        for (i in 0 until n) body.putFloat(route.elevationAt(i).toFloat())
        out.write(body.array())
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): FrozenRoute {
        require(bytes.size >= HEADER_BYTES) {
            "truncated data: ${bytes.size} bytes, need at least $HEADER_BYTES"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4)
        buf.get(magic)
        require(magic.contentEquals(MAGIC)) { "bad magic: expected \"PRTE\"" }
        val version = buf.get().toInt() and 0xFF
        require(version == VERSION) { "unsupported version: $version (expected $VERSION)" }
        val n = buf.int
        require(n >= 2) { "bad point count: $n" }
        require(bytes.size >= HEADER_BYTES + n.toLong() * POINT_BYTES) {
            "truncated data: ${bytes.size} bytes, need ${HEADER_BYTES + n.toLong() * POINT_BYTES} for $n points"
        }
        val lats = DoubleArray(n)
        val lons = DoubleArray(n)
        val eles = DoubleArray(n)
        for (i in 0 until n) lats[i] = buf.double
        for (i in 0 until n) lons[i] = buf.double
        for (i in 0 until n) eles[i] = buf.float.toDouble()
        return FrozenRoute(lats, lons, eles)
    }
}
