package app.pouifte.domain.trip

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Photon parsing, checked against a real answer for the query "Berlin". */
class PhotonGeocoderTest {

    private val fixture = File("fixtures/photon-berlin.json")

    @Test
    fun `parses the real Berlin answer`() {
        assumeTrue(fixture.isFile)
        val results = PhotonGeocoder.parseResponse(fixture.readText())
        assertEquals(1, results.size)
        assertEquals("Berlin", results[0].label)
        assertEquals(52.5173885, results[0].lat, 1e-12)
        assertEquals(13.3951309, results[0].lon, 1e-12)
    }

    @Test
    fun `appends the city to the label when present`() {
        val body = """
            {"features":[
              {"geometry":{"coordinates":[2.3484,48.8534]},"properties":{"name":"Rue de Rivoli","city":"Paris"}},
              {"geometry":{"coordinates":[13.3951,52.5174]},"properties":{"name":"Berlin"}}
            ]}
        """.trimIndent()
        val results = PhotonGeocoder.parseResponse(body)
        assertEquals(listOf("Rue de Rivoli, Paris", "Berlin"), results.map { it.label })
        assertEquals(48.8534, results[0].lat, 1e-12)
        assertEquals(2.3484, results[0].lon, 1e-12)
    }

    @Test
    fun `empty features yield an empty list`() {
        assertEquals(emptyList<Geocoded>(), PhotonGeocoder.parseResponse("""{"features":[]}"""))
        assertEquals(emptyList<Geocoded>(), PhotonGeocoder.parseResponse("""{"type":"FeatureCollection"}"""))
    }
}
