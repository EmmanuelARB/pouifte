package app.pouifte.domain.map

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.TreeSet

class ExtractPlanTest {
    private val fixture = File("fixtures/paris-small.pmtiles")
    private val referenceDir = File("../spikes/02-pmtiles/out")

    @Test
    fun `plan covers every archive tile with exact bytes`() {
        FileRangeSource(fixture).use { source ->
            val reader = PmtilesReader(source)
            val entries = reader.tileEntries().toList()
            val wanted = TreeSet<Long>()
            for (entry in entries) wanted.add(entry.tileId)
            val plan = planExtract(reader, wanted)
            assertTrue("missing: ${plan.missingTileIds}", plan.missingTileIds.isEmpty())
            assertEquals(entries.distinctBy { it.offset }.sumOf { it.length.toLong() }, plan.tileBytes)
            val bytes = HashMap<Long, ByteArray>()
            executePlan(source, plan) { id, data -> bytes[id] = data }
            for (entry in entries) {
                val (z, x, y) = tileIdToZxy(entry.tileId)
                assertArrayEquals("tile $z/$x/$y", reader.tile(z, x, y), bytes[entry.tileId])
            }
        }
    }

    @Test
    fun `merges parts into few ranges according to gap and size limits`() {
        FileRangeSource(fixture).use { source ->
            val reader = PmtilesReader(source)
            val wanted = TreeSet<Long>()
            for (entry in reader.tileEntries()) wanted.add(entry.tileId)
            val tight = planExtract(reader, wanted, maxGapBytes = 0, maxRangeBytes = Int.MAX_VALUE)
            val parts = tight.ranges.flatMap { it.parts }.distinctBy { it.offsetInRange }
                .sortedBy { it.offsetInRange }
            var groups = if (parts.isEmpty()) 0 else 1
            for (i in 1 until parts.size) {
                if (parts[i].offsetInRange != parts[i - 1].offsetInRange + parts[i - 1].length) groups++
            }
            assertEquals("maxGapBytes=0 keeps only contiguous parts together", groups, tight.ranges.size)
            val merged = planExtract(reader, wanted, maxGapBytes = Int.MAX_VALUE, maxRangeBytes = Int.MAX_VALUE)
            assertEquals(1, merged.ranges.size)
            assertEquals(tight.tileBytes, merged.tileBytes)
        }
    }

    @Test
    fun `missing tiles are reported`() {
        FileRangeSource(fixture).use { source ->
            val reader = PmtilesReader(source)
            val entries = reader.tileEntries().toList()
            val last = entries.last()
            val absent = last.tileId + 1
            val wanted = TreeSet<Long>()
            wanted.add(last.tileId)
            wanted.add(absent)
            val plan = planExtract(reader, wanted)
            assertEquals(listOf(absent), plan.missingTileIds)
            assertTrue(
                "present tile not planned",
                plan.ranges.any { range -> range.parts.any { part -> part.tileIds.contains(last.tileId) } },
            )
        }
    }

    @Test
    fun `reference corridor cover includes every tile of the reference archive`() {
        val geo = File(referenceDir, "corridor-5km.geojson")
        val archive = File(referenceDir, "corridor-5km-z14.pmtiles")
        assumeTrue(geo.isFile && archive.isFile)
        val cover = coverTiles(readMultiPolygonGeoJson(geo), 14)
        FileRangeSource(archive).use { source ->
            val reader = PmtilesReader(source)
            val reference = TreeSet<Long>()
            for (entry in reader.tileEntries()) {
                for (k in 0 until entry.runLength) reference.add(entry.tileId + k)
            }
            val notCovered = TreeSet<Long>(reference)
            notCovered.removeAll(cover)
            val extra = TreeSet<Long>(cover)
            extra.removeAll(reference)
            println(
                "cover=${cover.size} reference=${reference.size} " +
                    "cover-reference=${extra.size} reference-cover=${notCovered.size}"
            )
            assertTrue("reference tiles missing from cover: $notCovered", notCovered.isEmpty())
            println("cover/reference=${cover.size.toDouble() / reference.size}")
        }
    }

    @Test
    fun `plans the extraction of the reference cover from the reference archive`() {
        val geo = File(referenceDir, "corridor-5km.geojson")
        val archive = File(referenceDir, "corridor-5km-z14.pmtiles")
        assumeTrue(geo.isFile && archive.isFile)
        val cover = coverTiles(readMultiPolygonGeoJson(geo), 14)
        FileRangeSource(archive).use { source ->
            val reader = PmtilesReader(source)
            val plan = planExtract(reader, cover)
            println(
                "ranges=${plan.ranges.size} downloadBytes=${plan.downloadBytes} tileBytes=${plan.tileBytes} " +
                    "directoryRequests=${plan.directoryRequests} directoryBytesRead=${plan.directoryBytesRead} " +
                    "missing=${plan.missingTileIds.size}"
            )
            assertTrue(plan.directoryRequests >= 1)
        }
    }
}
