package app.pouifte.domain.map

import org.junit.Assert.assertEquals
import org.junit.Test

class DirectoryTest {
    private fun writeVarint(value: Long, out: ArrayList<Byte>) {
        var v = value
        while (true) {
            val b = (v and 0x7f).toInt()
            v = v ushr 7
            if (v == 0L) {
                out.add(b.toByte())
                break
            }
            out.add((b or 0x80).toByte())
        }
    }

    /** Serializes the given entries with raw stored offsets (offset+1, 0 = contiguous). */
    private fun buildDirectory(stored: List<Entry>): ByteArray {
        val out = ArrayList<Byte>()
        writeVarint(stored.size.toLong(), out)
        var previous = 0L
        for ((i, entry) in stored.withIndex()) {
            val tileId = entry.tileId
            writeVarint(tileId - previous, out)
            previous = tileId
        }
        for (entry in stored) writeVarint(entry.runLength.toLong(), out)
        for (entry in stored) writeVarint(entry.length.toLong(), out)
        for (entry in stored) writeVarint(entry.offset, out)
        return out.toByteArray()
    }

    @Test
    fun `decodes delta tileIds, runLengths, lengths and contiguous offsets`() {
        // Entries (tileId, offset, length, runLength); offset 0 = contiguous with previous.
        val expected = listOf(
            Entry(5, 0, 10, 1),
            Entry(6, 10, 20, 1),
            Entry(9, 100, 5, 2),
            Entry(20, 105, 50, 0),
        )
        // Stored offsets: first entry real offset 0 -> stored 1; 3rd entry stored 100+1;
        // 2nd and 4th stored 0 (contiguous).
        val stored = listOf(
            Entry(5, 1, 10, 1),
            Entry(6, 0, 20, 1),
            Entry(9, 101, 5, 2),
            Entry(20, 0, 50, 0),
        )
        val decoded = decodeDirectory(buildDirectory(stored))
        assertEquals(expected, decoded)
    }

    @Test
    fun `decodes empty directory`() {
        assertEquals(emptyList<Entry>(), decodeDirectory(byteArrayOf(0)))
    }
}

class FindEntryTest {
    private val dir = listOf(Entry(5, 0, 1, 1), Entry(9, 1, 1, 2), Entry(20, 2, 1, 0))

    @org.junit.Test
    fun findsLastEntryNotAfterTheId() {
        org.junit.Assert.assertNull(findEntry(dir, 4))
        org.junit.Assert.assertEquals(5L, findEntry(dir, 5)!!.tileId)
        org.junit.Assert.assertEquals(9L, findEntry(dir, 10)!!.tileId)
        org.junit.Assert.assertEquals(20L, findEntry(dir, 1_000)!!.tileId)
        org.junit.Assert.assertNull(findEntry(emptyList(), 1))
    }
}
