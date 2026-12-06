package app.pouifte.data

import android.content.Context
import java.io.File
import java.util.Properties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * API keys, stored in a `secrets.properties` file in the app's private storage, never committed,
 * never logged. Entered in Réglages; can also be pushed from the dev machine with adb:
 *   adb push secrets.properties /data/local/tmp/ && \
 *   adb shell run-as app.pouifte cp /data/local/tmp/secrets.properties files/secrets.properties
 */
class KeysStore(context: Context) {
    private val file = File(context.filesDir, "secrets.properties")

    data class Keys(val orsApiKey: String, val mapillaryToken: String)

    private val _keys = MutableStateFlow(read())

    /** Current keys; null when the file or either key is missing. Updated by [save]. */
    val keys: StateFlow<Keys?> = _keys.asStateFlow()

    val isConfigured: Boolean get() = _keys.value != null

    /** Returns null when the file or either key is missing; the UI must say so, not fail silently. */
    fun load(): Keys? = _keys.value

    /** Raw stored values (possibly partial), to prefill the settings form. */
    fun loadRaw(): Keys {
        val props = readProps()
        return Keys(props.getProperty("ors.apiKey")?.trim().orEmpty(), props.getProperty("mapillary.token")?.trim().orEmpty())
    }

    /** Stores the keys in the app's private storage (never logged). Blank values are stored as empty. */
    fun save(orsApiKey: String, mapillaryToken: String) {
        val props = Properties()
        props.setProperty("ors.apiKey", orsApiKey.trim())
        props.setProperty("mapillary.token", mapillaryToken.trim())
        file.outputStream().use { props.store(it, null) }
        _keys.value = read()
    }

    private fun readProps(): Properties {
        val props = Properties()
        if (file.exists()) file.inputStream().use(props::load)
        return props
    }

    private fun read(): Keys? {
        val raw = readProps()
        val ors = raw.getProperty("ors.apiKey")?.trim().orEmpty()
        val mapillary = raw.getProperty("mapillary.token")?.trim().orEmpty()
        return if (ors.isEmpty() || mapillary.isEmpty()) null else Keys(ors, mapillary)
    }
}
