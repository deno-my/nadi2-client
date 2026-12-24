package com.nadi2.client.desktop

import androidx.compose.ui.awt.awtEventOrNull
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
import com.nadi2.client.ui.macShortcut
import com.nadi2.client.ui.macZoom

/** Turns the window's keys into commands. A key held down counts once. */
class WindowKeys(private val commands: AppCommands, /** Draws the app a step larger or smaller; 0 for its actual size. */ private val scale: (Int) -> Unit = {}) {
    private var held: Key? = null

    /** For `onPreviewKeyEvent`: the shortcuts, before the field with the cursor sees them. */
    fun preview(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyUp && event.key == held) held = null
        if (event.type != KeyEventType.KeyDown) return false
        val zoom = macZoom(event.key).takeIf { event.isMetaPressed && !event.isCtrlPressed && !event.isAltPressed }
        if (zoom != null) {
            scale(zoom)
            return true
        }
        val command = macShortcut(event.key, event.isMetaPressed, event.isCtrlPressed, event.isAltPressed, event.isShiftPressed) ?: return false
        if (held != event.key) commands.send(command)
        held = event.key
        return true
    }

    /**
     * For `onKeyEvent`, so only what nothing in the window took: a letter typed outside any field goes
     * in the open chat's message, and Shift-Command with an arrow goes to the next or previous bot.
     */
    fun rest(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown && event.isMetaPressed && event.isShiftPressed && !event.isAltPressed && !event.isCtrlPressed) {
            val step = when (event.key) {
                Key.DirectionDown -> AppCommand.NextBot
                Key.DirectionUp -> AppCommand.PreviousBot
                else -> return false
            }
            commands.send(step)
            return true
        }
        val typed = (event.awtEventOrNull as? java.awt.event.KeyEvent)?.takeIf { it.id == java.awt.event.KeyEvent.KEY_TYPED } ?: return false
        if (typed.isMetaDown || typed.isControlDown || typed.isAltDown || typed.keyChar.isISOControl() || typed.keyChar.isWhitespace() || typed.keyChar == java.awt.event.KeyEvent.CHAR_UNDEFINED) return false
        commands.send(AppCommand.FocusMessage(typed.keyChar.toString()))
        return true
    }
}
