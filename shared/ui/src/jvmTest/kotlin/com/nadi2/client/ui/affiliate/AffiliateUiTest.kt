package com.nadi2.client.ui.affiliate

import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.organization.press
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

/** Settings, Affiliate, in the whole app on a made-up server. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class AffiliateUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun server(without: Set<ServerRoute> = emptySet(), affiliate: String = ""","affiliate":true""") = FakeHome(without).apply {
        answer("/me", """{"ticketBoardEnabled":false,"userId":"u","email":"aina@example.com","name":"Aina Rahman","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":true}""")
        answer("/billing/plan", """{"access":true,"state":"active","canManage":true$affiliate}""")
        answer("/organizations", """{"activeOrganizationId":"o1","organizations":[{"id":"o1","name":"Aina","defaultSpaceId":"home","spaceIds":["home"],"canManage":true,"role":"owner","memberCount":1}]}""")
        answer("/affiliate", overview())
        answer("/affiliate/referrals", """{"items":[{"id":"K7","name":"Mei L.","signedUpAt":"2026-12-28T04:00:00.000Z","plan":"pro"},{"id":"Q2","name":"Jo","signedUpAt":"2026-12-20T04:00:00.000Z","plan":null,"pastPlan":"refunded"}],"nextCursor":null}""")
        answersTo["/affiliate/earnings"] = { asked -> 200 to if (asked["cursor"] == null) earnings(1..4, "\"c2\"") else earnings(5..6, "null") }
        answer("/affiliate/payouts", """{"items":[{"id":"p1","number":"P-1001","createdAt":"2026-12-30T04:00:00.000Z","type":"bank","amountCents":2500,"bonusCents":0,"totalCents":2500,"status":"rejected","rejectReason":"The name did not match","bank":{"name":"Maybank","last4":"0042"}}],"nextCursor":null}""")
    }

    private fun overview(available: Int = 4_250, more: String = ""","cashOut":{"minimumCents":2500,"banks":[{"id":"maybank","name":"Maybank"},{"id":"duitnow","name":"DuitNow ID"}]}""", open: Boolean = true) =
        """{"code":"aina24","url":"https://nadi.example/?ref=aina24","availableCents":$available,"onHoldCents":1200,"open":$open,"terms":{"planRateBps":1500,"topupRateBps":250,"earningMonths":6},"holdDays":30,"credit":{"minimumCents":500,"bonusBps":1000}$more}"""

    private fun earnings(which: IntRange, next: String) = which.joinToString(",", """{"items":[""", """],"nextCursor":$next}""") {
        """{"id":"e$it","paidAt":"2026-12-28T04:00:00.000Z","person":{"id":"K7","name":"Person $it"},"kind":"plan","plan":"pro","interval":"month","status":"available","releasesAt":null,"paymentCents":2000,"amountCents":${it}00,"unusedCents":${it}00,"payouts":[]}"""
    }

    private fun FakeHome.page(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) = open(form, chat = null, shown = "Affiliate", destination = Destination.SETTINGS) {
        press("Affiliate")
        test()
    }

    private fun ComposeUiTest.type(field: String, text: String) = onNode(hasSetTextAction() and hasContentDescription(field)).run {
        runCatching { performScrollTo() }
        performTextReplacement(text)
        waitForIdle()
    }

    private fun ComposeUiTest.enabled(text: String) = runCatching { onAllNodesWithText(text).onLast().fetchSemanticsNode() }.getOrNull()?.let { isEnabled().matches(it) } == true

    @Test
    fun nothingOfItShowsUnlessTheServerAndThePlanHaveIt() {
        val older = server(without = setOf(ServerRoute.AFFILIATE))
        val off = server(affiliate = ""","affiliate":false""")
        val silent = server(affiliate = "")
        for (form in Nadi2FormFactor.entries) for (fake in listOf(older, off, silent)) {
            fake.open(form, chat = null, shown = "General", destination = Destination.SETTINGS) {
                waitUntil { "/billing/plan" in fake.asked }
                waitForIdle()
                assertFalse(shows("Affiliate"))
                assertFalse(shows("Invite a friend") || shows("Invite friends"))
            }
            assertFalse(fake.asked.any { it.startsWith("/affiliate") })
        }
    }

    @Test
    fun thereIsNoPageUntilItIsKnownWhoseItIs() {
        val fake = server()
        val me = fake.answers.getValue("/me")
        fake.answers["/me"] = { 503 to "" }
        fake.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "General", destination = Destination.SETTINGS) {
            waitUntil(timeoutMillis = 10_000) { "/billing/plan" in fake.asked }
            waitForIdle()
            assertFalse(shows("Affiliate"))
            fake.answers["/me"] = me
            waitFor("Affiliate")
        }
    }

    @Test
    fun aComputerShowsTheLinkTheBalanceAndThreeTables() = server().page(Nadi2FormFactor.DESKTOP) {
        waitFor("Earn 15% of plan payments and 2.5% of credit top-ups for 6 months, from each person you invite.")
        waitFor("$42.50")
        for (text in listOf("Copy link", "Customize", "Each earning is on hold for 30 days.", "Get 10% extra when you convert to credit.", "Your referrals", "Earnings", "Cashouts", "Mei L. #K7", "Starter Refunded", "Maybank, ends 0042", "The name did not match")) waitFor(text)
        // Only the earnings go on.
        assertTrue(shows("Show all: Earnings"))
        assertFalse(shows("Show all: Your referrals") || shows("Show all: Cashouts"))
        press("Show all")
        waitFor("What you earned each time they paid.")
        press("Show more")
        waitFor("Person 6 #K7")
        assertFalse(shows("Show more"))
    }

    @Test
    fun aPhoneHasRowsThatOpenTheLists() = server().page(Nadi2FormFactor.TOUCH) {
        waitFor("$42.50")
        // The whole of two lists was read, and the third goes on, so it has no number.
        waitFor("2")
        waitFor("1")
        assertFalse(shows("4"))
        press("Earnings", last = true)
        waitFor("Person 4")
        press("Show more")
        waitFor("Person 6")
    }

    @Test
    fun cashingOutSendsTheAccountOnceAndReadsAllAgain() {
        for (form in Nadi2FormFactor.entries) {
            val fake = server()
            var lost = true
            fake.answers["/affiliate/cash-out"] = {
                if (lost) 502 to "" else 200 to """{"id":"p2","number":"P-1002","createdAt":"2026-12-30T04:00:00.000Z","type":"bank","amountCents":2550,"bonusCents":0,"totalCents":2550,"status":"processing"}"""
            }
            fake.page(form) {
                waitFor("$42.50")
                press("Cash out")
                waitFor("Send to")
                assertFalse(enabled("Cash out"))
                type("Amount", "25.5")
                press("Choose your bank")
                waitFor("DuitNow ID")
                // It says what to do in the field, and is no choice in the menu.
                assertEquals(1, onAllNodesWithText("Choose your bank").fetchSemanticsNodes().size)
                press("Maybank", last = true)
                type("Account name", "Aina Rahman")
                type("Account number", "0012345678")
                press("Cash out", last = true)
                waitFor("We couldn’t confirm this went through. Try again: it is never sent twice.")
                lost = false
                fake.answer("/affiliate", overview(available = 1_700))
                press("Try again", last = true)
                waitFor("Cash out requested.")
                waitFor("$17.00")
                waitFor("You need $25 available to cash out. Get 10% extra when you convert to credit.")
                assertFalse(enabled("Cash out"))
            }
            val sent = fake.sentTo("/affiliate/cash-out")
            // In the organization whose page it was, whatever Space shows.
            assertEquals(setOf("home"), fake.askedIn("/affiliate/cash-out").toSet())
            assertEquals(2, sent.size)
            assertEquals(1, sent.distinct().size)
            assertTrue(""""bank":{"bankId":"maybank","accountName":"Aina Rahman","accountNumber":"0012345678"}""" in sent[0], sent[0])
        }
    }

    /** Fills in a cash out whose answer gets lost, and closes it. */
    private fun ComposeUiTest.loseACashOut() {
        press("Affiliate")
        waitFor("$42.50")
        press("Cash out")
        press("Choose your bank")
        press("Maybank", last = true)
        type("Account name", "Aina Rahman")
        type("Account number", "0012345678")
        press("Cash out", last = true)
        waitFor("We couldn’t confirm this went through. Try again: it is never sent twice.")
        press("Cancel")
        waitFor("Your last cash out isn’t confirmed yet. Open Cash out to try again: it is never sent twice.")
    }

    private fun ComposeUiTest.tryAgain() {
        waitFor("Affiliate")
        press("Affiliate")
        waitFor("Your last cash out isn’t confirmed yet. Open Cash out to try again: it is never sent twice.")
        press("Cash out")
        press("Try again", last = true)
        waitFor("Cash out requested.")
    }

    private fun lossy() = server().apply {
        answers["/affiliate/cash-out"] = {
            if (sentTo("/affiliate/cash-out").size < 2) 502 to "" else 200 to """{"id":"p2","number":"P-1002","createdAt":"2026-12-30T04:00:00.000Z","type":"bank","amountCents":4250,"bonusCents":0,"totalCents":4250,"status":"processing"}"""
        }
    }

    private fun FakeHome.sentOnce() {
        assertEquals(2, sentTo("/affiliate/cash-out").size)
        assertEquals(1, sentTo("/affiliate/cash-out").distinct().size)
        assertEquals(setOf("home"), askedIn("/affiliate/cash-out").toSet())
    }

    @Test
    fun aLookIntoAnotherOrganizationDoesNotSendACashOutTwice() {
        val fake = lossy()
        fun organization(id: String, name: String, space: String) = """{"id":"$id","name":"$name","defaultSpaceId":"$space","spaceIds":["$space"],"canManage":true,"role":"owner","memberCount":1}"""
        fake.answer("/organizations", """{"activeOrganizationId":"o1","organizations":[${organization("o1", "Kopi Utara", "home")},${organization("o2", "Bakery", "other")}]}""")
        fake.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Affiliate", destination = Destination.SETTINGS) {
            loseACashOut()
            for (name in listOf("Bakery", "Kopi Utara")) {
                onNodeWithContentDescription("Aina Rahman").performClick()
                waitFor(name)
                press(name, last = true)
                waitGone("Sign out")
                waitFor("Writer")
            }
            onNodeWithContentDescription("Settings").performClick()
            tryAgain()
        }
        fake.sentOnce()
    }

    @Test
    fun aNewTokenDoesNotSendACashOutTwice() {
        val fake = lossy()
        fake.openApp {
            onNodeWithContentDescription("Settings").performClick()
            waitFor("Affiliate")
            loseACashOut()
            runBlocking { fake.session.onPasswordChanged("t2") }
            // Settings opens again by itself, on its first page.
            waitGone("Cashouts")
            tryAgain()
        }
        fake.sentOnce()
    }

    @Test
    fun convertingShowsWhatComesOfItAndARefusal() {
        for (form in Nadi2FormFactor.entries) server().apply { answer("/affiliate/convert", """{"code":"AFFILIATE_BALANCE_TOO_LOW","status":409,"message":"Too low"}""", 409) }.page(form) {
            waitFor("$42.50")
            press("Convert to credit")
            waitFor("$46.75")
            type("Amount", "4")
            waitFor("The minimum is $5.")
            assertFalse(enabled("Convert"))
            type("Amount", "10")
            waitFor("+$1.00")
            waitFor("$11.00")
            press("Convert", last = true)
            waitFor("Your available balance is lower than this amount.")
        }
    }

    @Test
    fun withoutCashOutNothingOffersIt() {
        for (form in Nadi2FormFactor.entries) server().apply { answer("/affiliate", overview(available = 300, more = "")) }.page(form) {
            waitFor("$3.00")
            waitFor("You need $5 available to convert to credit.")
            assertFalse(shows("Cash out"))
            assertFalse(enabled("Convert to credit"))
        }
    }

    @Test
    fun aBalanceBelowZeroAndAClosedProgramAreExplained() {
        for (form in Nadi2FormFactor.entries) server().apply { answer("/affiliate", overview(available = -500, open = false)) }.page(form) {
            waitFor("−$5.00")
            waitFor("A payment you had already used was refunded. New earnings pay this back first.")
            waitFor("The affiliate program is closed to new referrals.")
            assertFalse(shows("Customize"))
            assertFalse(enabled("Convert to credit") || enabled("Cash out"))
        }
    }

    @Test
    fun theCodeIsChangedAndTheirsIsAdded() {
        for (form in Nadi2FormFactor.entries) {
            val fake = server()
            val canAdd = overview(more = ""","addCodeUntil":"2027-02-01T04:00:00.000Z"""")
            fake.answer("/affiliate", canAdd)
            fake.answer("/affiliate/code", """{"code":"AFFILIATE_CODE_TAKEN","status":409,"message":"Taken"}""", 409)
            fake.answer("/billing/referral/claim", """{"ok":true}""")
            fake.page(form) {
                waitFor("Customize")
                press("Customize")
                waitFor("Use 4 to 20 letters or numbers. You can change it once every 30 days. Your old code keeps working.")
                type("Code", "Farid20")
                press("Save")
                waitFor("That code is taken. Try another.")
                fake.answer("/affiliate/code", canAdd.replace("aina24", "farid20"))
                press("Save")
                waitGone("Customize your code")
                waitFor("They can also enter the code farid20 when they sign up in the app.")
                type("Their code", "MEI2024")
                fake.answer("/affiliate", overview())
                press("Add code")
                waitFor("Code added.")
                assertFalse(shows("Their code"))
            }
            assertEquals(listOf("""{"code":"farid20"}""", """{"code":"farid20"}"""), fake.sentTo("/affiliate/code"))
            assertEquals(listOf("""{"code":"mei2024"}"""), fake.sentTo("/billing/referral/claim"))
        }
    }

    @Test
    fun whatCouldNotBeReadIsAskedForAgain() {
        for (form in Nadi2FormFactor.entries) {
            val fake = server()
            fake.answer("/affiliate", """{"code":"INTERNAL","status":500,"message":"Boom"}""", 500)
            fake.page(form) {
                waitFor("Couldn’t load your affiliate page.")
                fake.answer("/affiliate", overview())
                press("Try again")
                waitFor("$42.50")
            }
        }
    }
}
