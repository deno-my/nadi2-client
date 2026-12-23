package com.nadi2.client.ui

import androidx.compose.ui.input.key.Key

private val DIGITS = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)

/** The command [key] asks for with the keys held beside it, or null. The keys are those of the Mac app before this one. */
fun macShortcut(key: Key, command: Boolean, control: Boolean, option: Boolean, shift: Boolean): AppCommand? = when {
    option -> null
    key == Key.Tab && control && !command -> if (shift) AppCommand.PreviousBot else AppCommand.NextBot
    !command || control -> null
    // Some keyboards need Shift for the slash.
    key == Key.Slash -> AppCommand.Shortcuts
    shift -> when (key) {
        Key.F -> AppCommand.Search
        Key.A -> AppCommand.ConnectApps
        Key.M -> AppCommand.ModelPicker
        Key.E -> AppCommand.NextThinking
        Key.Comma -> AppCommand.ChatDetails
        else -> null
    }
    else -> when (key) {
        Key.K -> AppCommand.CommandMenu
        Key.N -> AppCommand.New
        Key.F -> AppCommand.FindInChat
        Key.B -> AppCommand.ToggleSidebar
        Key.I -> AppCommand.FocusMessage()
        Key.L -> AppCommand.QuoteSelection
        Key.D -> AppCommand.Dictate
        Key.Comma -> AppCommand.Settings
        Key.LeftBracket -> AppCommand.Back
        Key.RightBracket -> AppCommand.Forward
        else -> DIGITS.indexOf(key).takeIf { it >= 0 }?.let { AppCommand.OpenBot(it) }
    }
}

/** The step in size that [key] asks for with Command: 1 larger, -1 smaller, 0 the actual size. The plus sign needs Shift on many keyboards, so its key counts without. */
fun macZoom(key: Key): Int? = when (key) {
    Key.Equals, Key.Plus, Key.NumPadAdd -> 1
    Key.Minus, Key.NumPadSubtract -> -1
    Key.Zero, Key.NumPad0 -> 0
    else -> null
}
