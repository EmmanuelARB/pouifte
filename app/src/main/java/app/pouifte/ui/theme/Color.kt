package app.pouifte.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Raw palette, derived from the launcher icon (night violet #240046, cyan #00F5D4) plus a warm
 * coral for the route line. Screens never use these directly: they read the Material colour
 * scheme, [PouifteColors] (semantic tokens) or [Zones].
 */
internal object Palette {
    val Night = Color(0xFF240046)
    val Violet900 = Color(0xFF3C096C)
    val Violet700 = Color(0xFF5A189A)
    val Violet200 = Color(0xFFD7C8EE)
    val Violet100 = Color(0xFFE9DFF7)
    val Violet50 = Color(0xFFF6F2FC)

    val Cyan = Color(0xFF00F5D4)
    val CyanDeep = Color(0xFF007F6D)
    val CyanTint = Color(0xFFC9F8EF)

    val Coral = Color(0xFFF2495F)
    val Teal = Color(0xFF12B886)

    // Dark surfaces: violet-tinted blacks so the dark theme and the ride screen feel like the icon.
    val DarkBackground = Color(0xFF130022)
    val DarkSurface = Color(0xFF1D0A32)
    val DarkSurfaceHigh = Color(0xFF2B1648)
    val DarkSurfaceHighest = Color(0xFF38205C)
    val DarkOnSurface = Color(0xFFEFE9F8)
    val DarkOnSurfaceVariant = Color(0xFFB9ABD0)
    val DarkOutline = Color(0xFF6E5A8E)
}

/**
 * The five zones of an effort scale, shared by the power targets (fraction of the FTP) and the
 * heart-rate zones (Z1..Z5): the same colour always means the same effort.
 */
object Zones {
    private val ramp = listOf(
        Color(0xFF3BC9DB), // Z1 recovery
        Color(0xFF51CF66), // Z2 endurance
        Color(0xFFFCC419), // Z3 tempo
        Color(0xFFFF922B), // Z4 threshold
        Color(0xFFFF4D4D), // Z5 maximal
    )

    /** Colour of a heart-rate zone index 1..5 (anything outside is clamped). */
    fun hr(zone: Int): Color = ramp[(zone - 1).coerceIn(0, 4)]

    /** Colour of a power intensity, as a fraction of the FTP. */
    fun power(fraction: Double): Color = ramp[
        when {
            fraction < 0.60 -> 0
            fraction < 0.80 -> 1
            fraction < 0.95 -> 2
            fraction < 1.10 -> 3
            else -> 4
        },
    ]

    /** Colour of a road grade in percent: descents are cool, steep climbs are hot. */
    fun grade(percent: Double): Color = ramp[
        when {
            percent < 1.0 -> 0
            percent < 4.0 -> 1
            percent < 7.0 -> 2
            percent < 10.0 -> 3
            else -> 4
        },
    ]
}

/** Colours of the 3D cyclist figure (the figure is an illustration, these are its pigments). */
object CyclistColors {
    val jerseyMale = Palette.CyanDeep
    val jerseyFemale = Palette.Coral
    val shorts = Color(0xFF212529)
    val skin = Color(0xFFF1C9A5)
    val tyre = Color(0xFF343A40)
    val frame = Color(0xFF868E96)
    val hairMale = Color(0xFF3B2A1E)
    val hairFemale = Color(0xFF6B3E26)
    val helmetMale = Color(0xFFF03E3E)
    val helmetFemale = Color(0xFFFFFFFF)
    val shadow = Color(0x55000000)
}

/** Fixed colours of the map overlays (route, rider, start/end), the same in both themes. */
object MapColors {
    val route = Palette.Coral
    val routeCasing = Color.White
    val done = Palette.Teal
    val rider = Palette.Cyan
    val riderStroke = Palette.Night
    val start = Color(0xFF212529)
    val end = Color(0xFFF08C00)
}

/** Semantic colours that Material3's scheme has no slot for. */
@Immutable
class PouifteColors(
    /** Header bars (top app bar, hero strips). */
    val header: Color,
    val onHeader: Color,
    val headerAccent: Color,
    val route: Color,
    val routeDone: Color,
    val rider: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val success: Color,
    val danger: Color,
    val cadenceOk: Color,
    val cadenceOff: Color,
    /** Plot areas of the small charts. */
    val chartBackground: Color,
    val elevationLine: Color,
    val elevationFillTop: Color,
    val elevationFillBottom: Color,
    val power: Color,
    val heartRate: Color,
    val onAccent: Color,
    /** Accent used for emphasised text/icons on the current surface (cyan on dark, teal on light). */
    val accent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
)

internal val LightPouifteColors = PouifteColors(
    header = Palette.Night,
    onHeader = Color.White,
    headerAccent = Palette.Cyan,
    route = Palette.Coral,
    routeDone = Palette.Teal,
    rider = Palette.CyanDeep,
    warning = Color(0xFFB26A00),
    warningContainer = Color(0xFFFFF1C2),
    onWarningContainer = Color(0xFF4A3300),
    success = Color(0xFF1F8A4C),
    danger = Color(0xFFC92A2A),
    cadenceOk = Color(0xFF1F8A4C),
    cadenceOff = Color(0xFFE8590C),
    chartBackground = Palette.Violet50,
    elevationLine = Palette.Violet700,
    elevationFillTop = Palette.Violet700.copy(alpha = 0.55f),
    elevationFillBottom = Palette.Violet700.copy(alpha = 0.05f),
    power = Palette.Violet700,
    heartRate = Color(0xFFD6336C),
    onAccent = Palette.Night,
    accent = Palette.CyanDeep,
    accentContainer = Palette.CyanTint,
    onAccentContainer = Color(0xFF00352D),
)

internal val DarkPouifteColors = PouifteColors(
    header = Color(0xFF1A0033),
    onHeader = Color.White,
    headerAccent = Palette.Cyan,
    route = Palette.Coral,
    routeDone = Palette.Teal,
    rider = Palette.Cyan,
    warning = Color(0xFFFFC53D),
    warningContainer = Color(0xFF3D2F05),
    onWarningContainer = Color(0xFFFFE29A),
    success = Color(0xFF51CF66),
    danger = Color(0xFFFF6B6B),
    cadenceOk = Color(0xFF51CF66),
    cadenceOff = Color(0xFFFF922B),
    chartBackground = Palette.DarkSurfaceHigh,
    elevationLine = Palette.Cyan,
    elevationFillTop = Palette.Cyan.copy(alpha = 0.45f),
    elevationFillBottom = Palette.Cyan.copy(alpha = 0.04f),
    power = Palette.Cyan,
    heartRate = Color(0xFFFF6B8B),
    onAccent = Palette.Night,
    accent = Palette.Cyan,
    accentContainer = Color(0xFF0B4F47),
    onAccentContainer = Palette.CyanTint,
)

internal val LocalPouifteColors = staticCompositionLocalOf { LightPouifteColors }

internal val LightScheme: ColorScheme = lightColorScheme(
    primary = Palette.Violet700,
    onPrimary = Color.White,
    primaryContainer = Palette.Violet100,
    onPrimaryContainer = Palette.Night,
    secondary = Palette.CyanDeep,
    onSecondary = Color.White,
    secondaryContainer = Palette.CyanTint,
    onSecondaryContainer = Color(0xFF00352D),
    tertiary = Color(0xFFC72B45),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDADF),
    onTertiaryContainer = Color(0xFF4D0010),
    background = Color(0xFFF4F1FA),
    onBackground = Color(0xFF1B1226),
    surface = Color(0xFFF4F1FA),
    onSurface = Color(0xFF1B1226),
    surfaceVariant = Color(0xFFE6DFF1),
    onSurfaceVariant = Color(0xFF4C4160),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFCFAFF),
    surfaceContainerHigh = Color(0xFFEFE9F8),
    surfaceContainerHighest = Color(0xFFE6DFF1),
    outline = Color(0xFF8479A0),
    outlineVariant = Color(0xFFD3C9E4),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

