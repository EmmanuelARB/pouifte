package app.pouifte.domain.map

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Reads byte ranges of a remote file with HTTP `Range` requests (JDK only, also available on
 * Android). Fails loudly unless the server answers 206 with exactly the requested range: a 200
 * would mean the server ignored the range and is sending the whole 140 GB archive.
 */
class HttpRangeSource(
    private val url: String,
    private val userAgent: String = "pouifte/0.1 (personal home-trainer app)",
    private val timeoutMs: Int = 30_000,
) : RangeSource {
    // Thread-safe: the app downloads ranges on several threads through one source.
    private val requestCount = AtomicInteger()
    private val byteCount = AtomicLong()
    val requests: Int get() = requestCount.get()
    val bytesRead: Long get() = byteCount.get()

    override fun read(offset: Long, length: Int): ByteArray {
        require(length > 0) { "length must be > 0" }
        val last = offset + length - 1
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("Range", "bytes=$offset-$last")
            connection.setRequestProperty("User-Agent", userAgent)
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_PARTIAL) {
                throw IOException("Expected 206 for bytes=$offset-$last of $url, got $code")
            }
            val contentRange = connection.getHeaderField("Content-Range").orEmpty()
            // A range past the end of the file is shortened by the server: accept that, nothing else.
            val match = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""").matchEntire(contentRange)
                ?: throw IOException("Bad Content-Range '$contentRange' for $url")
            if (match.groupValues[1].toLong() != offset) {
                throw IOException("Server returned '$contentRange' for bytes=$offset-$last")
            }
            val body = connection.inputStream.use { it.readBytes() }
            requestCount.incrementAndGet()
            byteCount.addAndGet(body.size.toLong())
            return body
        } finally {
            connection.disconnect()
        }
    }
}
