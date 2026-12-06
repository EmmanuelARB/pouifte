package app.pouifte.domain.map

/**
 * Reads tiles from a PMTiles v3 archive through a [RangeSource], so the same
 * reader works over local files and (later) HTTP range requests.
 *
 * Tile bytes are returned RAW as stored in the archive: tile compression is
 * not applied by this reader.
 */
class PmtilesReader(private val source: RangeSource) {
    /** Root directory entries, kept in memory for the lifetime of the reader. */
    private val rootDirectory: List<Entry>

    val header: Header

    init {
        val initial = source.read(0, INITIAL_READ_SIZE)
        header = parseHeader(initial)
        rootDirectory = decodeDirectory(
            decompress(readSection(initial, header.rootDirectoryOffset, header.rootDirectoryLength), header.internalCompression),
        )
    }

    /** Leaf directories cached by their absolute start offset. */
    private val leafCache = HashMap<Long, List<Entry>>()

    /**
     * Absolute byte range of the tile (z, x, y) in the archive, or null if the
     * archive does not contain it.
     */
    fun tileLocation(z: Int, x: Int, y: Int): LongRange? {
        val tileId = zxyToTileId(z, x, y)
        var dir = rootDirectory
        var entry = findEntry(dir, tileId) ?: return null
        // Descend into leaf directories, at most 3 levels total (root + 2 leaves).
        var depth = 1
        while (entry.runLength == 0) {
            if (depth >= MAX_DIRECTORY_DEPTH) return null
            val absolute = header.leafDirectoriesOffset + entry.offset
            val leaf = leafCache.getOrPut(absolute) {
                decodeDirectory(decompress(source.read(absolute, entry.length), header.internalCompression))
            }
            dir = leaf
            entry = findEntry(dir, tileId) ?: return null
            depth++
        }
        if (tileId >= entry.tileId + entry.runLength) return null
        val start = header.tileDataOffset + entry.offset
        return start until (start + entry.length)
    }

    /** Raw stored bytes of the tile (z, x, y), or null if the archive lacks it. */
    fun tile(z: Int, x: Int, y: Int): ByteArray? {
        val range = tileLocation(z, x, y) ?: return null
        return source.read(range.first, (range.last - range.first + 1).toInt())
    }

    /**
     * Every TILE entry (runLength > 0) of the archive in tileId order,
     * descending into leaf directories, with offsets made absolute
     * (tileDataOffset added).
     */
    fun tileEntries(): Sequence<Entry> = sequence {
        for (entry in rootDirectory) {
            if (entry.runLength > 0) {
                yield(absoluteTileEntry(entry))
            } else {
                val absolute = header.leafDirectoriesOffset + entry.offset
                val leaf = leafCache.getOrPut(absolute) {
                    decodeDirectory(decompress(source.read(absolute, entry.length), header.internalCompression))
                }
                for (leafEntry in leaf) {
                    if (leafEntry.runLength > 0) yield(absoluteTileEntry(leafEntry))
                }
            }
        }
    }

    /** Root directory entries, exposed for extraction planning. */
    internal val rootEntries: List<Entry> get() = rootDirectory

    /**
     * Entries of the leaf directory referenced by a root entry with
     * runLength == 0 (empty for a tile entry), reusing the leaf cache.
     */
    internal fun leafEntries(entry: Entry): List<Entry> {
        if (entry.runLength != 0) return emptyList()
        val absolute = header.leafDirectoriesOffset + entry.offset
        return leafCache.getOrPut(absolute) {
            decodeDirectory(decompress(source.read(absolute, entry.length), header.internalCompression))
        }
    }

    private fun absoluteTileEntry(entry: Entry): Entry =
        Entry(entry.tileId, header.tileDataOffset + entry.offset, entry.length, entry.runLength)

    private fun readSection(initial: ByteArray, offset: Long, length: Long): ByteArray =
        if (offset + length <= initial.size) {
            initial.copyOfRange(offset.toInt(), (offset + length).toInt())
        } else {
            source.read(offset, length.toInt())
        }

    companion object {
        private const val INITIAL_READ_SIZE = 16384
        private const val MAX_DIRECTORY_DEPTH = 3
    }
}

/** Last entry of a tileId-sorted directory whose tileId is <= [tileId], or null (binary search). */
internal fun findEntry(directory: List<Entry>, tileId: Long): Entry? {
    var lo = 0
    var hi = directory.size - 1
    var found: Entry? = null
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val entry = directory[mid]
        if (entry.tileId <= tileId) {
            found = entry
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return found
}
