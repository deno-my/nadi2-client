package com.nadi2.client.ui.theme

import androidx.compose.ui.window.DialogProperties

/** Dialog window settings for Nadi2 dialogs: full width under our control, with the token scrim where possible. */
expect fun nadi2DialogProperties(dismissOnClickOutside: Boolean = true): DialogProperties

/** True where the dialog content must draw the [Nadi2Colors.overlay] scrim itself. */
expect val dialogDrawsOwnScrim: Boolean
