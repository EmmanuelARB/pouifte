package app.pouifte.data

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** The exported Room schema must exist after the build (KSP room.schemaLocation). */
class SchemaExportTest {
    @Test
    fun exportedSchemaJsonExists() {
        val schema = File("schemas/app.pouifte.data.PouifteDatabase/1.json")
        assertTrue("Missing exported schema: ${schema.absolutePath}", schema.exists())
    }
}
