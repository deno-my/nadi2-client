package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.organization.press
import com.nadi2.client.ui.theme.Nadi2FormFactor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Who can use or edit a bot, and the permissions in its profile. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class BotAccessUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private var access = access()

    private fun access(selected: Boolean = false, reason: String? = null, members: String = "", at: String = "t1") =
        """{"botId":"a","access":"${if (selected) "selected" else "space"}","spaceRole":"user","members":[$members],"owners":[{"userId":"u1","name":"Aina","role":"owner"}],
            "spaceMembers":[{"userId":"u1","name":"Aina"},{"userId":"u2","name":"Daniel"},{"userId":"u3","name":"Siti"}],"canRestrictReason":${reason?.let { "\"$it\"" }},"updatedAt":"$at"}"""

    private fun bot(manages: Boolean = true, edits: Boolean = true, more: String = "") =
        """{"id":"a","spaceId":"home","name":"Writer","title":"","description":"","instructions":"","color":"#2A92FE","pinned":false,"sectionId":null,"archivedAt":null,"unread":false,
            "parentBotId":null,"memoryScope":null,"threadId":"t","preview":"","status":"idle","updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,"autoSpeak":false,
            "thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false,"modelProvider":null,"modelId":null,"notifyOnFinish":true,"canEdit":$edits,"canManageAccess":$manages,
            "disabledBuiltinTools":[],"computerMode":"team","dailyCheckIns":true,"fleetManagement":false,"crossSpaceCommunication":true,"conversationMode":"shared"$more}"""

    private fun server(without: Set<ServerRoute> = emptySet(), profile: String = bot()) = FakeHome(without).apply {
        answer("/bots/a", profile)
        answers["/bots/a/access"] = { 200 to access }
    }

    private fun FakeHome.profile(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, test: ComposeUiTest.() -> Unit) = open(form, shown = if (form == Nadi2FormFactor.TOUCH) "Permissions" else "Here is the plan", start = HomeStart(chatWithBot = "a", profileOfBot = "a"), test = test)

    private fun ComposeUiTest.tap(text: String) = press(text, last = true)

    @Test
    fun aFewPeopleAreChosenAndSavedTogether() {
        for (form in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) {
            access = access()
            val server = server()
            server.profile(form) {
                waitFor("Who can use it")
                tap("Who can use it")
                waitFor("Selected people")
                tap("Selected people")
                tap("Add a person")
                waitFor("Siti")
                tap("Siti")
                tap("Can use")
                tap("Can edit")
                assertEquals(emptyList(), server.sentTo("/bots/a/access"), "nothing is saved before Save")
                val now = access(selected = true, members = """{"userId":"u3","name":"Siti","role":"editor"}""", at = "t2")
                server.answers["/bots/a/access"] = { 200 to now }
                tap("Save")
                waitFor("2 people")
            }
            assertEquals("""{"access":"selected","members":[{"userId":"u3","role":"editor"}],"expectedUpdatedAt":"t1"}""", server.sentTo("/bots/a/access").single())
        }
    }

    @Test
    fun aChangeSomeoneElseMadeFirstIsShown() {
        val server = server()
        server.answers["/bots/a/access"] = { body ->
            if (body.isEmpty()) 200 to access
            else {
                access = access(selected = true, members = """{"userId":"u2","name":"Daniel","role":"user"}""", at = "t5")
                409 to """{"code":"CONFLICT","status":409,"message":"Changed"}"""
            }
        }
        server.profile {
            waitFor("Who can use it")
            tap("Who can use it")
            waitFor("Selected people")
            tap("Selected people")
            tap("Save")
            waitFor("Someone else changed this. Here is how it is now.")
            assertTrue(shows("Daniel"))
        }
    }

    @Test
    fun aBotOnTheTeamComputerIsGivenItsOwnFirst() {
        access = access(reason = "team_computer")
        val server = server()
        server.profile {
            waitFor("Who can use it")
            tap("Who can use it")
            waitFor("Give it its own")
            tap("Selected people")
            assertFalse(shows("Add a person"))
            tap("Give it its own")
            waitFor("Give Writer its own computer?")
            assertEquals(emptyList(), server.sentTo("/bots/a/computer/mode"))
            server.answers["/bots/a/computer/mode"] = {
                access = access()
                200 to bot().replace("\"team\"", "\"dedicated\"")
            }
            tap("Give its own computer")
            // The window stays, and now lets the person choose.
            waitGone("Give it its own")
            tap("Selected people")
            waitFor("Add a person")
        }
    }

    @Test
    fun onlySomeoneWhoMayChooseIsAsked() {
        server(profile = bot(manages = false)).profile {
            waitFor("Permissions")
            assertFalse(shows("Who can use it"))
        }
        server(without = setOf(ServerRoute.BOT_ACCESS)).profile {
            waitFor("Permissions")
            assertFalse(shows("Who can use it"))
        }
    }

    @Test
    fun aBotWithPrivateChatsIsOnlyUsed() {
        access = access(selected = true, members = """{"userId":"u2","name":"Daniel","role":"editor"}""")
        server(profile = bot(more = ""","x":1""").replace("\"shared\"", "\"private\"")).profile {
            waitFor("2 people")
            tap("Who can use it")
            waitFor("Each person has a private chat with this bot, so nobody else can edit it.")
            assertTrue(shows("Can use"))
            assertFalse(shows("Can edit"))
        }
    }
}
