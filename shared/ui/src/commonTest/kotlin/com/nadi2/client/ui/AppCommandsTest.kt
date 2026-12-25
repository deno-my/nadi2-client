package com.nadi2.client.ui

import com.nadi2.client.data.links.AppLink
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppCommandsTest {
    @Test
    fun onlyTheLastChatToOpenWaitsForTheHome() = runTest {
        val commands = AppCommands()
        commands.send(AppCommand.OpenChat("a", null))
        commands.send(AppCommand.OpenChat("b", null))
        commands.send(AppCommand.New)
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

    @Test
    fun aLinkThatStartedTheAppWaitsForTheHomeAndABadOneIsLeftAlone() = runTest {
        val commands = AppCommands()
        commands.send(AppCommand.OpenChat("a"))
        assertTrue(commands.openLink("nadi2://thread?botId=b1&spaceId=s1"))
        assertFalse(commands.openLink("nadi2://thread?botId=../me"))
        assertFalse(commands.openLink("nadi2://join/abc"))
        val heard = mutableListOf<AppCommand>()
        backgroundScope.launch { commands.commands.collect { heard += it } }
        runCurrent()
        assertEquals(listOf<AppCommand>(AppCommand.OpenLink(AppLink.Chat("b1", "s1"))), heard)
    }

    @Test
    fun aLinkOpenedWithNobodySignedInIsForgotten() = runTest {
        val commands = AppCommands()
        commands.signedIn = false
        commands.openLink("nadi2://app/b1")
        commands.signedIn = true
        val heard = mutableListOf<AppCommand>()
        backgroundScope.launch { commands.commands.collect { heard += it } }
        runCurrent()
        assertEquals(emptyList(), heard)
    }

    @Test
    fun aWebLinkWaitsForTheAppEvenWithNobodySignedIn() = runTest {
        val commands = AppCommands()
        commands.signedIn = false
        assertTrue(commands.openLink("https://nadi.bot/api/auth/verify-email?token=t"))
        val opened = mutableListOf<String>()
        backgroundScope.launch { commands.webLinks.collect { opened += it } }
        runCurrent()
        assertEquals(listOf("https://nadi.bot/api/auth/verify-email?token=t"), opened)
    }
}
