package com.nadi2.client.ui.pointask

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointRole
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.PointSource
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.LocalAppShell
import com.nadi2.client.ui.computers.BotComputerTest
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.FakeVoices
import com.nadi2.client.ui.speech.FakeRecorder
import com.nadi2.client.ui.speech.LocalVoiceRecorder
import com.nadi2.client.ui.speech.recordingAvailable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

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

    /** A server with one bot this person has to themselves. */
    private fun ownBot(without: Set<ServerRoute> = emptySet()) = server(without).also { server ->
        val (_, spaces) = server.answers.getValue("/spaces")("")
        server.answer("/spaces", spaces.replaceFirst(""""name":"Writer"""", """"name":"Writer","conversationMode":"private""""))
    }

    private val row = PointPick(PointSource("Numbers", PointRole.ROW, "Electricity", "Electricity RM 1,310"), ScreenBox(0, 0, 10, 10), 1)

    @Test
    fun aQuestionGoesThroughTheOpenChatAndShowsThereWithItsCard() {
        val server = ownBot()
        server.answer("/thread/send", """{"taskId":"k1","runId":"r1","seq":6}""")
        server.openHome(Nadi2FormFactor.DESKTOP, commands = commands, around = around) {
            waitUntil(timeoutMillis = 10_000) { shell.pointBots.value != null }
            val message = runOnIdle { shell.pointChat!!(shell.pointBots.value!!.single())!!.message().also { it.send("Why?", listOf(row)) } }
            waitFor("Electricity")
            waitFor("Why?")
            waitUntil(timeoutMillis = 10_000) { runBlocking { message.state.first() } == PointSending.Sent }
            val body = server.posted.single { it.first == "/thread/send" }.second
            assertTrue(""""pointSources":[{"app":"Numbers","role":"row","label":"Electricity"""" in body && """"botId":"a"""" in body, body)
            assertTrue(""""pointComputer":{"id":"this-mac"}""" in body, body)
            runOnIdle { assertNull(shell.pointChat!!(PointBot("gone", "Gone", null)), "a bot that was deleted meanwhile") }
        }
        assertNull(shell.pointChat)
    }

    private val recorder = FakeRecorder()
    private val recorded: @Composable (@Composable () -> Unit) -> Unit = { home -> around { CompositionLocalProvider(LocalVoiceRecorder provides recorder, content = home) } }

    /** Asks before a recording goes to a voice service for the first time. */
    private fun FakeHome.asksForTheVoice() {
        fun sharing(allowed: Boolean) = """{"scope":"s","version":"v","recipients":[{"key":"v1","name":"Example Voice","use":"voice","allowed":$allowed}]}"""
        answer("/ai-consent", sharing(false))
        answers["/ai-consent/allow"] = {
            answer("/ai-consent", sharing(true))
            200 to sharing(true)
        }
        answer("/voice/transcribe", """{"text":"in May?"}""")
    }

    @Test
    fun voiceTypingIsTheChatsOwnAndAsksOutsideThisWindow() {
        // Only there does the app record on a computer.
        if (!recordingAvailable) return
        val server = ownBot().also { it.voices.account = FakeVoices.INCLUDED }
        server.asksForTheVoice()
        server.openHome(Nadi2FormFactor.DESKTOP, commands = commands, around = recorded) {
            waitUntil(timeoutMillis = 10_000) { shell.pointBots.value != null && shell.pointVoice != null }
            val life = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            val said = mutableListOf<String>()
            val voice = runOnIdle { shell.pointVoice!!(shell.pointBots.value!!.single(), life)!! }
            runOnIdle {
                voice.consent.shown(true)
                voice.dictation.start { said += it }
            }
            waitUntil(timeoutMillis = 10_000) { voice.consent.questions.value.isNotEmpty() }
            waitForIdle()
            assertTrue(voice.asks)
            assertFalse(shows("Example Voice"), "not behind the box, in this window")
            assertFalse(recorder.open)
            voice.consent.questions.value.single().answer(true)
            waitUntil(timeoutMillis = 10_000) { recorder.open }
            runOnIdle { voice.dictation.finish() }
            waitUntil(timeoutMillis = 10_000) { said.isNotEmpty() }
            assertEquals(listOf("in May?"), said)
            assertEquals(1, server.sentTo("/voice/transcribe").size)
            runOnIdle { assertNull(shell.pointVoice!!(PointBot("gone", "Gone", null), life)) }
            life.cancel()
        }
        assertNull(shell.pointVoice)
    }

    @Test
    fun whereNothingWritesDownWhatIsSaidThereIsNoVoiceTyping() = ownBot(without = setOf(ServerRoute.TRANSCRIBE)).openHome(Nadi2FormFactor.DESKTOP, commands = commands, around = recorded) {
        waitUntil(timeoutMillis = 10_000) { shell.pointBots.value != null && shell.pointVoice != null }
        assertFalse(shows("Dictate"), "nor in the chat")
        val life = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        runOnIdle { assertNull(shell.pointVoice!!(shell.pointBots.value!!.single(), life)) }
        life.cancel()
    }

    @Test
    fun aServerThatTakesNoPicksDoesNotOfferItAndSaysSoWhenAsked() {
        ownBot(without = setOf(ServerRoute.POINT_AND_ASK)).openHome(Nadi2FormFactor.DESKTOP, commands = commands, around = around) {
            waitUntil(timeoutMillis = 10_000) { shell.pointBots.value != null }
            assertNull(shell.pointChat)
            commands.send(AppCommand.Settings)
            waitFor("Your computers")
            onAllNodesWithText("Your computers").onFirst().performClick()
            waitForIdle()
            assertFalse(shows("Ask a bot about something on your screen."))
            pointAsk.needs(PointAskNeed.SERVER)
            commands.send(AppCommand.PointAskSettings)
            waitFor("Point and Ask does not work with this server yet.")
        }
    }

    @Test
    fun itIsOfferedUnderTheChatsOnlyWhenTheServerTakesPicks() {
        val fresh: @Composable (@Composable () -> Unit) -> Unit = { home -> around { CompositionLocalProvider(LocalPointAsk provides remember { MacPointAsk(InMemoryLocalPreferences(), FakeKeys()) {} }, content = home) } }
        for (served in listOf(true, false)) ownBot(without = setOfNotNull(ServerRoute.POINT_AND_ASK.takeIf { !served })).openHome(Nadi2FormFactor.DESKTOP, commands = commands, around = fresh) {
            waitUntil(timeoutMillis = 10_000) { shell.pointBots.value != null }
            waitForIdle()
            assertEquals(served, shows("Point at something in any app and ask a bot about it."))
        }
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
