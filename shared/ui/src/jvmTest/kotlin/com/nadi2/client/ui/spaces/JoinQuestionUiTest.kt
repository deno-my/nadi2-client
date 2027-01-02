package com.nadi2.client.ui.spaces

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.spaces.InviteLink
import com.nadi2.client.data.spaces.InviteLinksApi
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class JoinQuestionUiTest {
    private val server = SpacesServer("home" to "Personal")
    private val joined = CopyOnWriteArrayList<String>()
    private val closed = CopyOnWriteArrayList<Unit>()

    private fun question(link: InviteLink, check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                JoinQuestion(InviteLinksApi(server.transport(null)), link, onJoined = { joined += it }, onDismiss = { closed += Unit })
            }
        }
        check()
    }

    private fun preview(alreadyMember: Boolean = false) {
        server.answers["POST /space-invites/preview"] = HttpStatusCode.OK to """{"spaceId":"s9","spaceName":"Market","inviterName":"Mei","alreadyMember":$alreadyMember}"""
    }

    @Test
    fun aSpaceSaysWhatJoiningMeansAndOpensOnceJoined() {
        preview()
        server.answers["POST /space-invites/accept"] = HttpStatusCode.OK to """{"spaceId":"s9"}"""
        question(InviteLink.Space("q7")) {
            waitUntilExactlyOneExists(hasText("Join Market"))
            onNodeWithText("Mei invited you").assertExists()
            onNodeWithText("Your other Spaces stay private").assertExists()
            assertEquals(emptyList(), joined.toList())
            onNodeWithText("Join").performClick()
            waitUntil { joined.isNotEmpty() }
            assertEquals(listOf("s9"), joined.toList())
        }
    }

    @Test
    fun someoneAlreadyInTheSpaceIsTakenThere() {
        preview(alreadyMember = true)
        question(InviteLink.Space("q7")) { waitUntil { joined.toList() == listOf("s9") } }
    }

    @Test
    fun aUsedLinkSaysSo() {
        server.answers["POST /space-invites/preview"] = HttpStatusCode.NotFound to """{"message":"Not found"}"""
        question(InviteLink.Space("q7")) {
            waitUntilExactlyOneExists(hasText("This invite link is no longer valid."))
            onNodeWithText("Join").assertDoesNotExist()
            onNodeWithText("Close").performClick()
            assertEquals(1, closed.size)
        }
    }

    @Test
    fun anOrganizationThatTakesNobodySaysWhy() {
        server.answers["GET /invitations/i1"] = HttpStatusCode.OK to """{"organizationName":"Bakery","inviterName":"Mei"}"""
        server.answers["POST /invitations/i1/accept"] = HttpStatusCode.Conflict to """{"code":"CONFLICT","status":409,"message":"This organization is full"}"""
        question(InviteLink.Organization("i1")) {
            waitUntilExactlyOneExists(hasText("Join Bakery"))
            onNodeWithText("Your other Spaces stay private").assertDoesNotExist()
            onNodeWithText("Join").performClick()
            waitUntilExactlyOneExists(hasText("This organization is full"))
            assertEquals(emptyList(), joined.toList())
        }
    }

    private fun refused(code: String, status: HttpStatusCode) {
        server.answers["GET /invitations/i1"] = HttpStatusCode.OK to """{"organizationName":"Bakery","inviterName":"Mei"}"""
        server.answers["POST /invitations/i1/accept"] = status to """{"defined":false,"code":"$code","status":${status.value},"message":"server words"}"""
    }

    @Test
    fun whatOnlyTheOwnerCanChangeIsNotTriedAgain() {
        for ((code, status, said) in listOf(
            Triple("JOIN_NEEDS_OWNER", HttpStatusCode.Conflict, "You can't join this organization right now. Ask its owner for help."),
            Triple("TEAM_PLAN_REQUIRED", HttpStatusCode.Forbidden, "This organization can't take new members right now. Ask its owner for help."),
        )) {
            refused(code, status)
            question(InviteLink.Organization("i1")) {
                waitUntilExactlyOneExists(hasText("Join Bakery"))
                onNodeWithText("Join").performClick()
                waitUntilExactlyOneExists(hasText(said))
                for (hidden in listOf("Join", "Try again")) onNodeWithText(hidden).assertDoesNotExist()
                for (word in listOf(code, "server words", "pay", "card")) onNode(hasText(word, substring = true, ignoreCase = true)).assertDoesNotExist()
                onNodeWithText("Close").assertExists()
            }
        }
        assertEquals(emptyList(), joined.toList())
    }

    @Test
    fun joiningThatDidNotFinishIsTriedAgainFromTheSamePage() {
        refused("JOIN_TRY_AGAIN", HttpStatusCode.Conflict)
        question(InviteLink.Organization("i1")) {
            waitUntilExactlyOneExists(hasText("Join Bakery"))
            onNodeWithText("Join").performClick()
            waitUntilExactlyOneExists(hasText("Joining didn't finish. Try again in a few minutes."))
            onNodeWithText("Join Bakery").assertExists()
            server.answers["POST /invitations/i1/accept"] = HttpStatusCode.OK to """{"spaceId":"s9"}"""
            onNodeWithText("Try again").performClick()
            waitUntil { joined.toList() == listOf("s9") }
        }
    }

    @Test
    fun aFailureCanBeTriedAgain() {
        server.answers["POST /space-invites/preview"] = HttpStatusCode.InternalServerError to """{"message":"Boom"}"""
        question(InviteLink.Space("q7")) {
            waitUntilExactlyOneExists(hasText("Try again"))
            preview()
            onNodeWithText("Try again").performClick()
            waitUntilExactlyOneExists(hasText("Join Market"))
        }
    }
}
