package com.nadi2.client.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput

/** What a double-click on a Mac window's title bar does, as System Settings has it. */
enum class TitleBarAction { ZOOM, MINIMIZE, NOTHING }

/** The action for the value of `AppleActionOnDoubleClick`; a Mac zooms the window until told otherwise. */
fun titleBarAction(setting: String?): TitleBarAction = when (setting) {
    "Minimize" -> TitleBarAction.MINIMIZE
    "None" -> TitleBarAction.NOTHING
    else -> TitleBarAction.ZOOM
}

/** Runs [action] on a double-click on this element's own ground; buttons on it keep their clicks. */
@Composable
fun Modifier.onDoublePress(action: () -> Unit): Modifier {
    val latest by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown()
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            val first = waitForUpOrCancellation() ?: return@awaitEachGesture
            val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() } ?: return@awaitEachGesture
            if (!currentEvent.buttons.isPrimaryPressed || (second.position - first.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
            if (waitForUpOrCancellation() != null) latest()
        }
    }
}
