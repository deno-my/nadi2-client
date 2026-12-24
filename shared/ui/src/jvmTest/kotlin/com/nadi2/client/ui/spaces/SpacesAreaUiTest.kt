package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SpacesAreaUiTest {
    private val server = SpacesServer("home" to "Personal", "work" to "Work")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val shown = CopyOnWriteArrayList<String>()
    private val removed = CopyOnWriteArrayList<Pair<String, String>>()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun section(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, check: ComposeUiTest.(SpacesArea) -> Unit) = runComposeUiTest {
        val store = ChatListStore(server::transport, scope)
        val area = SpacesArea(SpacesViewModel(store, shown = { "home" }, onShow = { shown += it }, onRemoved = { gone, next -> removed += gone to next }))
        area.open()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                Column { area.pages().last().content() }
                area.Questions()
            }
        }
        waitUntilExactlyOneExists(hasText("Work"))
        check(area)
    }

    @Test
    fun aSpaceIsRenamed() = section { area ->
        onNodeWithText("Work").performClick()
        onNodeWithText("Rename").performClick()
        onNode(hasSetTextAction()).performTextReplacement("Shop")
        onNodeWithText("Rename Space").assertExists()
        onAllNodes(hasText("Rename"))[1].performClick()
        waitUntilExactlyOneExists(hasText("Shop"))
        assertEquals("""POST /spaces/work {"name":"Shop"}""", server.sent.single())
        assertEquals(true, area.back())
        assertEquals(false, area.back())
    }

    @Test
    fun deletingSaysHowManyBotsGoAndShowsTheSpaceTheServerNames() = section(Nadi2FormFactor.TOUCH) {
        server.answers["POST /spaces/work/remove"] = HttpStatusCode.Conflict to """{"code":"CONFLICT","status":409,"message":"A bot is still working"}"""
        onNodeWithText("Work").performClick()
        onNodeWithText("Delete Space").performClick()
        onNodeWithText("Delete Work and its 2 bots?").assertExists()
        onNodeWithText("Delete").performClick()
        waitUntilExactlyOneExists(hasText("A bot is still working"))
        assertEquals(emptyList(), removed.toList())
        server.answers.clear()
        onNodeWithText("Delete").performClick()
        waitUntil { removed.isNotEmpty() }
        assertEquals("work" to "home", removed.single())
        onNodeWithText("Personal").performClick()
        // The person's own space has nothing to delete.
        onNodeWithText("Delete Space").assertDoesNotExist()
    }

    @Test
    fun aNewSpaceAsksWhatItMayUseOnlyWhereThereIsSomething() = section {
        onNodeWithText("New Space").performClick()
        onNode(hasSetTextAction()).performTextInput("Shop")
        onNodeWithText("Create").performClick()
        waitUntil { shown == listOf("made") }
        onNodeWithText("Shop").assertExists()
        onNodeWithText("What can this Space use?").assertDoesNotExist()
    }

    @Test
    fun whatANewSpaceMayUseStartsAsChosenForAllSpaces() = section {
        server.answers["GET /space-items"] = HttpStatusCode.OK to """[{"kind":"skill","id":"k1","name":"House style","availability":{"allSpaces":true}},{"kind":"install","id":"p1","name":"Baker","availability":{"allSpaces":false,"spaceIds":["home"]}}]"""
        server.answers["POST /space-items"] = HttpStatusCode.InternalServerError to """{"message":"Boom"}"""
        onNodeWithText("New Space").performClick()
        onNode(hasSetTextAction()).performTextInput("Shop")
        onNodeWithText("Create").performClick()
        waitUntilExactlyOneExists(hasText("What can this Space use?"))
        onNodeWithText("House style").assertIsOn()
        onNodeWithText("Baker").assertIsOff().performClick()
        onNodeWithText("House style").performClick()
        onNodeWithText("Continue").performClick()
        waitUntil { server.sent.size == 2 }
        waitForIdle()
        assertEquals(emptyList(), shown.toList())
        server.answers.remove("POST /space-items")
        onNodeWithText("Continue").performClick()
        waitUntil { shown.isNotEmpty() }
        assertEquals("""POST /space-items {"spaceId":"made","items":[{"kind":"install","id":"p1"}]}""", server.sent.last())
    }

    private fun people(canManage: Boolean = true, open: Int = 0, outside: Boolean = true) {
        server.answers["GET /spaces/work/members"] = HttpStatusCode.OK to """{"spaceName":"Work","canManage":$canManage,"openInvites":$open,"organizationName":"Bakery","takesSpaceInvites":$outside,
            "members":[{"userId":"u1","name":"Aina","email":"aina@example.com","role":"owner"},{"userId":"u2","name":"","email":"mei@example.org","role":"member","guest":true}],
            "addable":[{"userId":"u3","name":"Hakim","email":"hakim@example.com","role":"member"}]}"""
    }

    @Test
    fun anInvitationByEmailSaysWhatSomeoneFromOutsideSees() = section {
        people()
        server.answers["POST /spaces/work/invites"] = HttpStatusCode.OK to """{"url":"https://example.test/invite/abc","expiresAt":"2030-01-01T00:00:00.000Z","emailed":true}"""
        onNodeWithText("Work").performClick()
        waitUntilExactlyOneExists(hasText("Owner"))
        onNodeWithText("External").assertExists()
        onNodeWithText("Invite").performClick()
        onNodeWithText("Hakim").assertExists()
        onNodeWithText("Invite by email").performClick()
        onNode(hasSetTextAction()).performTextInput("new@example")
        onNodeWithText("Not in Bakery. They'll only see this Space.").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextInput(".org")
        onNodeWithText("Not in Bakery. They'll only see this Space.").assertExists()
        onAllNodes(hasText("Invite"))[1].performClick()
        waitUntilExactlyOneExists(hasText("Invitation sent"))
        assertEquals("""POST /spaces/work/invites {"email":"new@example.org"}""", server.sent.single())
    }

    @Test
    fun aLinkIsCopiedAndSomeoneOfTheOrganizationIsAddedAtOnce() = section {
        people(open = 1)
        server.answers["POST /spaces/work/invites"] = HttpStatusCode.OK to """{"url":"https://example.test/invite/abc","expiresAt":"2030-01-01T00:00:00.000Z"}"""
        onNodeWithText("Work").performClick()
        waitUntilExactlyOneExists(hasText("Invite"))
        onNodeWithText("Invite").performClick()
        onNodeWithText("Copy invite link").performClick()
        waitUntilExactlyOneExists(hasText("Link copied"))
        onNodeWithText("Invite").performClick()
        onNodeWithText("Hakim").performClick()
        waitUntil { server.sent.size == 2 }
        waitUntil { onAllNodes(hasText("Link copied")).fetchSemanticsNodes().isEmpty() }
        onNodeWithText("Cancel open invites").performClick()
        waitUntil { server.sent.size == 3 }
        assertEquals(listOf("POST /spaces/work/invites {}", """POST /spaces/work/members {"userId":"u3"}""", "POST /spaces/work/invites/cancel {}"), server.sent.toList())
    }

    @Test
    fun aMemberSeesThePeopleAndInvitesNobody() = section {
        people(canManage = false, open = 1)
        onNodeWithText("Work").performClick()
        waitUntilExactlyOneExists(hasText("Owner"))
        onNodeWithText("Invite").assertDoesNotExist()
        onNodeWithText("Cancel open invites").assertDoesNotExist()
    }

    @Test
    fun anOrganizationThatKeepsToItselfOnlyAddsItsOwn() = section {
        people(outside = false)
        onNodeWithText("Work").performClick()
        waitUntilExactlyOneExists(hasText("Invite"))
        onNodeWithText("Invite").performClick()
        onNodeWithText("Hakim").assertExists()
        onNodeWithText("Invite by email").assertDoesNotExist()
        onNodeWithText("Copy invite link").assertDoesNotExist()
    }
}
