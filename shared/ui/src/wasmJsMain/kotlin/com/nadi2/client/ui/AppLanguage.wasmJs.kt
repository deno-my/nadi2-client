package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.intl.Locale

actual fun systemLanguageTag(): String? = Locale.current.toLanguageTag()

/** The browser's language cannot be changed from the page, so the web build follows the browser. */
@Composable
actual fun ProvideAppLanguage(languageTag: String, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppLanguage provides languageTag, content = content)
}
