package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import platform.Foundation.NSLocale
import platform.Foundation.NSUserDefaults
import platform.Foundation.preferredLanguages

/** The app's languages, first choice first; Compose reads the first one. */
private const val APPLE_LANGUAGES = "AppleLanguages"

/**
 * The device's first language. The app's own choice from the last run is kept in the app's
 * defaults; removing it first lets the lookup reach the device's list.
 */
private val systemLanguage: String? by lazy {
    val defaults = NSUserDefaults.standardUserDefaults
    defaults.removeObjectForKey(APPLE_LANGUAGES)
    defaults.stringArrayForKey(APPLE_LANGUAGES)?.firstOrNull() as? String
        ?: NSLocale.preferredLanguages.firstOrNull() as? String
}

actual fun systemLanguageTag(): String? = systemLanguage

@Composable
actual fun ProvideAppLanguage(languageTag: String, content: @Composable () -> Unit) {
    systemLanguage // Read before the app's choice replaces it.
    // Set while composing, before the content below reads it: Compose reads the first preferred language.
    val defaults = NSUserDefaults.standardUserDefaults
    if (defaults.stringArrayForKey(APPLE_LANGUAGES)?.firstOrNull() != languageTag) defaults.setObject(listOf(languageTag), APPLE_LANGUAGES)
    CompositionLocalProvider(LocalAppLanguage provides languageTag, content = content)
}
