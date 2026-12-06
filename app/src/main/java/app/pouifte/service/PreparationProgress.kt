package app.pouifte.service

import kotlinx.coroutines.flow.MutableStateFlow

/** Where a trip preparation is: phase text and, when the phase counts things, the fraction done (0..1). */
data class PrepStatus(val text: String, val fraction: Float?)

/** Trips being prepared right now in this process; read by the trips list. */
object PreparationProgress {
    val flow = MutableStateFlow<Map<Long, PrepStatus>>(emptyMap())

    fun set(tripId: Long, text: String, fraction: Float? = null) {
        flow.value = flow.value + (tripId to PrepStatus(text, fraction))
    }

    fun clear(tripId: Long) {
        flow.value = flow.value - tripId
    }
}
