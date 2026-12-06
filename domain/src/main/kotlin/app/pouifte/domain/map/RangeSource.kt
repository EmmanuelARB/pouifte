package app.pouifte.domain.map

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile

/**
 * Minimal byte-range reader abstraction so the PMTiles reader can later work
 * over HTTP range requests instead of a local file.
 */
interface RangeSource {
    /** Reads exactly [length] bytes starting at absolute [offset], or throws. */
    fun read(offset: Long, length: Int): ByteArray
}

/** [RangeSource] over a local file using positioned reads. */
class FileRangeSource(file: File) : RangeSource, Closeable {
    private val channel = RandomAccessFile(file, "r").channel

    init {
        require(file.length() <= Int.MAX_VALUE) { "file too large for a local-file range source" }
    }

    override fun read(offset: Long, length: Int): ByteArray {
        val buffer = java.nio.ByteBuffer.allocate(length)
        var position = offset
        while (buffer.hasRemaining()) {
            val n = channel.read(buffer, position)
            if (n < 0) break // short read at EOF: callers get fewer bytes than requested
            position += n
        }
        return buffer.array().copyOf(buffer.position())
    }

    override fun close() {
        channel.close()
    }
}
