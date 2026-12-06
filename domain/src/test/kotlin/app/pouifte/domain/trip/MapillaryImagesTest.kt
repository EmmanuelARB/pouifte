package app.pouifte.domain.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Mapillary radius-search parsing, checked against a real /images answer (spike 03). */
class MapillaryImagesTest {

    private fun radiusFixture(): File? =
        listOf(File("../spikes/03-imagery/fixtures/radius-field.json"), File("spikes/03-imagery/fixtures/radius-field.json"))
            .firstOrNull { it.isFile }

    @Test
    fun `parses the real radius answer`() {
        val fixture = radiusFixture()
        assumeTrue(fixture != null && fixture.isFile)
        val images = MapillaryImages.parseRadiusAnswer(fixture!!.readText())
        assertEquals(5, images.size)
        assertEquals("850566220887492", images[0].id)
        assertEquals(100.64431240263, images[0].computedCompassDeg!!, 1e-12)
        assertFalse(images[0].isPano)
        assertEquals(0.725, images[0].qualityScore!!, 1e-12)
        assertEquals(1765973984000, images[0].capturedAtMs)
        // computed_geometry is preferred over geometry for the position (lon, lat order).
        assertEquals(50.510888087323, images[0].lat, 1e-12)
        assertEquals(7.3333168473618, images[0].lon, 1e-12)
    }

    @Test
    fun `empty data yields an empty list`() {
        assertTrue(MapillaryImages.parseRadiusAnswer("""{"data":[]}""").isEmpty())
    }

    @Test
    fun `buildsUrl has the exact query parameters`() {
        assertEquals(
            "https://graph.mapillary.com/images?" +
                "lat=50.510888&lng=7.333316&radius=50&limit=5" +
                "&fields=id,captured_at,compass_angle,computed_compass_angle,is_pano,quality_score,computed_geometry,geometry",
            buildsUrl(50.510888, 7.333316),
        )
    }
}
