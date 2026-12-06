package app.pouifte.domain.physics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RiderTest {
    @Test
    fun `accepts boundary values`() {
        assertEquals(20.0, Rider(20.0, 1.0).massKg, 0.0)
        assertEquals(250.0, Rider(250.0, 2.3).massKg, 0.0)
    }

    @Test
    fun `rejects mass below 20 kg`() {
        assertThrows(IllegalArgumentException::class.java) { Rider(19.9, 1.78) }
    }

    @Test
    fun `rejects mass above 250 kg`() {
        assertThrows(IllegalArgumentException::class.java) { Rider(250.1, 1.78) }
    }

    @Test
    fun `rejects height below 1 m`() {
        assertThrows(IllegalArgumentException::class.java) { Rider(75.0, 0.99) }
    }

    @Test
    fun `rejects height above 2_3 m`() {
        assertThrows(IllegalArgumentException::class.java) { Rider(75.0, 2.31) }
    }
}

class BikeTest {
    @Test
    fun `defaults to 10 kg and accepts boundary values`() {
        assertEquals(10.0, Bike().massKg, 0.0)
        assertEquals(3.0, Bike(3.0).massKg, 0.0)
        assertEquals(40.0, Bike(40.0).massKg, 0.0)
    }

    @Test
    fun `rejects mass below 3 kg`() {
        assertThrows(IllegalArgumentException::class.java) { Bike(2.9) }
    }

    @Test
    fun `rejects mass above 40 kg`() {
        assertThrows(IllegalArgumentException::class.java) { Bike(40.1) }
    }
}
