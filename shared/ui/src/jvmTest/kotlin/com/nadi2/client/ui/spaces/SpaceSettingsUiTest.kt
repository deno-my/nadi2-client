package com.nadi2.client.ui.spaces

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
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.ui.organization.press
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** General and Members of a Space's settings, and what a new Space asks. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SpaceSettingsUiTest {
    private val server = SpacesServer("home" to "Personal", "work" to "Work")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val shown = CopyOnWriteArrayList<String>()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun settings(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, of: String = "work", check: ComposeUiTest.(SpaceSettingsStage) -> Unit) = runComposeUiTest {
        val stage = SpaceSettingsStage(server, scope, of, SpaceParts(ServerRoute.entries.toSet()), null, null)
        with(stage) { show(form) }
        waitFor("General")
        check(stage)
    }

    private fun newSpace(check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val store = ChatListStore(server::transport, scope)
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { NewSpaceQuestion(store, "home", {}, { shown += it }) } }
        check()
    }

    @Test
    fun aSpaceIsRenamed() = settings {
        waitFor("Work settings")
        onNodeWithText("Rename").performClick()
        onNode(hasSetTextAction()).performTextReplacement("Shop")
        onNodeWithText("Rename Space").assertExists()
        onAllNodes(hasText("Rename"))[1].performClick()
        waitFor("Shop settings")
        assertEquals("""POST /spaces/work {"name":"Shop"}""", server.sent.single())
    }

    @Test
    fun deletingSaysHowManyBotsGoAndTheNextSpacesSettingsShow() = settings(Nadi2FormFactor.TOUCH) { stage ->
        server.answers["POST /spaces/work/remove"] = HttpStatusCode.Conflict to """{"code":"CONFLICT","status":409,"message":"A bot is still working"}"""
        openSection("General")
        press("Delete Space")
        onNodeWithText("Delete Work and its 2 bots?").assertExists()
        onNodeWithText("Delete").performClick()
        waitFor("A bot is still working")
        assertEquals(emptyList(), stage.gone.toList())
        server.answers.clear()
        onNodeWithText("Delete").performClick()
        waitUntil { stage.gone.isNotEmpty() }
        assertEquals("work" to "home", stage.gone.single())
        // One is left, so there is no name to say and nobody to delete it for.
        waitFor("Space settings")
        openSection("General")
        waitFor("Personal")
        onNodeWithText("Delete Space").assertDoesNotExist()
    }

    /** With one Space all of its settings are one list, and what is the person's own is with the account's. */
    @Test
    fun anOnlySpaceHasNoNameInItsSettingsAndNoGroupForThePerson() {
        server.spaces.removeIf { it.first == "work" }
        for (form in Nadi2FormFactor.entries) settings(form, of = "home") {
            waitFor("Space settings")
            for (shown in listOf("Members", "Rules", "Memory", "Computers")) assertTrue(shows(shown), shown)
            for (hidden in listOf("Models", "Approvals", "Vault", "Voice", "Everyone in Personal", "Only you in Personal", "Personal settings", "Delete Space")) assertFalse(shows(hidden), hidden)
        }
    }

    @Test
    fun severalSpacesHaveWhatIsForEveryoneApartFromWhatIsForThePerson() {
        server.spaces += "trips" to "Trips"
        server.answers["GET /space-settings"] = HttpStatusCode.OK to """["voice"]"""
        people()
        for (form in Nadi2FormFactor.entries) settings(form) {
            for (shown in listOf("Work settings", "Everyone in Work", "Only you in Work", "2", "Own")) waitFor(shown)
            // Models, approvals and the vault. The voice is the Space's own.
            assertEquals(3, onAllNodes(hasText("Same as account")).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun aNewSpaceAsksWhatItMayUseOnlyWhereThereIsSomething() = newSpace {
        onNode(hasSetTextAction()).performTextInput("Shop")
        onNodeWithText("Create").performClick()
        waitUntil { shown == listOf("made") }
        onNodeWithText("What can this Space use?").assertDoesNotExist()
    }

    @Test
    fun whatANewSpaceMayUseStartsAsChosenForAllSpaces() = newSpace {
        server.answers["GET /space-items"] = HttpStatusCode.OK to """[{"kind":"skill","id":"k1","name":"House style","availability":{"allSpaces":true}},{"kind":"install","id":"p1","name":"Baker","availability":{"allSpaces":false,"spaceIds":["home"]}}]"""
        server.answers["POST /space-items"] = HttpStatusCode.InternalServerError to """{"message":"Boom"}"""
        onNode(hasSetTextAction()).performTextInput("Shop")
        onNodeWithText("Create").performClick()
        waitFor("What can this Space use?")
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

    /** The Members page of Work, with the people [people] says. */
    private fun members(canManage: Boolean = true, open: Int = 0, outside: Boolean = true, check: ComposeUiTest.() -> Unit) {
        people(canManage, open, outside)
        settings {
            openSection("Members")
            check()
        }
    }

    @Test
    fun anInvitationByEmailSaysWhatSomeoneFromOutsideSees() = members() {
        server.answers["POST /spaces/work/invites"] = HttpStatusCode.OK to """{"url":"https://example.test/invite/abc","expiresAt":"2030-01-01T00:00:00.000Z","emailed":true}"""
        waitUntilExactlyOneExists(hasText("Owner"))
        onNodeWithText("External").assertExists()
        onNodeWithText("Invite someone").performClick()
        onNodeWithText("Hakim").assertExists()
        onNodeWithText("Invite by email").performClick()
        onNode(hasSetTextAction()).performTextInput("new@example")
        onNodeWithText("Not in Bakery. They'll only see this Space.").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextInput(".org")
        onNodeWithText("Not in Bakery. They'll only see this Space.").assertExists()
        onNodeWithText("Invite").performClick()
        waitUntilExactlyOneExists(hasText("Invitation sent"))
        assertEquals("""POST /spaces/work/invites {"email":"new@example.org"}""", server.sent.single())
    }

    @Test
    fun aLinkIsCopiedAndSomeoneOfTheOrganizationIsAddedAtOnce() = members(open = 1) {
        server.answers["POST /spaces/work/invites"] = HttpStatusCode.OK to """{"url":"https://example.test/invite/abc","expiresAt":"2030-01-01T00:00:00.000Z"}"""
        waitUntilExactlyOneExists(hasText("Invite someone"))
        onNodeWithText("Invite someone").performClick()
        onNodeWithText("Copy invite link").performClick()
        waitUntilExactlyOneExists(hasText("Link copied"))
        onNodeWithText("Invite someone").performClick()
        onNodeWithText("Hakim").performClick()
        waitUntil { server.sent.size == 2 }
        waitUntil { onAllNodes(hasText("Link copied")).fetchSemanticsNodes().isEmpty() }
        onNodeWithText("Cancel open invites").performClick()
        waitUntil { server.sent.size == 3 }
        assertEquals(listOf("POST /spaces/work/invites {}", """POST /spaces/work/members {"userId":"u3"}""", "POST /spaces/work/invites/cancel {}"), server.sent.toList())
    }

    @Test
    fun aMemberSeesThePeopleAndInvitesNobody() = members(canManage = false, open = 1) {
        waitUntilExactlyOneExists(hasText("Owner"))
        onNodeWithText("Invite someone").assertDoesNotExist()
        onNodeWithText("Cancel open invites").assertDoesNotExist()
    }

    @Test
    fun anOrganizationThatKeepsToItselfOnlyAddsItsOwn() = members(outside = false) {
        waitUntilExactlyOneExists(hasText("Invite someone"))
        onNodeWithText("Invite someone").performClick()
        onNodeWithText("Hakim").assertExists()
        onNodeWithText("Invite by email").assertDoesNotExist()
        onNodeWithText("Copy invite link").assertDoesNotExist()
    }
}
