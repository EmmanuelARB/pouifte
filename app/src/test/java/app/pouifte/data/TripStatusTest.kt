package app.pouifte.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TripStatusTest {
    @Test
    fun fromStringToStringRoundTrips() {
        for (status in TripStatus.entries) {
            assertEquals(status, TripStatus.fromString(status.toString()))
        }
    }

    @Test
    fun valuesMatchTheValidatedModel() {
        assertEquals(
            listOf("DRAFT", "PREPARING", "READY", "FROZEN", "FINISHED"),
            TripStatus.entries.map { it.toString() },
        )
    }
}
