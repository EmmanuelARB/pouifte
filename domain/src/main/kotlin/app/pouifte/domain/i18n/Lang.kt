package app.pouifte.domain.i18n

/**
 * Languages of the texts produced by `:domain` (workout names, threshold hints). `:domain` has no
 * Android resources, so these few texts are translated here; everything else lives in the app's
 * string resources. English is the fallback for any other system language.
 */
enum class Lang(val tag: String) {
    EN("en"),
    FR("fr");

    companion object {
        /** `"fr"`, `"fr-CA"`, `"FR"` -> FR; anything else -> EN. */
        fun of(tag: String?): Lang = if (tag != null && tag.trim().lowercase().startsWith("fr")) FR else EN
    }
}
