package com.nadi2.client.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.DialogProperties

/** The dialog layer draws no scrim of its own here; the dialog content draws the token scrim. */
actual fun nadi2DialogProperties(dismissOnClickOutside: Boolean): DialogProperties =
    DialogProperties(
        dismissOnBackPress = true,
        dismissOnClickOutside = dismissOnClickOutside,
        usePlatformDefaultWidth = false,
        // The scrim covers the whole screen, behind the status bar too; the card keeps clear of it itself.
        usePlatformInsets = false,
        scrimColor = Color.Transparent,
    )

actual val dialogDrawsOwnScrim: Boolean = true
