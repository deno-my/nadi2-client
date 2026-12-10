package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/** The device's language as it was before the app chose its own, such as `ms-MY`; null when unknown. */
expect fun systemLanguageTag(): String?

/**
 * Makes [languageTag] the language of every string resource in [content], and switches it live.
 *
 * Compose resources pick a string's language from the platform locale, which no composition
 * local carries, so each platform sets its locale here. The tag is also provided through the
 * static [LocalAppLanguage]: changing a static local recomposes everything under it, so every
 * `stringResource` reads its text again without the screens losing their state.
 */
@Composable
expect fun ProvideAppLanguage(languageTag: String, content: @Composable () -> Unit)

/** The language tag the app's text is in, as [ProvideAppLanguage] set it. */
val LocalAppLanguage: ProvidableCompositionLocal<String> = staticCompositionLocalOf { "en" }
