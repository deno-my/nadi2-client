package com.nadi2.client.ui.calls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.FakeVoices
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Calls beside group chats: a group cannot be called, and one in the list changes nothing for the calls of its bots. */
@OptIn(ExperimentalTestApi::class)
internal class CallsAndGroupsUiTest : WholeCallTesting() {
    init {
        home.answer("/calls/ticket", """{"ticket":"made-up"}""")
        home.answers["work:/voice/prepare"] = { 200 to if (home.voices.speaks("work")) """{"ready":true,"utterances":["${it.field("text")}"]}""" else """{"ready":false,"utterances":[]}""" }
        // Two spaces, each with a group of its bots.
        fun String.atWork() = replace("\"spaceId\":\"home\"", "\"spaceId\":\"work\"")
        val here = FakeHome.spaces(
            bots = listOf(FakeHome.bot("a", "Writer"), FakeHome.bot("b", "Researcher")),
            groups = listOf(FakeHome.group("g", "Penang trip", "a" to "Writer", "b" to "Researcher")),
        )
        val work = """,{"id":"work","name":"Work","isDefault":false,"hasContent":true,"hasGuests":false,"groups":[${FakeHome.group("w", "Launch", "c" to "Planner", "d" to "Seller").atWork()}],"externalConversations":[],"botSections":[],"bots":[${FakeHome.bot("c", "Planner").atWork()},${FakeHome.bot("d", "Seller").atWork()}]}]}"""
        home.answer("/spaces", here.removeSuffix("]}") + work)
    }

    /** The app on a computer and then on a phone, with what [found] names open. */
    private fun opened(found: SearchTarget, test: ComposeUiTest.(Nadi2FormFactor) -> Unit) {
        for (form in Nadi2FormFactor.entries) {
            val around: @Composable (@Composable () -> Unit) -> Unit = { content ->
                CompositionLocalProvider(LocalCalls provides remember { make(home.session) }, content = content)
            }
            home.open(form, chat = null, shown = "Here is the plan", start = HomeStart(found = found), around = around) { test(form) }
        }
    }

    @Test
    fun aGroupHasNoCallButton() = opened(SearchTarget("home", "", groupId = "g")) { form ->
        // The box of a bot's chat has the button in the place of Send.
        waitFor("Send")
        assertFalse(shows("Call"), "$form")
        assertNull(host.call)
    }

    @Test
    fun theVoiceOfASecondSpaceIsUsedThere() {
        home.voices.ofSpaces["work"] = FakeVoices.own("openai")
        opened(SearchTarget("work", "c")) { form ->
            val lines = home.lines.opened.size
            press("Call")
            until("the line is open") { home.lines.opened.size > lines }
            pass(CallSession.SHORTEST_RING)
            assertEquals(setOf<String?>("work"), home.askedIn("/calls/ticket").toSet(), "$form")
            assertEquals("work", home.askedIn("/voice/settings").last(), "$form")
            press("Hang up")
            assertOver(told = home.sentTo("/calls/ticket").size)
        }
    }

    @Test
    fun aSecondSpaceWithoutItsOwnVoiceLeadsToItsOwnPage() {
        home.voices.ofSpaces["work"] = FakeVoices.NONE
        opened(SearchTarget("work", "c")) { form ->
            press("Call")
            until("the call is off") { host.call == null }
            see("Use account settings")
            see("Voice provider")
            assertEquals(emptyList(), home.sentTo("/calls/ticket"), "$form")
        }
    }
}
