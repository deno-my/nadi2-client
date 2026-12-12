package com.nadi2.client.data.settings

import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The person's choice of theme in Settings. */
enum class Appearance {
    /** Follow the device's light or dark setting. */
    SYSTEM,
    LIGHT,
    DARK,
    ;

    /** Whether to draw dark, given whether the device is set to dark. */
    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }
}

/** The languages the app is written in, by their BCP 47 language tag. */
enum class AppLanguage(val tag: String) {
    ENGLISH("en"),
    MALAY("ms"),
    ;

    companion object {
        /** The language a tag such as `ms`, `ms-MY` or `en_GB` names, or null when the app is not written in it. */
        fun fromTag(tag: String?): AppLanguage? {
            val language = tag?.substringBefore('-')?.substringBefore('_')?.lowercase() ?: return null
            return entries.firstOrNull { it.tag == language }
        }

        /** The device's language when the app is written in it, and English otherwise. */
        fun forDevice(deviceTag: String?): AppLanguage = fromTag(deviceTag) ?: ENGLISH
    }
}

/** The app-wide choices made in Settings. */
data class AppSettings(
    val appearance: Appearance = Appearance.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
)

/**
 * Holds the theme and language chosen in Settings and keeps them in [preferences], so the app
 * opens the same way next time. Until a language is chosen, the app follows [deviceLanguage].
 * It lives as long as the app, signed in or not, because the sign-in screen uses both too.
 */
class AppSettingsStore(
    private val preferences: LocalPreferences,
    deviceLanguage: String?,
) {
    private val state = MutableStateFlow(
        AppSettings(
            appearance = preferences.string(KEY_APPEARANCE)
                ?.let { saved -> Appearance.entries.firstOrNull { it.name.equals(saved, ignoreCase = true) } }
                ?: Appearance.SYSTEM,
            language = AppLanguage.fromTag(preferences.string(KEY_LANGUAGE)) ?: AppLanguage.forDevice(deviceLanguage),
        ),
    )

    val settings: StateFlow<AppSettings> = state.asStateFlow()

    fun setAppearance(appearance: Appearance) {
        if (state.value.appearance == appearance) return
        state.update { it.copy(appearance = appearance) }
        preferences.setString(KEY_APPEARANCE, appearance.name.lowercase())
    }

    fun setLanguage(language: AppLanguage) {
        if (state.value.language == language) return
        state.update { it.copy(language = language) }
        preferences.setString(KEY_LANGUAGE, language.tag)
    }

    companion object {
        /** `system`, `light` or `dark`. */
        const val KEY_APPEARANCE: String = "settings.appearance"

        /** A language tag, `en` or `ms`. */
        const val KEY_LANGUAGE: String = "settings.language"
    }
}
