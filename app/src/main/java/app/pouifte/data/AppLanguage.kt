package app.pouifte.data

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList

/**
 * Interface language chosen per profile: [SYSTEM] (follow Android, the default) or a language tag.
 * Applied with the platform per-app locale (API 33+, our minSdk): the activity is recreated and every
 * `stringResource` / `getString` then resolves against `values-<tag>/`.
 */
object AppLanguage {
    const val SYSTEM = "system"
    const val FRENCH = "fr"
    const val ENGLISH = "en"
    const val SPANISH = "es"
    const val GERMAN = "de"
    const val ITALIAN = "it"

    /** Order shown in the profile editor. Must match `res/xml/locales_config.xml`. */
    val CHOICES = listOf(SYSTEM, FRENCH, ENGLISH, SPANISH, GERMAN, ITALIAN)

    /** Unknown or legacy values mean "follow the system". */
    fun normalize(value: String?): String = if (value in CHOICES) value!! else SYSTEM

    /** Sets the app locale (no-op, hence no recreation, when it is already the right one). */
    fun apply(context: Context, language: String) {
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        val wanted = when (val l = normalize(language)) {
            SYSTEM -> LocaleList.getEmptyLocaleList()
            else -> LocaleList.forLanguageTags(l)
        }
        if (manager.applicationLocales != wanted) manager.applicationLocales = wanted
    }
}
