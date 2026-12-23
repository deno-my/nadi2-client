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

/** How chats look and behave, as chosen in Settings. Until something is chosen, everything shows. */
data class ChatChoices(
    /** Enter sends a message; null until chosen, when it does on a computer and starts a new line on a phone. */
    val enterSends: Boolean? = null,
    /** The message box has the button for the bot's model. Kept in the account. */
    val modelPicker: Boolean = true,
    /** A reply shows as it is written, not only once it is done. Kept in the account. */
    val streamReplies: Boolean = true,
    /** The tools a reply used show with it. */
    val toolActivity: Boolean = true,
    /** Pictures a bot links to on the web load without being asked for. */
    val webImages: Boolean = true,
)

/** How close together a computer's chat list puts its rows. */
enum class ListDensity { COMFORTABLE, COMPACT }

/** The app-wide choices made in Settings. */
data class AppSettings(
    val appearance: Appearance = Appearance.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val chat: ChatChoices = ChatChoices(),
    val density: ListDensity = ListDensity.COMFORTABLE,
    /** A phone's small taps when something happens. */
    val haptics: Boolean = true,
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
            chat = ChatChoices(
                enterSends = preferences.boolean(KEY_ENTER_SENDS),
                modelPicker = preferences.boolean(KEY_MODEL_PICKER) ?: true,
                streamReplies = preferences.boolean(KEY_STREAM_REPLIES) ?: true,
                toolActivity = preferences.boolean(KEY_TOOL_ACTIVITY) ?: true,
                webImages = preferences.boolean(KEY_WEB_IMAGES) ?: true,
            ),
            density = ListDensity.entries.firstOrNull { it.name.equals(preferences.string(KEY_DENSITY), ignoreCase = true) } ?: ListDensity.COMFORTABLE,
            haptics = preferences.boolean(KEY_HAPTICS) ?: true,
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

    fun setDensity(density: ListDensity) {
        if (state.value.density == density) return
        state.update { it.copy(density = density) }
        preferences.setString(KEY_DENSITY, density.name.lowercase())
    }

    fun setHaptics(on: Boolean) {
        if (state.value.haptics == on) return
        state.update { it.copy(haptics = on) }
        preferences.setBoolean(KEY_HAPTICS, on)
    }

    fun setChat(chat: ChatChoices) {
        val before = state.value.chat
        if (chat == before) return
        state.update { it.copy(chat = chat) }
        fun keep(key: String, value: Boolean?, old: Boolean?) {
            if (value != null && value != old) preferences.setBoolean(key, value)
        }
        keep(KEY_ENTER_SENDS, chat.enterSends, before.enterSends)
        keep(KEY_MODEL_PICKER, chat.modelPicker, before.modelPicker)
        keep(KEY_STREAM_REPLIES, chat.streamReplies, before.streamReplies)
        keep(KEY_TOOL_ACTIVITY, chat.toolActivity, before.toolActivity)
        keep(KEY_WEB_IMAGES, chat.webImages, before.webImages)
    }

    companion object {
        /** `system`, `light` or `dark`. */
        const val KEY_APPEARANCE: String = "settings.appearance"

        /** A language tag, `en` or `ms`. */
        const val KEY_LANGUAGE: String = "settings.language"

        /** `comfortable` or `compact`. */
        const val KEY_DENSITY: String = "settings.sidebar.density"

        const val KEY_HAPTICS: String = "settings.haptics"

        const val KEY_ENTER_SENDS: String = "settings.chat.enterSends"
        const val KEY_MODEL_PICKER: String = "settings.chat.modelPicker"
        const val KEY_STREAM_REPLIES: String = "settings.chat.streamReplies"
        const val KEY_TOOL_ACTIVITY: String = "settings.chat.toolActivity"
        const val KEY_WEB_IMAGES: String = "settings.chat.webImages"
    }
}
