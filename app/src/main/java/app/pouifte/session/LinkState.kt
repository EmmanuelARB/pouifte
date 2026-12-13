package app.pouifte.session

/** How a Bluetooth link looks to the rider: working, still trying, or not there. */
enum class LinkStatus { OK, SEARCHING, OFF }

/**
 * State of one Bluetooth link (trainer, heart-rate strap, cadence sensor): the [status] drives the
 * colours and the logic (can the ride begin, which devices to rescan); [text] is only what the rider
 * reads, already in the app language. Nothing ever parses [text].
 */
data class LinkState(val status: LinkStatus, val text: String) {
    val isOk: Boolean get() = status == LinkStatus.OK
}
