package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import java.util.Locale

/** Read once, before the app first sets its own default. */
private val systemLocale: Locale = Locale.getDefault()

/**
 * The locale the computer writes dates in, which can have another region than its language. It is read here
 * and not where dates are written: this file sets the default, so it is always loaded before that, and a file
 * loaded later finds the app's own language in its place.
 */
internal val systemFormatLocale: Locale = Locale.getDefault(Locale.Category.FORMAT)

actual fun systemLanguageTag(): String? = systemLocale.toLanguageTag()

@Composable
actual fun ProvideAppLanguage(languageTag: String, content: @Composable () -> Unit) {
    // Set while composing, before the content below reads it: Compose reads the JVM default locale.
    val locale = Locale.forLanguageTag(languageTag)
    if (Locale.getDefault() != locale) Locale.setDefault(locale)
    CompositionLocalProvider(LocalAppLanguage provides languageTag, content = content)
}
