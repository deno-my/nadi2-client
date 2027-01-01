package com.nadi2.client.ui.organization

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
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
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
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

/** Settings, Organization, as an owner, an admin and a member see it. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class OrganizationUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val desktop = Nadi2FormFactor.DESKTOP
    private val phone = Nadi2FormFactor.TOUCH

    @Test
    fun theOwnerSeesEverything() = OrganizationHome("owner").section {
        waitFor("4 people, 1 invited")
        waitFor("1 shared connection")
        waitFor("1 shared login")
        waitFor("Notion and MCP servers")
        assertTrue(shows("Rename") && shows("New organization"))
        // Someone else is in it, and it is the only one.
        assertFalse(shows("Delete organization"))
        press("Members")
        waitFor("Daniel Tan")
        assertTrue(shows("$12.00") && shows("$30.00") && shows("No limit") && shows("mei@example.com") && shows("Allowed domains"))
    }

    @Test
    fun anAdminDoesNotRenameOrGiveRoles() {
        val fake = OrganizationHome("admin")
        fake.section {
            waitFor("1 shared login")
            assertFalse(shows("Rename"))
            press("Members")
            waitFor("Daniel Tan")
            onNodeWithContentDescription("More for Daniel Tan").performClick()
            waitFor("Remove from organization")
            assertFalse(shows("Make admin"))
        }
    }

    @Test
    fun aMemberSeesWhoIsInItAndNothingToChange() {
        val fake = OrganizationHome("member")
        for (form in listOf(desktop, phone)) fake.section(form) {
            waitFor("3 people")
            assertFalse(shows("Shared with everyone") || shows("Rename") || shows("Integrations"))
            press("Members")
            waitFor("Daniel Tan")
            assertTrue(shows("example.com"))
            for (hidden in listOf("Invite people", "Invite", "Used this month", "Edit", "More for Daniel Tan", "mei@example.com")) assertFalse(shows(hidden), hidden)
        }
        // What owners and admins share is not even asked for.
        for (path in listOf("/organizations/o1/vault", "/organizations/o1/models", "/organizations/o1/apps", "/storage-usage")) assertFalse(path in fake.home.asked, path)
    }

    @Test
    fun aPartTheServerHasNoRouteForIsNotShown() {
        OrganizationHome("owner", without = setOf(ServerRoute.ORGANIZATION_VAULT, ServerRoute.ORGANIZATION_APPS, ServerRoute.ORGANIZATION_DOMAINS, ServerRoute.MEMBER_BUDGET, ServerRoute.CREATE_ORGANIZATION)).also {
            it.home.answer("/organizations/o1/models", """{"code":"NOT_FOUND","status":404,"message":"Not found"}""", 404)
        }.section {
            waitFor("4 people, 1 invited")
            for (hidden in listOf("Shared with everyone", "Integrations", "Rename", "New organization")) assertFalse(shows(hidden), hidden)
            press("Members")
            waitFor("Daniel Tan")
            assertFalse(shows("Allowed domains"))
            press("Daniel Tan")
            waitFor("Monthly budget")
            press("Monthly budget")
            assertFalse(shows("Save"), "a budget that cannot be saved is not asked for")
        }
        val none = setOf(
            ServerRoute.CREATE_ORGANIZATION, ServerRoute.ORGANIZATION_MEMBERS, ServerRoute.ORGANIZATION_VAULT, ServerRoute.ORGANIZATION_APPS, ServerRoute.STORAGE_USAGE,
        )
        for (form in listOf(desktop, phone)) OrganizationHome("owner", none).home.open(form, chat = null, shown = "Vault", destination = Destination.SETTINGS) {
            waitForIdle()
            assertFalse(shows("People and sharing") || shows("Cloud storage"))
        }
    }

    @Test
    fun aBudgetIsSetAndTakenAway() {
        val fake = OrganizationHome("admin")
        fake.section(phone) {
            press("Members")
            waitFor("$12.00 of $30.00 used")
            press("Daniel Tan")
            waitFor("Monthly budget")
            assertTrue(shows("1,200") && shows("3 with no known cost") && shows("$10.50"))
            press("Monthly budget")
            onNode(hasSetTextAction() and hasContentDescription("Monthly budget")).performTextReplacement("a lot")
            onNodeWithText("Save").performClick()
            waitFor("Enter an amount such as 30 or 30.50.")
            assertEquals(emptyList(), fake.home.sentTo("/organizations/o1/members/u2/budget"))
            onNode(hasSetTextAction() and hasContentDescription("Monthly budget")).performTextReplacement("45.5")
            onNodeWithText("Save").performClick()
            waitFor("$12.00 of $45.50 used")
            press("Monthly budget")
            onNode(hasSetTextAction() and hasContentDescription("Monthly budget")).performTextReplacement("")
            onNodeWithText("Save").performClick()
            waitFor("$12.00 used, no limit")
        }
        assertEquals(listOf("""{"budgetCents":4550}""", """{"budgetCents":null}"""), fake.home.sentTo("/organizations/o1/members/u2/budget"))
    }

    @Test
    fun invitationsThatFailedStayAndTheOthersGiveTheirLink() {
        val fake = OrganizationHome("owner")
        fake.section {
            press("Members")
            waitFor("Email addresses")
            onNode(hasSetTextAction() and hasContentDescription("Email addresses")).performTextInput("nobody")
            press("Invite")
            waitFor("Check the addresses. Up to 50 can be invited at once.")
            onNode(hasSetTextAction() and hasContentDescription("Email addresses")).performTextReplacement("bad@example.com, jo@example.com")
            press("Invite")
            waitFor("Could not invite bad@example.com")
            waitFor("jo@example.com")
            assertTrue(shows("Copy link"))
        }
        assertEquals(listOf("""{"emails":["bad@example.com","jo@example.com"]}"""), fake.home.sentTo("/organizations/o1/invitations"))
    }

    @Test
    fun aPhoneSaysNothingOfPlans() {
        for ((form, said) in listOf(desktop to "The Team plan is needed to invite people", phone to null)) OrganizationHome("owner").also {
            it.home.answer("/organizations/o1/invitations", """{"code":"TEAM_PLAN_REQUIRED","status":403,"message":"The Team plan is needed to invite people"}""", 403)
        }.section(form) {
            press("Members")
            if (form == phone) {
                waitFor("Invite people")
                press("Invite people")
            }
            waitFor("Email addresses")
            onNode(hasSetTextAction() and hasContentDescription("Email addresses")).performTextInput("jo@example.com")
            press("Invite")
            if (said != null) waitFor(said) else {
                waitForIdle()
                for (word in listOf("plan", "seat", "price")) assertEquals(0, onAllNodesWithText(word, substring = true, ignoreCase = true).fetchSemanticsNodes().size, word)
            }
        }
    }

    @Test
    fun someoneIsRemovedAfterAsking() {
        val fake = OrganizationHome("owner")
        fake.section {
            press("Members")
            waitFor("Daniel Tan")
            onNodeWithContentDescription("More for Daniel Tan").performClick()
            waitFor("Make admin")
            press("Remove from organization")
            waitFor("Remove Daniel Tan?")
            assertEquals(emptyList(), fake.home.sentTo("/organizations/o1/members/u2/remove"))
            press("Remove")
            waitGone("Remove Daniel Tan?")
        }
        assertEquals(1, fake.home.sentTo("/organizations/o1/members/u2/remove").size)
    }

    @Test
    fun aPasswordIsSentOnceAndStaysNowhere() {
        val fake = OrganizationHome("owner")
        fake.section {
            // The first Vault is the person's own, in the list of sections.
            waitFor("1 shared login")
            onAllNodesWithText("Vault").onLast().performClick()
            waitFor("Shared logins")
            press("Supplier shop")
            waitFor("Not signed in")
            press("Sign in")
            waitFor("What the page calls them")
            for ((label, words) in listOf("Username" to "bakery", "Password" to "hunter22", "Username field label" to "Email", "Password field label" to "Password", "Sign-in button label" to "Sign in", "Heading after sign-in" to "Orders"))
                onNode(hasSetTextAction() and hasContentDescription(label)).performScrollTo().performTextInput(words)
            assertFalse(shows("hunter22"), "the password is hidden while it is typed")
            onAllNodesWithText("Sign in").onLast().performScrollTo().performClick()
            waitFor("Signed in")
            assertFalse(shows("hunter22") || shows("bakery"))
            press("Sign in again")
            waitFor("What the page calls them")
            // Asked again, the form is empty.
            assertFalse(shows("bakery"))
        }
        val sent = fake.home.sentTo("/organizations/o1/vault/l1/sign-in").single()
        assertTrue("hunter22" in sent)
        assertEquals(1, fake.home.posted.count { "hunter22" in it.second })
    }

    @Test
    fun whichBotsUseALoginIsSavedAtOnceUnlessItChangedElsewhere() {
        val fake = OrganizationHome("admin")
        fake.section {
            waitFor("1 shared login")
            onAllNodesWithText("Vault").onLast().performClick()
            waitFor("Supplier shop")
            press("Supplier shop")
            waitFor("Bots that can use it")
            onAllNodes(isToggleable()).onLast().performScrollTo().performClick()
            waitUntil(timeoutMillis = 10_000) { fake.home.sentTo("/organizations/o1/vault/l1/bots").isNotEmpty() }
            assertEquals("""{"botIds":["a","b"],"expectedBotIds":["a"]}""", fake.home.sentTo("/organizations/o1/vault/l1/bots").single())
            waitForIdle()
            fake.home.answer("/organizations/o1/vault/l1/bots", """{"code":"CONFLICT","status":409,"message":"Changed"}""", 409)
            onAllNodes(isToggleable()).onLast().performClick()
            waitFor("This was changed elsewhere. Here is how it is now.")
        }
    }
}
