package app.pouifte.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.pouifte.R

/**
 * Barlow (SIL Open Font License 1.1), bundled in res/font so it works offline. Source:
 * https://github.com/google/fonts/tree/main/ofl/barlow, licence in assets/fonts/OFL-Barlow.txt.
 * Its numerals support the `tnum` feature, so live numbers do not jitter while they change.
 */
val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

/** Slightly larger than the Material defaults: the app is read from a bike, at arm's length. */
val PouifteTypography = Typography(
    headlineLarge = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 44.sp),
    headlineMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 38.sp),
    headlineSmall = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    titleMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleSmall = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 19.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.3.sp),
)

/** Tabular-figure styles for the live numbers of the ride screen and the stat tiles. */
object Numerals {
    private fun style(size: Int, weight: FontWeight = FontWeight.Bold) = TextStyle(
        fontFamily = Barlow,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = (size * 1.05f).sp,
        fontFeatureSettings = "tnum",
    )

    val hero = style(128)
    val xl = style(64)
    val l = style(44)
    val m = style(30, FontWeight.SemiBold)
    val s = style(21, FontWeight.SemiBold)
    val xs = style(17, FontWeight.Medium)
}
