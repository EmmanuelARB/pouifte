package app.pouifte.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import app.pouifte.domain.i18n.Lang

/** Language of the texts built by `:domain` (workout names, threshold hints) for the current app locale. */
@Composable
fun rememberLang(): Lang = Lang.of(LocalConfiguration.current.locales[0].language)

/** Same as [rememberLang] outside Compose (services, view models). */
fun Context.currentLang(): Lang = Lang.of(resources.configuration.locales[0].language)
