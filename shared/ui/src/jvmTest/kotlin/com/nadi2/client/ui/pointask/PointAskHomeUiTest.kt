package com.nadi2.client.ui.pointask

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.LocalAppShell
import com.nadi2.client.ui.computers.BotComputerTest
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What Point and Ask has of the signed-in app: the bots it can ask, and the way to its settings. */
@OptIn(ExperimentalTestApi::class)
internal class PointAskHomeUiTest : BotComputerTest() {
    private val shell = AppShell()
    private val commands = AppCommands()
    private val pointAsk = MacPointAsk(InMemoryLocalPreferences(mapOf("pointask.on" to true)), FakeKeys()) {}

    private val around: @Composable (@Composable () -> Unit) -> Unit = { home ->
        CompositionLocalProvider(LocalAppShell provides shell, LocalPointAsk provides pointAsk, LocalBotComputer provides PointAskUiTest.FakeComputer(26, emptySet()), content = home)
    }

    @Test
    fun theShellKnowsTheBotsOnlyThisPersonTalksTo() {
        val server = server()
        val (_, spaces) = server.answers.getValue("/spaces")("")
        server.answer("/spaces", spaces.replaceFirst(""""name":"Researcher"""", """"name":"Researcher","conversationMode":"private""""))
        server.openHome(Nadi2FormFactor.DESKTOP, commands = commands, around = around) {
            waitUntil(timeoutMillis = 10_000) { shell.pointBots.value != null }
            assertEquals(listOf("Researcher"), shell.pointBots.value?.map(PointBot::name))
        }
        assertNull(shell.pointBots.value, "nobody is there any more")
    }

    @Test
    fun whatIsMissingIsShownInItsSettings() {
        server().openHome(Nadi2FormFactor.DESKTOP, commands = commands, around = around) {
            pointAsk.needs(PointAskNeed.ACCESSIBILITY)
            commands.send(AppCommand.PointAskSettings)
            waitFor("To point at things, allow Nadi Bot under Accessibility.")
        }
    }
}
