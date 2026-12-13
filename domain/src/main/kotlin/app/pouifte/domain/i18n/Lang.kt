package app.pouifte.domain.i18n

/**
 * Languages of the texts produced by `:domain` (workout names, threshold hints). `:domain` has no
 * Android resources, so these few texts are translated here; everything else lives in the app's
 * string resources. English is the fallback for any other system language.
 */
enum class Lang(val tag: String) {
    EN("en"),
    FR("fr"),
    ES("es"),
    DE("de"),
    IT("it");

    companion object {
        /** `"fr"`, `"fr-CA"`, `"FR"` -> FR (same for es, de, it); anything else -> EN. */
        fun of(tag: String?): Lang {
            val t = tag?.trim()?.lowercase() ?: return EN
            return entries.firstOrNull { it != EN && t.startsWith(it.tag) } ?: EN
        }
    }
}
