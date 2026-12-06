package app.pouifte.domain.map

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

/**
 * PMTiles v3 archive layout as defined by https://github.com/protomaps/PMTiles (v3 spec).
 * All offsets are absolute byte positions in the archive; header fields are little-endian.
 */
data class Header(
    val rootDirectoryOffset: Long,
    val rootDirectoryLength: Long,
    val metadataOffset: Long,
    val metadataLength: Long,
    val leafDirectoriesOffset: Long,
    val leafDirectoriesLength: Long,
    val tileDataOffset: Long,
    val tileDataLength: Long,
    val numAddressedTiles: Long,
    val numTileEntries: Long,
    val numTileContents: Long,
    val clustered: Boolean,
    val internalCompression: Int,
    val tileCompression: Int,
    val tileType: Int,
    val minZoom: Int,
    val maxZoom: Int,
    val minPositionLon: Double,
    val minPositionLat: Double,
    val maxPositionLon: Double,
    val maxPositionLat: Double,
    val centerZoom: Int,
    val centerLon: Double,
    val centerLat: Double,
)

/** Compression codes as defined by the v3 spec. */
object Compression {
    const val UNKNOWN = 0
    const val NONE = 1
    const val GZIP = 2
    const val BROTLI = 3
    const val ZSTD = 4
}

/** Tile type codes as defined by the v3 spec. */
object TileType {
    const val MVT = 1
}

/** One directory entry. [offset] is relative to the section the entry belongs to. */
data class Entry(val tileId: Long, val offset: Long, val length: Int, val runLength: Int)

private const val MAGIC = "PMTiles"
private const val HEADER_SIZE = 127
private const val VERSION = 3

private fun u32le(bytes: ByteArray, offset: Int): Long {
    var v = 0L
    for (i in 0 until 4) v = v or ((bytes[offset + i].toLong() and 0xff) shl (8 * i))
    return v
}

private fun u64le(bytes: ByteArray, offset: Int): Long {
    var v = 0L
    for (i in 0 until 8) v = v or ((bytes[offset + i].toLong() and 0xff) shl (8 * i))
    return v
}

private fun i32le(bytes: ByteArray, offset: Int): Int {
    var v = 0
    for (i in 0 until 4) v = v or ((bytes[offset + i].toInt() and 0xff) shl (8 * i))
    return v
}

/**
 * Parses the 127-byte PMTiles v3 header (little-endian).
 * @throws IllegalArgumentException on a short buffer, bad magic, or unsupported version.
 */
fun parseHeader(bytes: ByteArray): Header {
    if (bytes.size < HEADER_SIZE) {
        throw IllegalArgumentException("not a PMTiles header: expected at least $HEADER_SIZE bytes, got ${bytes.size}")
    }
    val magic = String(bytes, 0, 7, Charsets.US_ASCII)
    if (magic != MAGIC) throw IllegalArgumentException("not a PMTiles archive: bad magic \"$magic\"")
    val version = bytes[7].toInt() and 0xff
    if (version != VERSION) throw IllegalArgumentException("unsupported PMTiles version $version (expected $VERSION)")

    fun pos(i: Int) = i32le(bytes, i) / 1e7

    return Header(
        rootDirectoryOffset = u64le(bytes, 8),
        rootDirectoryLength = u64le(bytes, 16),
        metadataOffset = u64le(bytes, 24),
        metadataLength = u64le(bytes, 32),
        leafDirectoriesOffset = u64le(bytes, 40),
        leafDirectoriesLength = u64le(bytes, 48),
        tileDataOffset = u64le(bytes, 56),
        tileDataLength = u64le(bytes, 64),
        numAddressedTiles = u64le(bytes, 72),
        numTileEntries = u64le(bytes, 80),
        numTileContents = u64le(bytes, 88),
        clustered = (bytes[96].toInt() and 0xff) == 1,
        internalCompression = bytes[97].toInt() and 0xff,
        tileCompression = bytes[98].toInt() and 0xff,
        tileType = bytes[99].toInt() and 0xff,
        minZoom = bytes[100].toInt() and 0xff,
        maxZoom = bytes[101].toInt() and 0xff,
        minPositionLon = pos(102),
        minPositionLat = pos(106),
        maxPositionLon = pos(110),
        maxPositionLat = pos(114),
        centerZoom = bytes[118].toInt() and 0xff,
        centerLon = pos(119),
        centerLat = pos(123),
    )
}

/** Decompresses a spec-compressed section (internal or tile compression code). */
fun decompress(bytes: ByteArray, compression: Int): ByteArray = when (compression) {
    Compression.NONE -> bytes
    Compression.GZIP -> GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
    else -> throw IllegalArgumentException("unsupported compression code $compression (expected 1 none or 2 gzip)")
}

/** Reads an unsigned LEB128 (protobuf) varint; supports values up to 64 bits. */
internal fun readVarint(bytes: ByteArray, index: Int): Pair<Long, Int> {
    var value = 0L
    var shift = 0
    var i = index
    while (true) {
        if (i >= bytes.size) throw IllegalArgumentException("truncated varint in directory data")
        val b = bytes[i].toInt() and 0xff
        i++
        value = value or ((b and 0x7f).toLong() shl shift)
        if (b and 0x80 == 0) break
        shift += 7
        if (shift >= 64) throw IllegalArgumentException("varint too long for 64-bit value")
    }
    return value to i
}

/**
 * Decodes a serialized directory: a varint entry count, then entry-count
 * delta-encoded tileIds (cumulative sum starting at 0), then runLengths,
 * lengths, and offsets. A stored offset of 0 for an entry after the first
 * means the section is contiguous with the previous entry; otherwise the
 * stored value is (real offset + 1).
 */
fun decodeDirectory(decompressed: ByteArray): List<Entry> {
    var i = 0
    val (count, afterCount) = readVarint(decompressed, i)
    i = afterCount
    val n = count.toInt()
    val tileIds = LongArray(n)
    var cumulative = 0L
    for (k in 0 until n) {
        val (delta, after) = readVarint(decompressed, i)
        i = after
        cumulative += delta
        tileIds[k] = cumulative
    }
    val runLengths = IntArray(n)
    for (k in 0 until n) {
        val (v, after) = readVarint(decompressed, i)
        i = after
        runLengths[k] = v.toInt()
    }
    val lengths = IntArray(n)
    for (k in 0 until n) {
        val (v, after) = readVarint(decompressed, i)
        i = after
        lengths[k] = v.toInt()
    }
    val offsets = LongArray(n)
    for (k in 0 until n) {
        val (v, after) = readVarint(decompressed, i)
        i = after
        offsets[k] = if (v == 0L && k > 0) offsets[k - 1] + lengths[k - 1] else v - 1
    }
    return List(n) { k -> Entry(tileIds[k], offsets[k], lengths[k], runLengths[k]) }
}
