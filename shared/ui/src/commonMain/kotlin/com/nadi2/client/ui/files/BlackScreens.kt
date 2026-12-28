package com.nadi2.client.ui.files

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Counts the black screens that are open over the app: the picture viewer, marking a picture, a
 * video and the crop of a photo. One can open over another and they can close in any order, so
 * [whiteBars] hears only the first one open and the last one close.
 */
internal class BlackScreens(private val whiteBars: (Boolean) -> Unit) {
    private var count by mutableIntStateOf(0)

    val open: Boolean get() = count > 0

    /** One more is open, until what this returns is called. Calling that again does nothing. */
    fun opened(): () -> Unit {
        if (count++ == 0) whiteBars(true)
        var closed = false
        return {
            if (!closed) {
                closed = true
                if (--count == 0) whiteBars(false)
            }
        }
    }
}

internal val blackScreens = BlackScreens(::whiteSystemBars)

/** While this is in the composition, the system's status bar draws white, as over a black screen. */
@Composable
fun DarkSystemBars() {
    DisposableEffect(Unit) {
        val close = blackScreens.opened()
        onDispose { close() }
    }
}

/** Has the phone draw its clock, signal and battery in white, or as usual again. */
internal expect fun whiteSystemBars(on: Boolean)

/** Whether the device itself is in dark mode, where [whiteSystemBars] changes what the app is told; null elsewhere. */
internal expect fun deviceInDarkMode(): Boolean?

/** Whether the device is in dark mode. A black screen over the app does not count, so the app under it keeps its colours. */
@Composable
internal fun isDeviceInDarkTheme(): Boolean {
    val told = isSystemInDarkTheme()
    // Read again as the last black screen closes, in case the device changed meanwhile.
    blackScreens.open
    return deviceInDarkMode() ?: told
}
