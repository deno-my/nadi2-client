package com.nadi2.client.ui

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AppCommandsTest {
    @Test
    fun onlyTheLastChatToOpenWaitsForTheHome() = runTest {
        val commands = AppCommands()
        commands.send(AppCommand.OpenChat("a", null))
        commands.send(AppCommand.OpenChat("b", null))
        commands.send(AppCommand.NewChat)
        val heard = mutableListOf<AppCommand>()
        val home = backgroundScope.launch { commands.commands.collect { heard += it } }
        runCurrent()
        commands.send(AppCommand.Settings)
        runCurrent()
        assertEquals(listOf(AppCommand.OpenChat("b", null), AppCommand.Settings), heard)
        home.cancel()
        runCurrent()
        val again = mutableListOf<AppCommand>()
        backgroundScope.launch { commands.commands.collect { again += it } }
        runCurrent()
        assertEquals(emptyList(), again)
    }

    @Test
    fun aChatTappedWithNobodySignedInNeverOpensForTheNextPerson() = runTest {
        val commands = AppCommands()
        commands.send(AppCommand.OpenChat("before"))
        commands.signedIn = false
        commands.send(AppCommand.OpenChat("while signed out"))
        commands.signedIn = true
        val heard = mutableListOf<AppCommand>()
        backgroundScope.launch { commands.commands.collect { heard += it } }
        runCurrent()
        assertEquals(emptyList(), heard)
    }
}
