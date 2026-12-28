package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.theme.Nadi2FormFactor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Slack channels a bot takes part in: how it does, and what its runs ask the person. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class TeamChatsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun chat(id: String, name: String?, owned: Boolean = true, connected: Boolean = true) =
        """{"id":"$id","spaceId":"home","botId":"a","provider":"slack","connected":$connected,"owned":$owned,"displayName":${name?.let { "\"$it\"" }},"participantNames":["Aina","Farid"],
            "teamChatAmbientEnabled":null,"teamChatRules":null,"automatedSenderPolicies":{},"automatedSenders":[{"id":"u1","name":"Deploys"}],"threadId":"t9","preview":"","unread":false,"updatedAt":"2026-12-20T10:00:00.000Z"}"""

    private fun teams(everyMessage: Boolean, rules: String) =
        """,$PROFILE,"teamChatAmbientEnabled":$everyMessage,"teamChatRules":"$rules""""

    private val question = """{"kind":"ask","text":"Post it now?","status":"pending","actions":[{"id":"yes","label":"Yes"},{"id":"no","label":"Not yet"}]}"""
    private val open = """{"kind":"ask","text":"Which room is it for?","status":"pending","actions":[]}"""

    private fun ask(id: String, seq: Int, block: String) = FakeHome.message(id, seq, "bot", block)

    private fun server(without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        answer(
            "/spaces",
            FakeHome.spaces(
                listOf(FakeHome.bot("a", "Writer"), FakeHome.bot("b", "Researcher")), chats = listOf(chat("c1", "#launch"), chat("c2", null, owned = false, connected = false)).joinToString(","),
                currentBots = FakeHome.bot("a", "Writer", extra = teams(true, "Be brief")) + "," + FakeHome.bot("b", "Researcher", extra = teams(false, "")),
            ),
        )
        answer("/channels", """{"channels":[{"provider":"slack","name":"Slack","logo":null,"linked":false,"connect":"workspace","directMessages":false}],"workspaces":[],"links":[],"linkableBots":[],"workspaceBots":[]}""")
        answer("/apps/catalog", """{"categories":[{"id":"productivity","name":"Communication"}],"apps":[]}""")
        answer("/apps/accounts", """{"accounts":[]}""")
        answer("/channels/conversations/c1/bots", """[{"id":"a","name":"Writer"},{"id":"b","name":"Researcher"}]""")
        answer("/channels/conversations/c1/asks", """{"title":"#launch","messages":[]}""")
        answer("/channels/conversations/c1", """{"ok":true}""")
        answer("/channels/conversations/c1/remove", """{"ok":true}""")
        answer("/channels/conversations/c1/answer", """{"ok":true}""")
    }

    private fun FakeHome.asks(vararg messages: String) = answer("/channels/conversations/c1/asks", """{"title":"#launch","messages":[${messages.joinToString(",")}]}""")

    /** Opens Slack in App Connect. */
    private fun FakeHome.slack(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, test: ComposeUiTest.() -> Unit) = open(form, chat = null, shown = "Slack", destination = Destination.CONNECT) {
        onAllNodesWithText("Slack").onFirst().performClick()
        waitFor("Message your bots from Slack")
        test()
    }

    private fun ComposeUiTest.pick(row: String, choice: String) {
        onNode(hasText(row) and hasClickAction()).performScrollTo().performClick()
        waitFor(choice)
        onAllNodesWithText(choice).onLast().performClick()
        waitForIdle()
    }

    @Test
    fun aConversationIsSetAndSaved() {
        for (form in Nadi2FormFactor.entries) {
            val server = server()
            server.slack(form) {
                waitFor("Conversations")
                // Another person's says only that it is there.
                assertTrue(shows("External conversation") && shows("Disconnected"))
                onNodeWithText("#launch").performClick()
                waitFor("Replies to")
                assertTrue(shows("Aina, Farid"))
                // It follows the bot, which answers every message.
                assertTrue(shows("Every message"))
                pick("Replies to", "Mentions only")
                pick("Deploys", "Group updates")
                onNodeWithContentDescription("Hours between updates from Deploys").performTextReplacement("12")
                onNodeWithContentDescription("Instructions for this room").performScrollTo().performTextInput("Only launches")
                onNodeWithText("Save").performScrollTo().performClick()
                waitFor("Saved")
                val sent = server.sentTo("/channels/conversations/c1").single()
                assertContains(sent, """"teamChatAmbientEnabled":false,"teamChatRules":"Only launches","automatedSenderPolicies":{"u1":{"name":"Deploys","mode":"rollup","rollupHours":12}}""")
                assertContains(sent, """"previousPolicy":{"teamChatAmbientEnabled":null,"teamChatRules":null,"automatedSenderPolicies":{}}""")
                assertFalse("botId" in sent, "the bot was not changed")
                // Emptied, the room follows the bot again, and that is not saved yet.
                onNodeWithText("Reset").performScrollTo().performClick()
                waitGone("Saved")
                assertFalse(shows("Reset"))
            }
        }
    }

    @Test
    fun anotherBotCanAnswerThere() {
        val server = server()
        server.slack {
            waitFor("#launch")
            onNodeWithText("#launch").performClick()
            waitFor("Bot")
            pick("Bot", "Researcher")
            assertTrue(shows("Mentions only"), "as that bot does")
            onNodeWithText("Save").performScrollTo().performClick()
            waitFor("Saved")
            assertContains(server.sentTo("/channels/conversations/c1").single(), """"botId":"b"""")
        }
    }

    @Test
    fun aRefusedSaveKeepsWhatWasSetAndSaysSo() {
        val server = server().apply { answer("/channels/conversations/c1", """{"code":"CONFLICT","status":409,"message":"Changed"}""", 409) }
        server.slack {
            waitFor("#launch")
            onNodeWithText("#launch").performClick()
            waitFor("Replies to")
            pick("Replies to", "Mentions only")
            onNodeWithText("Save").performScrollTo().performClick()
            waitFor("It was changed somewhere else. Check it and save again.")
            assertTrue(shows("Mentions only"))
            assertFalse(shows("Saved"))
        }
    }

    @Test
    fun aConversationIsRemovedOnceAgreed() {
        val server = server()
        server.slack {
            waitFor("#launch")
            onNodeWithText("#launch").performClick()
            waitFor("Remove")
            onNodeWithText("Remove").performScrollTo().performClick()
            waitFor("Remove #launch?")
            assertEquals(emptyList(), server.sentTo("/channels/conversations/c1/remove"))
            answerWithoutChats(server)
            onAllNodesWithText("Remove").onLast().performClick()
            waitGone("#launch")
            assertEquals(1, server.sentTo("/channels/conversations/c1/remove").size)
        }
    }

    private fun answerWithoutChats(server: FakeHome) = server.answer("/spaces", FakeHome.spaces(listOf(FakeHome.bot("a", "Writer"))))

    @Test
    fun withoutTheRoutesNothingOfTeamChatsShows() {
        val server = server(without = setOf(ServerRoute.TEAM_CHAT_ASKS, ServerRoute.TEAM_CHAT_SETTINGS)).apply { asks(ask("m1", 1, question)) }
        server.slack {
            waitForIdle()
            assertFalse(shows("Conversations") || shows("#launch"))
        }
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitForIdle()
            assertFalse(shows("Team chats that need you"))
        }
        assertTrue(server.asked.none { it.endsWith("/asks") })
    }

    @Test
    fun aQuestionOfATeamChatIsAnsweredInTheChatsPlace() {
        val server = server().apply { asks(ask("m1", 1, question), ask("m2", 2, open)) }
        server.open(Nadi2FormFactor.DESKTOP, chat = "a") {
            waitFor("Team chats that need you")
            onNodeWithText("#launch").performClick()
            waitFor("Post it now?")
            assertFalse(shows("Here is the plan"))
            server.asks(ask("m2", 2, open))
            onNodeWithText("Yes").performClick()
            waitGone("Post it now?")
            assertEquals("""{"runId":"r","messageId":"m1","answer":"yes"}""", server.sentTo("/channels/conversations/c1/answer").single())

            // One without options takes the person's own words.
            onNodeWithText("Send").assertIsNotEnabled()
            onNodeWithContentDescription("Your answer").performTextInput("The big one")
            onNodeWithText("Send").assertIsEnabled()
            server.asks()
            onNodeWithText("Send").performClick()
            waitFor("Nothing is waiting on you here.")
            assertContains(server.sentTo("/channels/conversations/c1/answer").last(), """"answer":"The big one"""")
            waitGone("Team chats that need you")

            onNodeWithContentDescription("Close").performClick()
            waitFor("Here is the plan")
        }
    }

    @Test
    fun aRefusedAnswerSaysWhyAndAChatOpensOverTheQuestions() {
        val server = server().apply {
            asks(ask("m1", 1, question))
            answer("/channels/conversations/c1/answer", """{"code":"BAD_REQUEST","status":400,"message":"Not now"}""", 400)
        }
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Team chats that need you")
            onNodeWithText("#launch").performClick()
            waitFor("Yes")
            onNodeWithText("Yes").performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Not now", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(shows("Post it now?"))
            onNodeWithText("Writer").performClick()
            waitFor("Here is the plan")
            assertFalse(shows("Post it now?"))
        }
    }

    @Test
    fun aChatThatIsGoneSaysSo() {
        val server = server().apply { asks(ask("m1", 1, question)) }
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Team chats that need you")
            server.answer("/channels/conversations/c1/asks", """{"code":"NOT_FOUND","status":404,"message":"Not found"}""", 404)
            onNodeWithText("#launch").performClick()
            waitFor("This conversation isn't available.")
        }
    }

    @Test
    fun onAPhoneNothingWaitsInTheList() {
        val server = server().apply { asks(ask("m1", 1, question)) }
        server.open(Nadi2FormFactor.TOUCH, chat = null) {
            waitForIdle()
            assertFalse(shows("Team chats that need you"))
        }
    }

    private companion object {
        /** What a bot of the Space that shows has more than its row in the list. */
        const val PROFILE = """"description":"","instructions":"","archivedAt":null,"memoryScope":null,"threadId":"t","computerMode":"team","createdAt":"2026-12-01T08:15:00Z",
            "voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,"webhookConfigured":false"""
    }
}
