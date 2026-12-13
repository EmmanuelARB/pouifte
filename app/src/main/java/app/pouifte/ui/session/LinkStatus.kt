package app.pouifte.ui.session

/** How a Bluetooth link looks to the rider: working, still trying, or not there. */
enum class LinkStatus { OK, SEARCHING, OFF }

private val FAILURE_WORDS = listOf(
    "absent", "introuvable", "déconnecté", "impossible", "désactivé", "sans", "service absent",
    "not found", "disconnected", "missing", "failed", "off", "no sensor", "without",
)

/**
 * Derives the status from the state flag and the text the connection reports: "searching" and
 * "connecting" texts are in progress, a final failure ("absent", "déconnecté"…) is not.
 */
fun linkStatus(connected: Boolean, detail: String): LinkStatus = when {
    connected -> LinkStatus.OK
    FAILURE_WORDS.any { detail.contains(it, ignoreCase = true) } -> LinkStatus.OFF
    else -> LinkStatus.SEARCHING
}
