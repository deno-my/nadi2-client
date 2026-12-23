package com.nadi2.client.ui

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MacShortcutsTest {
    private fun command(key: Key, shift: Boolean = false) = macShortcut(key, command = true, control = false, option = false, shift = shift)

    @Test
    fun theKeysOfTheMacAppBeforeThisOne() {
        assertEquals(AppCommand.CommandMenu, command(Key.K))
        assertEquals(AppCommand.New, command(Key.N))
        assertEquals(AppCommand.FindInChat, command(Key.F))
        assertEquals(AppCommand.Search, command(Key.F, shift = true))
        assertEquals(AppCommand.ToggleSidebar, command(Key.B))
        assertEquals(AppCommand.FocusMessage(), command(Key.I))
        assertEquals(AppCommand.QuoteSelection, command(Key.L))
        assertEquals(AppCommand.Dictate, command(Key.D))
        assertEquals(AppCommand.ModelPicker, command(Key.M, shift = true))
        assertEquals(AppCommand.NextThinking, command(Key.E, shift = true))
        assertEquals(AppCommand.ChatDetails, command(Key.Comma, shift = true))
        assertEquals(AppCommand.ConnectApps, command(Key.A, shift = true))
        assertEquals(AppCommand.Settings, command(Key.Comma))
        assertEquals(AppCommand.Back, command(Key.LeftBracket))
        assertEquals(AppCommand.Forward, command(Key.RightBracket))
        assertEquals(AppCommand.Shortcuts, command(Key.Slash))
        assertEquals(AppCommand.Shortcuts, command(Key.Slash, shift = true))
        assertEquals(AppCommand.OpenBot(0), command(Key.One))
        assertEquals(AppCommand.OpenBot(8), command(Key.Nine))
        assertEquals(AppCommand.NextBot, macShortcut(Key.Tab, command = false, control = true, option = false, shift = false))
        assertEquals(AppCommand.PreviousBot, macShortcut(Key.Tab, command = false, control = true, option = false, shift = true))
    }

    @Test
    fun theFieldsOwnKeysAreLeftToThem() {
        for (key in listOf(Key.C, Key.V, Key.X, Key.Z, Key.A, Key.Q, Key.W, Key.M, Key.H, Key.Zero)) assertNull(command(key))
        assertNull(command(Key.Z, shift = true))
        assertNull(macShortcut(Key.K, command = false, control = false, option = false, shift = false))
        assertNull(macShortcut(Key.F, command = false, control = true, option = false, shift = false))
        assertNull(macShortcut(Key.K, command = true, control = false, option = true, shift = false))
        assertNull(macShortcut(Key.Tab, command = true, control = false, option = false, shift = false))
    }

    @Test
    fun theKeysThatChangeTheSize() {
        assertEquals(listOf(1, 1, -1, 0, null), listOf(Key.Equals, Key.Plus, Key.Minus, Key.Zero, Key.One).map(::macZoom))
    }
}
