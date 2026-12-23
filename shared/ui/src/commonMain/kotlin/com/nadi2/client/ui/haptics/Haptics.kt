package com.nadi2.client.ui.haptics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner

/** What a tap felt in the hand says. */
enum class HapticMoment {
    /** Another choice was picked, or a swipe went far enough to do something. */
    SELECTION,

    /** A button was pressed, a message sent or a menu opened. */
    IMPACT,

    /** Something the person waited for is done. */
    SUCCESS,
}

/** Gives the phone's taps; without a [play] there are none, as on a computer. */
class Haptics(private val play: ((HapticMoment) -> Unit)? = null) {
    /** This device can give them, so Settings offers the switch. */
    val available: Boolean get() = play != null

    fun perform(moment: HapticMoment) = play?.invoke(moment) ?: Unit
}

/**
 * The app's own rather than Compose's local for them: a dialog or menu has a fresh one of that,
 * which knows nothing of the switch in Settings.
 */
val LocalHaptics = staticCompositionLocalOf { Haptics() }

/** How this device gives each moment, or null when it has no taps to give. */
@Composable
internal expect fun rememberHapticPlayer(): ((HapticMoment) -> Unit)?

/** The app's taps: only with the switch [on], and only while the app is in front. */
@Composable
internal fun rememberHaptics(on: Boolean): Haptics {
    val player = rememberHapticPlayer()
    val enabled = rememberUpdatedState(on)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return remember(player, lifecycle) {
        Haptics(player?.let { play -> { if (enabled.value && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) play(it) } })
    }
}
