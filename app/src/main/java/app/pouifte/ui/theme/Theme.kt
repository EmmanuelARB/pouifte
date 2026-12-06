package app.pouifte.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * App theme: Material3 colour scheme from the icon palette (no dynamic colour), Barlow, rounder
 * shapes, plus the semantic [PouifteColors]. Light and dark follow the system; the ride screens
 * wrap themselves in `PouifteTheme(darkTheme = true)`.
 */
@Composable
fun PouifteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    controlSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (controlSystemBars && !view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            // Every screen opens with a dark header, so the status bar icons are always light.
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }
    CompositionLocalProvider(LocalPouifteColors provides if (darkTheme) DarkPouifteColors else LightPouifteColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = PouifteTypography,
            shapes = PouifteShapes,
            content = content,
        )
    }
}

/** Access to the semantic colours: `PouifteTheme.colors.route`. */
object PouifteTheme {
    val colors: PouifteColors
        @Composable get() = LocalPouifteColors.current
}

/**
 * A dark full-screen surface (ride, wake-up, summary) sits on a light-theme app: the navigation
 * bar icons must be light while it is shown, and go back to their previous look afterwards.
 */
@Composable
fun LightNavigationIcons() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightNavigationBars = false
        onDispose { if (previous != null) controller.isAppearanceLightNavigationBars = previous }
    }
}

/** Forces the dark scheme for a subtree (the ride screens) without touching the system bars. */
@Composable
fun DarkSurface(content: @Composable () -> Unit) {
    LightNavigationIcons()
    PouifteTheme(darkTheme = true, controlSystemBars = false) {
        // A Surface provides the content colour: without it, bare Text would be drawn in black.
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }
}
