// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings.locale

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import app.modes.ColorModeDark
import app.modes.ColorModeLight
import app.modes.LanguageModeEnglish
import app.modes.LanguageModeRussian
import app.modes.LanguageModeSimplifiedChinese
import app.modes.LanguageModeVietnamese
import app.modes.normalizeColorMode
import data.AppSettingsPreferences
import java.util.Locale

private fun languageTagForMode(mode: Int): String? = when (mode) {
    LanguageModeEnglish -> "en"
    LanguageModeSimplifiedChinese -> "zh-CN"
    LanguageModeRussian -> "ru"
    LanguageModeVietnamese -> "vi"
    else -> null
}

@Composable
fun ProvideAppLanguage(
    languageMode: Int,
    systemLocale: Locale,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val baseConfiguration = LocalConfiguration.current
    val locale = remember(languageMode, systemLocale) {
        resolveAppLocale(languageMode, systemLocale)
    }
    val localizedContext = remember(context, baseConfiguration, locale) {
        context.createConfigurationContext(appConfigurationOverrides(locale))
    }
    val configuration = remember(localizedContext) { Configuration(localizedContext.resources.configuration) }

    SideEffect {
        if (Locale.getDefault().toLanguageTag() != locale.toLanguageTag()) {
            Locale.setDefault(locale)
        }
    }

    CompositionLocalProvider(
        LocalActivity provides activity,
        LocalContext provides localizedContext,
        LocalConfiguration provides configuration,
        // Dialog and sheet windows use the Activity's Context. Keep resource lookups
        // tied to the current app language across those separate compositions.
        LocalResources provides localizedContext.resources,
        content = content,
    )
}

internal fun resolveAppLocale(languageMode: Int, systemLocale: Locale): Locale {
    return languageTagForMode(languageMode)?.let(Locale::forLanguageTag) ?: systemLocale
}

internal fun Context.localizedAppContext(
    languageMode: Int,
    colorMode: Int? = null,
): Context {
    val locale = resolveAppLocale(languageMode, resources.configuration.primaryLocale())
    return createConfigurationContext(appConfigurationOverrides(locale, colorMode))
}

/** Localize a component that starts without the app state, from the persisted language. */
internal fun Context.localizedFromSavedLanguage(): Context =
    localizedAppContext(AppSettingsPreferences(this).load().languageMode)

private fun Configuration.primaryLocale(): Locale {
    return locales[0] ?: Locale.getDefault()
}

private fun appConfigurationOverrides(
    locale: Locale,
    colorMode: Int? = null,
): Configuration {
    // Copying the entire configuration would pin the activity's initial window bounds and rotation.
    return Configuration().apply {
        setLocales(LocaleList(locale))
        setLayoutDirection(locale)
        colorMode?.let(::applyAppColorMode)
    }
}

private fun Configuration.applyAppColorMode(colorMode: Int) {
    val nightMode = when (normalizeColorMode(colorMode)) {
        ColorModeLight -> Configuration.UI_MODE_NIGHT_NO
        ColorModeDark -> Configuration.UI_MODE_NIGHT_YES
        else -> return
    }
    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
}
