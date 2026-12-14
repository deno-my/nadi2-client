package com.nadi2.client.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands

private val DIGITS = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)

/** The space that Command and a digit choose, from 0, or null for any other key. */
internal fun spaceShortcut(key: Key, command: Boolean, other: Boolean): Int? = if (command && !other) DIGITS.indexOf(key).takeIf { it >= 0 } else null

/**
 * The shortcuts that are in no menu, for a window's `onPreviewKeyEvent`: Command-1 to Command-9
 * show a space. The tabs' tooltips name them.
 */
fun AppCommands.onWindowKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val space = spaceShortcut(event.key, event.isMetaPressed, event.isCtrlPressed || event.isAltPressed || event.isShiftPressed) ?: return false
    send(AppCommand.ShowSpace(space))
    return true
}
