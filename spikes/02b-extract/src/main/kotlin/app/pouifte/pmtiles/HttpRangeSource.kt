package app.pouifte.pmtiles

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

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
    var requests = 0
        private set
    var bytesRead = 0L
        private set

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
            requests++
            bytesRead += body.size
            return body
        } finally {
            connection.disconnect()
        }
    }
}
