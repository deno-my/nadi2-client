package com.nadi2.client.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.nadi2.client.ui.theme.Nadi2Theme

/**
 * Puts the cursor in a field of a dialog or sheet as it opens. Stands inside its content, not beside it: on an iPhone each
 * has a view of its own, and a field that takes the focus before that view is on the screen looks active without a keyboard.
 */
@Composable
internal fun FocusOnOpen(focus: FocusRequester) {
    val keyboard = LocalSoftwareKeyboardController.current
    val touch = !Nadi2Theme.isDesktop
    LaunchedEffect(focus) {
        if (touch) repeat(FRAMES_TO_OPEN) { withFrameNanos { } }
        runCatching { focus.requestFocus() }
        if (touch) keyboard?.show()
    }
}

private const val FRAMES_TO_OPEN = 3
