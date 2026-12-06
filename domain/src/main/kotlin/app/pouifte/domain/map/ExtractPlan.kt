package app.pouifte.domain.map

/**
 * One deduplicated stretch of tile bytes: every [tileIds] entry shares the
 * same stored bytes at [offsetInRange] (relative to the start of its
 * [DownloadRange]).
 */
data class TilePart(val tileIds: List<Long>, val offsetInRange: Int, val length: Int)

/** A contiguous byte range to download in a single request. */
data class DownloadRange(val offset: Long, val length: Int, val parts: List<TilePart>)

data class ExtractPlan(
    val ranges: List<DownloadRange>,
    val missingTileIds: List<Long>,
    val directoryBytesRead: Long,
    val directoryRequests: Int,
) {
    /** Sum of the distinct tile-content lengths covered by [ranges]. */
    val tileBytes: Long by lazy {
        // Parts are already one per distinct stored offset (see planExtract).
        ranges.sumOf { range -> range.parts.sumOf { it.length.toLong() } }
    }

    /** Total bytes the plan downloads. */
    val downloadBytes: Long by lazy { ranges.sumOf { it.length.toLong() } }
}

private data class TileHit(val offset: Long, val length: Int, val tileId: Long)
private data class TilePartRef(val offset: Long, val length: Int, val tileIds: List<Long>)

/**
 * Plans the byte-range downloads needed to extract the [wanted] tile ids from
 * the archive behind [reader]: only the root directory and the leaf
 * directories that cover at least one wanted id are read; the rest of the
 * archive is never touched.
 */
fun planExtract(
    reader: PmtilesReader,
    wanted: java.util.SortedSet<Long>,
    maxGapBytes: Int = 64 * 1024,
    maxRangeBytes: Int = 8 * 1024 * 1024,
): ExtractPlan {
    require(maxGapBytes >= 0) { "negative maxGapBytes" }
    require(maxRangeBytes > 0) { "non-positive maxRangeBytes" }

    val header = reader.header
    val rootEntries = reader.rootEntries
    // A leaf entry covers tile ids from its tileId up to the next root entry's
    // tileId - 1 (unbounded for the last one).
    val leafSpanEnd = HashMap<Entry, Long>()
    for ((index, entry) in rootEntries.withIndex()) {
        if (entry.runLength == 0) {
            leafSpanEnd[entry] = if (index + 1 < rootEntries.size) rootEntries[index + 1].tileId - 1 else Long.MAX_VALUE
        }
    }

    val missing = ArrayList<Long>()
    val hits = ArrayList<TileHit>()
    var directoryBytesRead = header.rootDirectoryLength
    var directoryRequests = 1
    val loadedLeaves = HashSet<Long>()
    for (id in wanted) {
        val rootEntry = findEntry(rootEntries, id)
        var resolved: Entry? = null
        if (rootEntry != null) {
            if (rootEntry.runLength > 0) {
                if (id < rootEntry.tileId + rootEntry.runLength) resolved = rootEntry
            } else if (id <= leafSpanEnd.getValue(rootEntry)) {
                if (loadedLeaves.add(rootEntry.offset)) {
                    directoryBytesRead += rootEntry.length
                    directoryRequests++
                }
                val leafEntry = findEntry(reader.leafEntries(rootEntry), id)
                if (leafEntry != null && leafEntry.runLength > 0 && id < leafEntry.tileId + leafEntry.runLength) {
                    resolved = leafEntry
                }
            }
        }
        if (resolved == null) {
            missing.add(id)
        } else {
            hits.add(TileHit(header.tileDataOffset + resolved.offset, resolved.length, id))
        }
    }

    // Deduplicate content: one part per distinct absolute byte offset, holding
    // every tile id that shares those bytes.
    val parts = hits
        .groupBy { it.offset }
        .map { (offset, group) -> TilePartRef(offset, group.first().length, group.map { it.tileId }) }
        .sortedBy { it.offset }

    val ranges = ArrayList<DownloadRange>()
    var start = 0L
    var end = 0L
    var current = ArrayList<TilePartRef>()
    fun flushCurrent() {
        if (current.isEmpty()) return
        // Hit offsets are already absolute (tile data section included).
        val rangeStart = current.first().offset
        val rangeEnd = current.last().offset + current.last().length
        val partList = current.map { TilePart(it.tileIds, (it.offset - rangeStart).toInt(), it.length) }
        ranges.add(DownloadRange(rangeStart, (rangeEnd - rangeStart).toInt(), partList))
        current = ArrayList()
    }
    for (part in parts) {
        if (current.isEmpty()) {
            start = part.offset
            end = part.offset + part.length
            current.add(part)
            continue
        }
        val gap = part.offset - end
        val mergedEnd = part.offset + part.length
        if (gap <= maxGapBytes && mergedEnd - start <= maxRangeBytes) {
            current.add(part)
            end = mergedEnd
        } else {
            flushCurrent()
            start = part.offset
            end = mergedEnd
            current.add(part)
        }
    }
    flushCurrent()
    return ExtractPlan(ranges, missing, directoryBytesRead, directoryRequests)
}

/**
 * Downloads every [ExtractPlan.ranges] entry of [plan] through [source] with
 * one [RangeSource.read] per range and calls [onTile] for every tile id of
 * every part with a copy of its bytes.
 */
fun executePlan(source: RangeSource, plan: ExtractPlan, onTile: (tileId: Long, bytes: ByteArray) -> Unit) {
    for (range in plan.ranges) {
        val data = source.read(range.offset, range.length)
        for (part in range.parts) {
            val bytes = data.copyOfRange(part.offsetInRange, part.offsetInRange + part.length)
            for (tileId in part.tileIds) onTile(tileId, bytes)
        }
    }
}