internal val DarkScheme: ColorScheme = darkColorScheme(
    primary = Palette.Cyan,
    onPrimary = Palette.Night,
    primaryContainer = Palette.Violet700,
    onPrimaryContainer = Color.White,
    secondary = Palette.Cyan,
    onSecondary = Palette.Night,
    secondaryContainer = Color(0xFF0B4F47),
    onSecondaryContainer = Palette.CyanTint,
    tertiary = Color(0xFFFF8597),
    onTertiary = Color(0xFF4D0010),
    tertiaryContainer = Color(0xFF7A1A2D),
    onTertiaryContainer = Color(0xFFFFDADF),
    background = Palette.DarkBackground,
    onBackground = Palette.DarkOnSurface,
    surface = Palette.DarkBackground,
    onSurface = Palette.DarkOnSurface,
    surfaceVariant = Palette.DarkSurfaceHigh,
    onSurfaceVariant = Palette.DarkOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF0D0018),
    surfaceContainerLow = Palette.DarkSurface,
    surfaceContainer = Palette.DarkSurface,
    surfaceContainerHigh = Palette.DarkSurfaceHigh,
    surfaceContainerHighest = Palette.DarkSurfaceHighest,
    outline = Palette.DarkOutline,
    outlineVariant = Color(0xFF3F2A60),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF410002),
)
