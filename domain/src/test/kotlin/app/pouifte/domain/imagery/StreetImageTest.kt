package app.pouifte.domain.imagery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import app.pouifte.domain.route.GeoPoint
import org.junit.Test
import java.io.File

/**
 * Ports the classify/angle_diff tests of the validated Python script
 * spikes/03-imagery/test_coverage.py, plus hand-made preference-order tests.
 * The real Mapillary fixture answers are parsed with small regexes (no JSON
 * library); each image object is one contiguous block starting at its "id".
 */
class StreetImageTest {

    // ---- fixture loading ---------------------------------------------------

    private fun fixtureFile(name: String): File = listOf(
        File("../spikes/03-imagery/fixtures/$name"), // Gradle runs tests from the module dir
        File("spikes/03-imagery/fixtures/$name"), // when run from the repo root
    ).firstOrNull { it.isFile } ?: File("../spikes/03-imagery/fixtures/$name")

    private val idRegex = Regex("\"id\":\\s*\"(\\d+)\"")
    private val capturedAtRegex = Regex("\"captured_at\":\\s*(\\d+)")
    private val compassRegex = Regex("\"compass_angle\":\\s*(-?[\\d.]+)")
    private val computedCompassRegex = Regex("\"computed_compass_angle\":\\s*(-?[\\d.]+)")
    private val isPanoRegex = Regex("\"is_pano\":\\s*(true|false)")
    private val qualityRegex = Regex("\"quality_score\":\\s*(-?[\\d.]+)")
    // computed_geometry comes before geometry in the fixtures, so the first
    // "coordinates" after it is the computed one (lon, lat order).
    private val computedCoordsRegex =
        Regex("\"computed_geometry\":.*?\"coordinates\":\\s*\\[\\s*(-?[\\d.]+)\\s*,\\s*(-?[\\d.]+)", RegexOption.DOT_MATCHES_ALL)

    private fun parseFixtures(name: String): List<StreetImage> {
        val text = fixtureFile(name).readText()
        val ids = idRegex.findAll(text).toList()
        return ids.mapIndexed { i, idMatch ->
            val chunk = text.subSequence(idMatch.range.first, ids.getOrNull(i + 1)?.range?.first ?: text.length)
            StreetImage(
                id = idMatch.groupValues[1],
                capturedAtMs = capturedAtRegex.find(chunk)?.groupValues?.get(1)?.toLong(),
                compassDeg = compassRegex.find(chunk)?.groupValues?.get(1)?.toDouble(),
                computedCompassDeg = computedCompassRegex.find(chunk)?.groupValues?.get(1)?.toDouble(),
                isPano = isPanoRegex.find(chunk)?.groupValues?.get(1) == "true",
                qualityScore = qualityRegex.find(chunk)?.groupValues?.get(1)?.toDouble(),
                lat = computedCoordsRegex.find(chunk)!!.groupValues[2].toDouble(),
                lon = computedCoordsRegex.find(chunk)!!.groupValues[1].toDouble(),
            )
        }
    }

    // ---- angleDiffDeg (port of TestAngleDiff) -------------------------------

    @Test
    fun `angle diff examples`() {
        assertEquals(20.0, angleDiffDeg(350.0, 10.0), 1e-9)
        assertEquals(180.0, angleDiffDeg(90.0, 270.0), 1e-9)
        assertEquals(20.0, angleDiffDeg(10.0, 350.0), 1e-9)
        assertEquals(0.0, angleDiffDeg(45.0, 45.0), 1e-9)
        assertEquals(0.0, angleDiffDeg(0.0, 0.0), 1e-9)
    }

    @Test
    fun `angle diff result is always in 0 to 180`() {
        for (a in listOf(-350.0, -180.0, -5.0, 0.0, 359.0, 720.0, 1080.0)) {
            for (b in listOf(0.0, 90.0, 180.0, 270.0, 350.0)) {
                val d = angleDiffDeg(a, b)
                assertTrue("angleDiffDeg($a, $b) = $d", d in 0.0..180.0)
            }
        }
    }

    // ---- fixture classification (port of TestClassify) ----------------------

    private val fieldSample = GeoPoint(50.51088, 7.33320)
    private val parisSample = GeoPoint(48.8570, 2.3521)

    @Test
    fun `field fixture heading 100 is forward`() {
        val field = parseFixtures("radius-field.json")
        // All 5 images are non-pano, computed_compass_angle spans 69.8..108.8,
        // so with heading 100 every angle_diff is <= 45.
        for (img in field) {
            assertTrue("image ${img.id} should not be a pano", !img.isPano)
            assertTrue(
                "angle diff ${angleDiffDeg(img.computedCompassDeg!!, 100.0)}",
                angleDiffDeg(img.computedCompassDeg!!, 100.0) <= 45.0,
            )
        }
        val choice = chooseImage(field, 100.0, fieldSample)
        assertNotNull(choice)
        assertEquals(ImageKind.FORWARD, choice!!.kind)
        assertEquals("1945989429908741", choice.image.id) // best quality 0.734
        assertTrue(choice.distanceM > 0.0)
    }

