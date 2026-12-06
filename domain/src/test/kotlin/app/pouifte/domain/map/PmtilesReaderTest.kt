package app.pouifte.domain.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

private class CountingRangeSource(private val delegate: RangeSource) : RangeSource {
    var readCount = 0
        private set

    override fun read(offset: Long, length: Int): ByteArray {
        readCount++
        return delegate.read(offset, length)
    }
}

class PmtilesReaderTest {
    private val fixture = File("fixtures/paris-small.pmtiles")
    private val reader by lazy { PmtilesReader(FileRangeSource(fixture)) }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `parses fixture header`() {
        val header = reader.header
        assertEquals(0, header.minZoom)
        assertEquals(14, header.maxZoom)
        assertEquals(18L, header.numAddressedTiles)
        assertEquals(18L, header.numTileEntries)
        assertEquals(18L, header.numTileContents)
        assertTrue(header.clustered)
        assertEquals(2, header.internalCompression)
        assertEquals(2, header.tileCompression)
        assertEquals(1, header.tileType)
        assertEquals(2.34, header.minPositionLon, 1e-6)
        assertEquals(2.36, header.maxPositionLon, 1e-6)
        assertEquals(48.85, header.minPositionLat, 1e-6)
        assertEquals(48.86, header.maxPositionLat, 1e-6)
    }

    @Test
    fun `rejects bad magic and short buffers`() {
        val short = ByteArray(126)
        try {
            parseHeader(short)
            throw AssertionError("expected IllegalArgumentException for short buffer")
        } catch (expected: IllegalArgumentException) {
        }
        val badMagic = ByteArray(127)
        badMagic[0] = 'X'.code.toByte()
        try {
            parseHeader(badMagic)
            throw AssertionError("expected IllegalArgumentException for bad magic")
        } catch (expected: IllegalArgumentException) {
        }
        val badVersion = ByteArray(127)
        badVersion[0] = 'P'.code.toByte()
        badVersion[1] = 'M'.code.toByte()
        badVersion[2] = 'T'.code.toByte()
        badVersion[3] = 'i'.code.toByte()
        badVersion[4] = 'l'.code.toByte()
        badVersion[5] = 'e'.code.toByte()
        badVersion[6] = 's'.code.toByte()
        badVersion[7] = 2
        try {
            parseHeader(badVersion)
            throw AssertionError("expected IllegalArgumentException for bad version")
        } catch (expected: IllegalArgumentException) {
        }
    }

    @Test
    fun `tiles match expected sizes and sha256 from expected-tiles dot txt`() {
        for (line in File("fixtures/expected-tiles.txt").readLines()) {
            if (line.isBlank()) continue
            val parts = line.trim().split(" ")
            val (z, x, y) = Triple(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
            val tile = reader.tile(z, x, y)
            if (parts[3] == "MISSING") {
                assertNull("z=$z x=$x y=$y", tile)
            } else {
                val size = parts[3].toInt()
                assertEquals("z=$z x=$x y=$y", size, tile?.size)
                assertEquals("z=$z x=$x y=$y", parts[4], tile?.let { sha256(it) })
            }
        }
    }

    @Test
    fun `tileEntries yields 18 tile entries in tileId order inside the file`() {
        val entries = reader.tileEntries().toList()
        assertEquals(18, entries.size)
        assertEquals(18L, entries.sumOf { it.runLength.toLong() })
        val header = reader.header
        var previous = Long.MIN_VALUE
        for (entry in entries) {
            assertTrue("tileIds not strictly increasing at ${entry.tileId}", entry.tileId > previous)
            previous = entry.tileId
            val start = entry.offset // tileEntries() yields absolute offsets
            assertTrue("range before tile data at ${entry.tileId}", start >= header.tileDataOffset)
            assertTrue("range after tile data at ${entry.tileId}", start + entry.length <= header.tileDataOffset + header.tileDataLength)
        }
        assertEquals(66795, entries.first().length) // matches expected-tiles.txt line 1
    }

    @Test
    fun `repeated lookup of a missing tile does not re-read the root directory`() {
        val source = CountingRangeSource(FileRangeSource(fixture))
        val reader = PmtilesReader(source)
        val readsAfterConstruction = source.readCount
        // (14, 8298, 5676) is MISSING per expected-tiles.txt: no data reads at all.
        assertNull(reader.tile(14, 8298, 5676))
        assertEquals(readsAfterConstruction, source.readCount)
        assertNull(reader.tile(14, 8298, 5676))
        assertEquals(readsAfterConstruction, source.readCount)
        assertFalse(source.readCount > readsAfterConstruction)
    }
}
