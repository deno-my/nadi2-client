package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo

/**
 * Runs [test] as on a computer whose dates are set to [localeTag], whatever this one is set to.
 * `Locale.setDefault` is not enough: the app reads the locale once, and on a Mac asks the system
 * instead. So the settings the app last read are replaced, and put back after. The content has to
 * be inside [FixedDates], or the app reads the real ones again.
 */
internal fun withSystemDates(localeTag: String, hour24: Boolean? = null, test: () -> Unit) {
    val lastRead = Class.forName("com.nadi2.client.ui.DateTimeFormat_jvmKt").getDeclaredField("lastRead").apply { isAccessible = true }
    val before = lastRead.get(null)
    lastRead.set(null, SystemDates(localeTag, hour24))
    try {
        test()
    } finally {
        lastRead.set(null, before)
    }
}

/**
 * Content in a window without focus: the app reads the system's date settings again only in a focused one.
 * A dialog has a window of its own, so dates written inside one are still the computer's.
 */
@Composable
internal fun FixedDates(content: @Composable () -> Unit) {
    val window = LocalWindowInfo.current
    val unfocused = object : WindowInfo by window {
        override val isWindowFocused = false
    }
    CompositionLocalProvider(LocalWindowInfo provides unfocused, content = content)
}