    @Test
    fun `field fixture heading 280 is wrong direction`() {
        val field = parseFixtures("radius-field.json")
        // All images face ~100 deg and none is a pano: angle_diff >= 135 > 45.
        for (img in field) {
            assertTrue(
                "angle diff ${angleDiffDeg(img.computedCompassDeg!!, 280.0)}",
                angleDiffDeg(img.computedCompassDeg!!, 280.0) > 45.0,
            )
        }
        val choice = chooseImage(field, 280.0, fieldSample)
        assertNotNull(choice)
        assertEquals(ImageKind.WRONG_DIRECTION, choice!!.kind)
    }

    @Test
    fun `paris fixture panos are coherent`() {
        val paris = parseFixtures("radius-paris.json")
        // All 5 Paris images are panos: kind must be "pano" at any heading.
        for (img in paris) {
            assertTrue("image ${img.id} should be a pano", img.isPano)
        }
        val choice = chooseImage(paris, 100.0, parisSample)
        println("paris classify result: $choice")
        assertNotNull(choice)
        assertEquals(ImageKind.PANO, choice!!.kind)
        assertEquals("4434324453546511", choice.image.id) // best quality 0.943
        assertTrue("distance ${choice.distanceM}", choice.distanceM < 50.0)
    }

    @Test
    fun `empty candidate list is null`() {
        assertNull(chooseImage(emptyList(), 100.0, fieldSample))
    }

    // ---- preference order inside a group ------------------------------------

    private fun img(
        id: String,
        quality: Double? = null,
        capturedAt: Long? = null,
        bearing: Double? = 100.0,
        lat: Double = 50.0,
        lon: Double = 2.0,
        isPano: Boolean = false,
    ) = StreetImage(id, capturedAt, bearing, bearing, isPano, quality, lat, lon)

    private val sample = GeoPoint(50.0, 2.0)

    @Test
    fun `highest quality wins before distance and date`() {
        val candidates = listOf(
            img("near-old", quality = 0.5, capturedAt = 1_000L, lat = 50.0, lon = 2.0),
            img("far-good", quality = 0.9, capturedAt = 500L, lat = 50.0, lon = 2.05),
        )
        assertEquals("far-good", chooseImage(candidates, 100.0, sample)!!.image.id)
    }

    @Test
    fun `nearest wins when quality ties`() {
        val candidates = listOf(
            img("far", quality = 0.8, lat = 50.0, lon = 2.05),
            img("near", quality = 0.8, lat = 50.0, lon = 2.001),
        )
        assertEquals("near", chooseImage(candidates, 100.0, sample)!!.image.id)
    }

    @Test
    fun `newest wins when quality and distance tie`() {
        val candidates = listOf(
            img("old", quality = 0.8, capturedAt = 1_000L),
            img("new", quality = 0.8, capturedAt = 2_000L),
        )
        assertEquals("new", chooseImage(candidates, 100.0, sample)!!.image.id)
    }

    @Test
    fun `missing quality and captured_at count as zero`() {
        val candidates = listOf(
            img("no-quality", quality = null, capturedAt = 5_000L),
            img("has-quality", quality = 0.1, capturedAt = 1_000L),
        )
        assertEquals("has-quality", chooseImage(candidates, 100.0, sample)!!.image.id)
    }

    @Test
    fun `forward beats pano even when pano has better quality`() {
        val candidates = listOf(
            img("pano", quality = 0.99, isPano = true),
            img("forward", quality = 0.4),
        )
        val choice = chooseImage(candidates, 100.0, sample)!!
        assertEquals(ImageKind.FORWARD, choice.kind)
        assertEquals("forward", choice.image.id)
    }

    @Test
    fun `pano beats non pano pointing the wrong way`() {
        val candidates = listOf(
            img("wrong-way", quality = 0.9, bearing = 280.0),
            img("pano", quality = 0.2, isPano = true),
        )
        val choice = chooseImage(candidates, 100.0, sample)!!
        assertEquals(ImageKind.PANO, choice.kind)
        assertEquals("pano", choice.image.id)
    }

    @Test
    fun `pano with a bearing near the heading is still a pano`() {
        val candidates = listOf(img("pano", quality = 0.5, isPano = true, bearing = 100.0))
        val choice = chooseImage(candidates, 100.0, sample)!!
        assertEquals(ImageKind.PANO, choice.kind)
    }

    @Test
    fun `non pano without any compass is wrong direction`() {
        val candidates = listOf(img("no-compass", bearing = null))
        val choice = chooseImage(candidates, 100.0, sample)!!
        assertEquals(ImageKind.WRONG_DIRECTION, choice.kind)
    }

    @Test
    fun `computed compass is preferred over original compass`() {
        // Original compass points away from the heading, computed one at it.
        val candidates = listOf(
            StreetImage("computed", 1_000L, compassDeg = 280.0, computedCompassDeg = 100.0,
                isPano = false, qualityScore = 0.5, lat = 50.0, lon = 2.0),
            StreetImage("original", 2_000L, compassDeg = 100.0, computedCompassDeg = 280.0,
                isPano = false, qualityScore = 0.5, lat = 50.0, lon = 2.0),
        )
        val choice = chooseImage(candidates, 100.0, sample)!!
        assertEquals(ImageKind.FORWARD, choice.kind)
        assertEquals("computed", choice.image.id)
    }

    @Test
    fun `reported distance is the haversine distance to the sample`() {
        val candidates = listOf(img("one", lat = 50.0, lon = 2.0))
        val choice = chooseImage(candidates, 100.0, sample)!!
        assertEquals(0.0, choice.distanceM, 1e-6)
    }
}
