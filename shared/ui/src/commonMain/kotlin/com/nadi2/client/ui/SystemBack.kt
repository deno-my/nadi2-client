package com.nadi2.client.ui

import androidx.compose.runtime.Composable

/**
 * The system's own way back, such as Android's back button. It does nothing on iOS: there Compose
 * would take the swipe from the left edge for it, and [PhonePages] follows that swipe itself.
 */
@Composable
expect fun SystemBack(enabled: Boolean, onBack: () -> Unit)

/**
 * The swipe from the left edge inside a sheet or dialog on iOS, where the system takes the touch before
 * [PhonePages] can see it. [onMove] is how far it has come, from 0 to 1, and [onEnd] whether it went
 * through. It does nothing on the other systems.
 */
@Composable
expect fun SheetBackSwipe(enabled: Boolean, onMove: (Float) -> Unit, onEnd: (Boolean) -> Unit)
