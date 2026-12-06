package app.pouifte.domain.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Protomaps builds.json parsing, checked against a real metadata file (fetched 2026-12-05). */
class ProtomapsBuildsTest {

    private val fixture = File("fixtures/protomaps-builds.json")

    @Test
    fun `parses the real builds in file order`() {
        assumeTrue(fixture.isFile)
        val keys = ProtomapsBuilds.parseBuilds(fixture.readText())
        assertEquals(61, keys.size)
        assertEquals("20230918.pmtiles", keys.first())
        assertEquals("20261206.pmtiles", keys.last())
    }

    @Test
    fun `missing keys are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { ProtomapsBuilds.parseBuilds("""[{"size":1}]""") }
    }
}
