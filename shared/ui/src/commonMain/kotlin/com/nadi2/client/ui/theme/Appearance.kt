package com.nadi2.client.ui.theme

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
