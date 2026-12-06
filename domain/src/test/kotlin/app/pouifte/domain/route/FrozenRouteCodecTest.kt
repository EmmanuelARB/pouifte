package app.pouifte.domain.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class FrozenRouteCodecTest {

    /** Small synthetic zig-zag route with varied elevations. */
    private fun sampleRoute(): FrozenRoute {
        val n = 17
        val lats = DoubleArray(n) { 48.0 + it * 0.001 }
        val lons = DoubleArray(n) { 2.0 + it * 0.002 }
        val eles = DoubleArray(n) { 37.0 + it * 1.5 }
        return FrozenRoute(lats, lons, eles)
    }

    @Test
    fun `round trip preserves points, length and elevations`() {
        val route = sampleRoute()
        val decoded = FrozenRouteCodec.decode(FrozenRouteCodec.encode(route))
        assertEquals(route.pointCount, decoded.pointCount)
        assertEquals(route.lengthM, decoded.lengthM, 1e-6)
        for (i in 0 until route.pointCount) {
            assertEquals(route.latitudeAt(i), decoded.latitudeAt(i), 0.0)
            assertEquals(route.longitudeAt(i), decoded.longitudeAt(i), 0.0)
            assertEquals(route.elevationAt(i), decoded.elevationAt(i), 1e-3)
        }
    }

    @Test
    fun `encoded bytes are little-endian with PRTE header`() {
        val bytes = FrozenRouteCodec.encode(sampleRoute())
        assertEquals("PRTE", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals(1, bytes[4].toInt() and 0xFF)
        val n = java.nio.ByteBuffer.wrap(bytes, 5, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
        assertEquals(17, n)
    }

    @Test
    fun `bad magic throws IllegalArgumentException`() {
        val bytes = FrozenRouteCodec.encode(sampleRoute())
        bytes[0] = 0x58 // 'X'
        try {
            FrozenRouteCodec.decode(bytes)
            throw AssertionError("expected IllegalArgumentException for bad magic")
        } catch (expected: IllegalArgumentException) {
        }
    }

    @Test
    fun `bad version throws IllegalArgumentException`() {
        val bytes = FrozenRouteCodec.encode(sampleRoute())
        bytes[4] = 2
        try {
            FrozenRouteCodec.decode(bytes)
            throw AssertionError("expected IllegalArgumentException for bad version")
        } catch (expected: IllegalArgumentException) {
        }
    }

    @Test
    fun `truncated arrays throw IllegalArgumentException`() {
        val bytes = FrozenRouteCodec.encode(sampleRoute())
        for (cut in intArrayOf(0, 4, 9, bytes.size / 2, bytes.size - 1)) {
            try {
                FrozenRouteCodec.decode(bytes.copyOf(cut))
                throw AssertionError("expected IllegalArgumentException for truncation to $cut bytes")
            } catch (expected: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun `round trip on a pseudo-random long route keeps length within 1e-6`() {
        val rnd = Random(7)
        val n = 500
        val lats = DoubleArray(n) { 44.0 + rnd.nextDouble() * 0.5 }
        val lons = DoubleArray(n) { 4.0 + rnd.nextDouble() * 0.5 }
        val eles = DoubleArray(n) { 200.0 + rnd.nextDouble() * 800.0 }
        val route = FrozenRoute(lats, lons, eles)
        val decoded = FrozenRouteCodec.decode(FrozenRouteCodec.encode(route))
        assertEquals(n, decoded.pointCount)
        assertEquals(route.lengthM, decoded.lengthM, 1e-6)
    }
}
