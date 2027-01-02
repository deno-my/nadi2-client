package com.nadi2.client.ui.organization

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.util.concurrent.CopyOnWriteArrayList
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

/** The members of an organization whose plan decides about extra ones, by who looks, how it is billed and on what device. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ExtraMembersUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val desktop = Nadi2FormFactor.DESKTOP
    private val phone = Nadi2FormFactor.TOUCH

    /** The server's answers, as its contract has them. */
    private inner class Plan(private val role: String = "owner", private val reason: String? = null, private val store: String? = null, private val name: String = "Pro", private val enabled: Boolean = true) {
        val fake = OrganizationHome(role)
        var extra = 2
        val accepting = CopyOnWriteArrayList<String?>()

        init {
            fake.home.answers.remove(MEMBERS)
            fake.home.answersTo[MEMBERS] = { asked ->
                accepting += asked["accepting"]
                200 to people(asked["accepting"]?.toInt() ?: 1)
            }
            fake.home.answer("/organizations/o1/invitations", """{"failed":[],"manual":[]}""")
            fake.home.answer("$MEMBERS/u3/remove", OrganizationHome.OK)
        }

        private fun people(accepting: Int): String {
            val paid = enabled && reason == null && role != "member"
            fun cost(kind: String) = if (enabled && role == "owner") ""","costKind":"${if (paid || kind == "included") kind else "free"}"""" else ""
            val sees = role != "member"
            fun usage(budget: String) = if (sees) ""","monthlyUsage":{"editable":true,"settledUsd":12.0,"budgetCents":$budget}""" else ""
            val changes = if (sees) ""","manageable":true,"roleChangeable":${role == "owner"}""" else ""
            val members = listOfNotNull(
                """{"userId":"u1","name":"Aina","email":"aina@example.test","role":"owner"${cost("included")}${usage("null")}}""",
                """{"userId":"u2","name":"Ben","email":"ben@example.test","role":"admin"$changes${cost("paid")}${usage("3000")}}""",
                """{"userId":"u3","name":"Chen","email":"chen@example.test","role":"member"$changes${cost("paid")}${usage("2000")}}""".takeIf { extra > 1 },
                """{"userId":"u4","name":"Devi","email":"devi@example.test","role":"member","guest":true,"manageable":true${cost("free")}${usage("500")}}""".takeIf { sees },
            )
            val invited = if (sees) """{"id":"i1","email":"eka@example.test","url":"https://example.test/join/1","expiresAt":"2027-01-09T02:00:00.000Z"${if (paid && role == "owner") ""","costKind":"after_joining"""" else ""}}""" else ""
            val billing = if (paid && role == "owner") """{"count":$extra,"priceCents":500,"currency":"usd","monthlyTotalCents":${extra * 500},"ifAccepted":{"invitations":$accepting,"count":${extra + accepting},"monthlyTotalCents":${(extra + accepting) * 500}}}""" else "null"
            val blocked = if (!sees) "not_owner" else reason
            val said = if (!enabled) """{"enabled":false,"canManage":false,"blockedReason":null,"store":null,"planName":null,"billing":null}"""
            else """{"enabled":true,"canManage":$paid,"blockedReason":${blocked?.let { "\"$it\"" }},"store":${store?.let { "\"$it\"" }},"planName":"$name","billing":$billing}"""
            return """{"members":[${members.joinToString(",")}],"invitations":[$invited],"canManage":$sees,"allowedDomains":["example.test"],"extraMembers":$said}"""
        }

        fun members(form: Nadi2FormFactor = desktop, test: ComposeUiTest.() -> Unit) = fake.section(form) {
            press("Members")
            waitFor("Ben")
            test()
        }

        val invited get() = fake.home.sentTo("/organizations/o1/invitations")
    }

    private fun ComposeUiTest.address() = onNode(hasSetTextAction() and hasContentDescription("Email addresses"))

    private fun ComposeUiTest.count(text: String, part: Boolean = false) = onAllNodesWithText(text, substring = part).fetchSemanticsNodes().size

    private fun ComposeUiTest.none(vararg words: String) = words.forEach { assertEquals(0, count(it, part = true), it) }

    private val costs = arrayOf("a month", "after joining", "Monthly cost", "Included", "Free", "extra member")

    @Test
    fun theOwnerSeesWhatEveryoneCosts() = Plan().members {
        waitFor("$5 a month for each extra member, charged when they join. Guests are free.")
        for (said in listOf("2 extra members", "On the same bill as your Pro plan", "$10.00 a month", "Monthly cost", "Included", "Free", "$5.00 after joining")) assertTrue(shows(said), said)
        assertEquals(3, count("$5.00"), "two who are paid for, and the budget of the guest")
        address().assertIsEnabled()
        assertEquals(1, count("Invite"))
    }

    @Test
    fun anAdminManagesWithoutAnyAmount() {
        val plan = Plan(role = "admin")
        plan.members {
            none(*costs)
            address().assertIsEnabled().performTextReplacement("farah@example.test")
            press("Invite")
            waitFor("Invitations sent")
            onNodeWithContentDescription("More for Chen").performClick()
            press("Remove from organization")
            waitFor("Remove Chen?")
            none("Extra members after this", "next bill")
            press("Remove")
            waitGone("Remove Chen?")
        }
        assertEquals(listOf("""{"emails":["farah@example.test"]}"""), plan.invited)
        assertEquals(1, plan.fake.home.sentTo("$MEMBERS/u3/remove").size)
        assertTrue(plan.accepting.all { it == null }, "totals are not asked for, as there are none to show")
    }

    @Test
    fun aPlainMemberIsToldNothingOfIt() {
        for (form in listOf(desktop, phone)) Plan(role = "member").members(form) {
            none(*costs, "available", "See plans")
            assertFalse(shows("Invite") || shows("Email addresses") || shows("More for Chen") || shows("Invite people") || shows("eka@example.test"))
        }
    }

    @Test
    fun aPlanThatTakesNobodySaysWhyAndInvitesNobody() {
        for ((plan, said) in listOf(
            Plan(reason = "store_billed", store = "app_store") to "Extra members aren't available on plans billed by Apple.",
            Plan(reason = "store_billed", store = "google_play") to "Extra members aren't available on plans billed by Google.",
            Plan(reason = "plan_required", name = "Starter") to "Extra members are available on Pro and Max.",
            Plan(reason = "plan_required", name = "Standard") to "Extra members are available on Pro and Max.",
            Plan(role = "admin", reason = "store_billed", store = "app_store") to "Extra members aren't available on plans billed by Apple.",
        )) plan.members {
            waitFor(said)
            onNodeWithContentDescription("Email addresses").assertIsNotEnabled()
            onNodeWithText("Invite").assertExists()
            press("Invite")
            assertEquals(emptyList(), plan.invited)
            none("a month", "after joining", "extra members")
            // What a person has used stays there to see.
            onNodeWithContentDescription("More for Ben").performClick()
            waitFor("Budget and usage")
            assertFalse(shows("Remove from organization") || shows("Make admin") || shows("No longer an admin"))
        }
    }

    @Test
    fun onlyTheOwnerOfAStarterPlanIsLedToThePlans() {
        Plan(role = "admin", reason = "plan_required", name = "Starter").members {
            waitFor("Extra members are available on Pro and Max.")
            assertFalse(shows("See plans"))
        }
        Plan(reason = "store_billed", store = "app_store").members { assertFalse(shows("See plans")) }
        val starter = Plan(reason = "plan_required", name = "Starter")
        starter.fake.home.answer("/billing/plan", """{"access":true,"state":"none","canManage":true,"freePlan":true,"freePlanOffered":true,"subscriptionPrices":{"month":700,"year":7000}}""")
        starter.members {
            assertTrue(shows("Included") && shows("Free"))
            press("See plans")
            waitFor("Choose a plan")
        }
    }

    @Test
    fun switchedOffOrFromAnOlderServerItIsAsItWas() {
        for (plan in listOf(Plan(enabled = false).fake, OrganizationHome("owner"))) {
            plan.section {
                press("Members")
                waitFor("Email addresses")
                none(*costs)
                address().performTextReplacement("farah@example.test, kumar@example.test")
                press("Invite")
                // Sent at once, without a question about money.
                waitUntil(timeoutMillis = 10_000) { plan.home.sentTo("/organizations/o1/invitations").isNotEmpty() }
            }
            plan.section(phone) {
                press("Members")
                waitFor("Invite people")
                press("Invite people")
                waitFor("Email addresses")
            }
        }
    }

    @Test
    fun aPhoneOnlyShowsThem() {
        for (role in listOf("owner", "admin")) for ((reason, store) in listOf(null to null, "store_billed" to "app_store", "store_billed" to "google_play", "plan_required" to null)) Plan(role, reason, store).members(phone) {
            waitFor("$12.00 of $30.00 used")
            assertTrue(shows("eka@example.test") && shows("example.test"))
            none(*costs, "available", "See plans", "web", "Mac app")
            for (hidden in listOf("Invite people", "Invite", "Email addresses", "More for eka@example.test")) assertFalse(shows(hidden), hidden)
        }
    }

    @Test
    fun aPhoneStillSetsABudget() {
        for (role in listOf("owner", "admin")) Plan(role).members(phone) {
            // The domains say who can join, and are not changed here either.
            press("example.test")
            assertFalse(shows("Add"))
            // A budget is set as before.
            press("Ben")
            waitFor("Monthly budget")
            assertFalse(shows("Remove from organization") || shows("Admins can invite people, set budgets and change what is shared."))
            press("Monthly budget")
            waitFor("Save")
        }
    }

    @Test
    fun anInvitationSaysWhatTheBillBecomes() {
        for ((typed, title, after, total, send) in listOf(
            listOf("farah@example.test", "Invite 1 person?", "If they join, 3 extra members", "$15.00 a month", "Send invitation"),
            listOf("farah@example.test, kumar@example.test, FARAH@example.test", "Invite 2 people?", "If both join, 4 extra members", "$20.00 a month", "Send invitations"),
            listOf("farah@example.test, kumar@example.test, lim@example.test", "Invite 3 people?", "If all 3 join, 5 extra members", "$25.00 a month", "Send invitations"),
        )) {
            val plan = Plan()
            plan.members {
                address().performTextReplacement(typed)
                press("Invite")
                waitFor(title)
                for (said in listOf("You pay nothing until they join.", "Now, 2 extra members", after, total)) assertTrue(shows(said), said)
                assertTrue(shows("When someone joins, your card is charged for the rest of this billing month, then $5 each month. If the payment fails, they cannot join."))
                assertEquals(emptyList(), plan.invited, "nothing is sent before the answer")
                press(send)
                waitFor("Invitations sent")
                assertFalse(shows(title))
            }
            assertTrue(title.filter { it.isDigit() } in plan.accepting.filterNotNull())
            assertEquals(1, plan.invited.size)
        }
    }

    @Test
    fun anInvitationThatIsNotWantedSendsNothing() {
        val plan = Plan()
        plan.members {
            address().performTextReplacement("farah@example.test, nobody")
            press("Invite")
            waitFor("Check the addresses. Up to 50 can be invited at once.")
            assertFalse(shows("You pay nothing until they join."))
            address().performTextReplacement("farah@example.test")
            press("Invite")
            waitFor("Invite 1 person?")
            press("Cancel")
            waitGone("Invite 1 person?")
            assertTrue(shows("farah@example.test"), "what was typed stays")
        }
        assertEquals(emptyList(), plan.invited)
    }

    @Test
    fun removingSomeoneSaysWhatTheBillBecomes() {
        for ((extra, after) in listOf(2 to "1, $5.00 a month", 1 to "0, $0.00 a month")) {
            val plan = Plan().also { it.extra = extra }
            plan.members {
                onNodeWithContentDescription("More for Ben").performClick()
                press("Remove from organization")
                waitFor("Remove Ben?")
                assertTrue(shows("Extra members after this") && shows(after) && shows("The unused days come off your next bill."))
                plan.extra--
                press("Remove")
                waitGone("Remove Ben?")
                waitFor(if (extra == 2) "1 extra member" else "0 extra members")
            }
        }
        Plan().members {
            onNodeWithContentDescription("More for Devi").performClick()
            press("Remove from organization")
            waitFor("Remove Devi?")
            none("Extra members after this", "next bill")
        }
    }

    @Test
    fun aRefusalIsSaidInWordsAndThePageIsReadAgain() {
        for ((code, said) in listOf("TEAM_PLAN_REQUIRED" to "This plan can't take extra members now.", "MEMBERS_VIEW_ONLY" to "Members can't be changed on this device.")) {
            val plan = Plan()
            plan.fake.home.answer("/organizations/o1/invitations/i1/cancel", """{"defined":false,"code":"$code","status":403,"message":"server words"}""", 403)
            plan.members {
                val before = plan.accepting.size
                onNodeWithContentDescription("More for eka@example.test").performClick()
                press("Cancel invitation")
                waitFor(said)
                none(code, "server words")
                waitUntil(timeoutMillis = 10_000) { plan.accepting.size > before }
            }
        }
    }

    private companion object {
        const val MEMBERS = "/organizations/o1/members"
    }
}
