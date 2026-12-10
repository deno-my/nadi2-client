package com.nadi2.client.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/** Read once, before the app first sets its own default. */
private val systemLocale: Locale = Locale.getDefault()

actual fun systemLanguageTag(): String? = systemLocale.toLanguageTag()

@Composable
actual fun ProvideAppLanguage(languageTag: String, content: @Composable () -> Unit) {
    // Set while composing, before the content below reads it: Compose reads the default locale.
    val locale = Locale.forLanguageTag(languageTag)
    if (Locale.getDefault() != locale) Locale.setDefault(locale)
    val base = LocalConfiguration.current
    val configuration = remember(base, locale) { Configuration(base).apply { setLocale(locale) } }
    CompositionLocalProvider(
        LocalConfiguration provides configuration,
        LocalAppLanguage provides languageTag,
        content = content,
    )
}
