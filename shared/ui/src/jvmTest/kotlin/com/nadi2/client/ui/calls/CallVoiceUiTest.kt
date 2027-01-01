package com.nadi2.client.ui.calls

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.ui.FakeVoices
import com.nadi2.client.ui.shows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Whose voice a call uses: the space's own where it has that setting, and else the account's. */
@OptIn(ExperimentalTestApi::class)
internal class CallVoiceUiTest : WholeCallTesting() {
    init {
        home.answer("/calls/ticket", """{"ticket":"made-up"}""")
        // What another space keeps says nothing of the one the call is in.
        home.voices.ofSpaces["other"] = FakeVoices.NONE
    }

    private fun goesTurnByTurn() = app {
        call()
        ask("Hello")
        press("Hang up")
        assertOver()
        assertEquals(emptyList(), home.sentTo("/calls/ticket"))
        assertEquals(setOf<String?>("home"), (home.askedIn("/space-settings") + home.askedIn("/voice/settings")).toSet())
    }

    private fun goesLive() = app {
        press("Call")
        until("the line is open") { home.lines.opened.isNotEmpty() }
        pass(CallSession.SHORTEST_RING)
        see(bar("Listening"))
        press("Hang up")
        assertOver()
        assertEquals(1, home.sentTo("/calls/ticket").size)
    }

    /** To the space's own page where it has that setting, as the account's would change nothing for the call. */
    private fun leadsToVoiceSettings(ofSpace: Boolean) {
        val leads: ComposeUiTest.() -> Unit = {
            assertFalse(shows("Voice"))
            press("Call")
            until("the call is off") { host.call == null }
            see("Voice")
            if (ofSpace) see("Use account settings")
            see("Voice provider")
            assertEquals(ofSpace, shows("Use account settings"))
            assertNothingBegan()
        }
        app(leads)
        phone(leads)
    }

    private fun ComposeUiTest.assertNothingBegan() {
        assertNull(host.call)
        assertEquals(0, sounds.size)
        assertEquals(emptyList(), home.sentTo("/calls/ticket"))
        assertEquals(emptyList(), home.sentTo("/calls/end"))
    }

    @Test
    fun theIncludedVoiceAlone() = goesTurnByTurn()

    @Test
    fun theAccountsOwnVoiceLive() {
        home.voices.account = FakeVoices.own("google")
        goesLive()
    }

    @Test
    fun theAccountsOwnVoiceTurnByTurn() {
        home.voices.account = FakeVoices.own("elevenlabs", realtime = false)
        goesTurnByTurn()
    }

    @Test
    fun aVoiceSwitchedToIsTheNextCalls() = app {
        call()
        press("Hang up")
        assertOver()
        home.voices.account = FakeVoices.own("xai")
        press("Call")
        until("the line is open") { home.lines.opened.isNotEmpty() }
        pass(CallSession.SHORTEST_RING)
        press("Hang up")
        assertOver(told = 2)
        home.voices.account = FakeVoices.INCLUDED
        call()
        press("Hang up")
        assertOver(told = 3)
        assertEquals(1, home.sentTo("/calls/ticket").size)
    }

    @Test
    fun aSpacesOwnVoiceLive() {
        home.voices.ofSpaces["home"] = FakeVoices.own("openai")
        goesLive()
    }

    @Test
    fun aSpacesOwnVoiceGoesTurnByTurnThoughTheAccountsIsLive() {
        home.voices.account = FakeVoices.own("openai")
        home.voices.ofSpaces["home"] = FakeVoices.own("elevenlabs", realtime = false)
        goesTurnByTurn()
    }

    @Test
    fun aSpaceThatHasItsOwnSettingAndNothingConnectedHasNoVoice() {
        home.voices.account = FakeVoices.own("openai")
        home.voices.ofSpaces["home"] = FakeVoices.NONE
        leadsToVoiceSettings(ofSpace = true)
    }

    @Test
    fun aSpacesOwnVoiceThatWritesNothingDownIsNotEnough() {
        home.voices.ofSpaces["home"] = FakeVoices.own("elevenlabs", realtime = false, transcribe = false)
        leadsToVoiceSettings(ofSpace = true)
    }

    @Test
    fun noVoiceAnywhere() {
        home.voices.account = FakeVoices.NONE
        leadsToVoiceSettings(ofSpace = false)
    }

    /** It is not known then whose voice applies, which is not the same as none. */
    @Test
    fun aFailureSaysWhyAndNotThatThereIsNoVoice() {
        home.answer("/space-settings", """{"code":"X","status":409,"message":"The space is being moved."}""", 409)
        app {
            press("Call")
            see("The space is being moved.")
            assertFalse(shows("Voice"))
            assertNothingBegan()
            assertEquals(0, home.askedIn("/voice/settings").size)
            // The next try can work.
            home.answers.remove("/space-settings")
            call()
            press("Hang up")
            assertOver()
        }
    }

    @Test
    fun anOlderServerHasTheAccountsVoice() {
        home.answer("/space-settings", """{"code":"NOT_FOUND","status":404,"message":"Not found"}""", 404)
        goesTurnByTurn()
    }
}
