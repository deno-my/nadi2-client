package com.nadi2.client.ui.theme

import androidx.compose.ui.window.DialogProperties

/** Android dims behind a dialog window itself, so the dialog content draws no second scrim. */
actual fun nadi2DialogProperties(dismissOnClickOutside: Boolean): DialogProperties =
    DialogProperties(
        dismissOnBackPress = true,
        dismissOnClickOutside = dismissOnClickOutside,
        usePlatformDefaultWidth = false,
    )

actual val dialogDrawsOwnScrim: Boolean = false
