package app.pouifte.domain.trip

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** User-Agent the public services expect from this app. */
internal const val USER_AGENT = "pouifte/0.1 (personal home-trainer app)"

private const val TIMEOUT_MS = 30_000

/** Raised when a service answers HTTP 429: the caller must back off instead of retrying immediately. */
class TooManyRequestsException(message: String) : IOException(message)

/** GETs [url] (extra [headers] allowed) and returns the body decoded as UTF-8. */
internal fun httpGetText(url: String, headers: Map<String, String> = emptyMap()): String =
    request("GET", url, headers, null)

/** POSTs [body] as application/json and returns the response body decoded as UTF-8. */
internal fun httpPostJson(url: String, headers: Map<String, String>, body: String): String =
    request("POST", url, headers, body)

/**
 * Blocking JDK-only HTTP, 30 s timeouts, UTF-8 everywhere. Uses java.net.HttpURLConnection (not
 * java.net.http) because that API is not available at the app's Android minSdk.
 */
private fun request(method: String, url: String, headers: Map<String, String>, jsonBody: String?): String {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.requestMethod = method
        connection.setRequestProperty("User-Agent", USER_AGENT)
        for ((name, value) in headers) connection.setRequestProperty(name, value)
        if (jsonBody != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        if (code !in 200..299) throw httpFailure(code, url, body)
        return body
    } finally {
        connection.disconnect()
    }
}

/** Non-200: a dedicated exception for 429, otherwise an IOException quoting the body's first 200 chars. */
private fun httpFailure(code: Int, url: String, body: String): IOException {
    val excerpt = body.take(200)
    return if (code == 429) TooManyRequestsException("HTTP 429 from $url: $excerpt")
    else IOException("HTTP $code from $url: $excerpt")
}
