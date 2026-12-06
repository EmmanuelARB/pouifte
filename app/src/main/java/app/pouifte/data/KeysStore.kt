package app.pouifte.data

import android.content.Context
import java.io.File
import java.util.Properties

/**
 * API keys, supplied out of band (option B, user decision 2026-12-06): a `secrets.properties` file
 * pushed into the app's private storage with adb, never committed, never logged.
 *
 * Push (from the dev machine):
 *   adb push secrets.properties /data/local/tmp/ && \
 *   adb shell run-as app.pouifte cp /data/local/tmp/secrets.properties files/secrets.properties
 */
class KeysStore(context: Context) {
    private val file = File(context.filesDir, "secrets.properties")

    data class Keys(val orsApiKey: String, val mapillaryToken: String)

    val isConfigured: Boolean get() = file.exists()

    /** Returns null when the file or either key is missing; the UI must say so, not fail silently. */
    fun load(): Keys? {
        if (!file.exists()) return null
        val props = Properties()
        file.inputStream().use(props::load)
        val ors = props.getProperty("ors.apiKey")?.trim().orEmpty()
        val mapillary = props.getProperty("mapillary.token")?.trim().orEmpty()
        if (ors.isEmpty() || mapillary.isEmpty()) return null
        return Keys(ors, mapillary)
    }
}
