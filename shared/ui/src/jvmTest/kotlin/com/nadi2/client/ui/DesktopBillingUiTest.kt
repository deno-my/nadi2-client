package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.billing.CreditPage
import com.nadi2.client.data.billing.CreditRow
import com.nadi2.client.data.billing.ModelUsage
import com.nadi2.client.data.billing.Usage
import com.nadi2.client.data.billing.UsagePoint
import com.nadi2.client.data.billing.UsageTotals
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.onboarding.AllowanceUsage
import com.nadi2.client.data.onboarding.Allowances
import com.nadi2.client.data.onboarding.ComputerPricing
import com.nadi2.client.data.onboarding.ComputerRate
import com.nadi2.client.data.onboarding.DatedCredit
import com.nadi2.client.data.onboarding.PlanPrices
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.ui.OnboardingViewModelTest.FakeApi
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Billing and Usage as a computer shows them, and what a phone's Billing leaves out. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class DesktopBillingUiTest {
    /** In the middle of the day where the test runs, so it is that day in every time zone. */
    private val ends = LocalDateTime(2027, 1, 16, 12, 0).toInstant(TimeZone.currentSystemDefault())
    private val plan = PlanStatus(
        true, "active", canManage = true, subscriptionPrices = PlanPrices(500, 5000), interval = "month", subscriptionStore = "web", hasCustomer = true,
        currentPeriodEndsAt = ends, monthlyCredit = DatedCredit(3.4, ends), purchasedCreditUsd = 15.0, processingFeeBps = 550, storePurchasesEnabled = true,
    )
    private val billing = FakeBilling(plan)
    private val opened = mutableListOf<String>()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    /** Dates are written day first, whatever the computer that runs the tests is set to. */
    private fun page(plan: PlanStatus, formFactor: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, sale: PlanSale = PlanSale.Browser, balance: Double = 18.4, size: DpSize = DpSize(900.dp, 768.dp), fontScale: Float = 1f, test: ComposeUiTest.() -> Unit) = withSystemDates("en-MY") {
        runComposeUiTest {
            val model = BillingViewModel(FakeApi(Nadi2Result.Success(plan), plan), billing, { Nadi2Result.Success(balance) }, { ServerRoute.entries.toSet() }, sale, { opened += it }, { null }, CoroutineScope(Dispatchers.Unconfined), signedInAs = {})
            model.open()
            setContent {
                val state by model.state.collectAsState()
                Nadi2Theme(darkTheme = false, formFactor = formFactor) {
                    FixedDates {
                        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                            Box(Modifier.requiredSize(size)) { Column(Modifier.verticalScroll(rememberScrollState())) { BillingPageContent(model, state, {}) } }
                        }
                    }
                }
            }
            test()
        }
    }

    @Test
    fun addsAnAmountOfCreditInTheBrowser() = page(plan) {
        for (text in listOf("$5 / month", "Renews on", "Credit left", "$18.40", "$3.40", "Refills 16 Jan, does not carry over", "$15.00", "Never expires", "Top-up, $20.00 credit")) onNodeWithText(text, substring = true).assertExists()
        onNodeWithText("Add credit").performClick()
        onNodeWithText("$21.10").assertExists()
        onNodeWithText("Other").performClick()
        onNodeWithText("Continue to checkout").assertIsNotEnabled()
        onNodeWithContentDescription("Amount, $10 to $100").performTextInput("37")
        onNodeWithText("$39.04").assertExists()
        onNodeWithText("Continue to checkout").performClick()
        assertEquals("add 37", billing.done.last())
        assertEquals(listOf("https://pay.example.test/credit"), opened)
    }

    @Test
    fun aComputerOffersToRedeemACode() = page(plan) {
        onNodeWithText("Redeem a code").performScrollTo().performClick()
        onNodeWithText("Redeem a code").assertDoesNotExist()
    }

    @Test
    fun aPhoneNeverOffersToRedeemACode() = page(plan, Nadi2FormFactor.TOUCH) {
        onNodeWithText("Never expires").assertExists()
        onNodeWithText("Redeem a code").assertDoesNotExist()
    }

    private val ended = plan.copy(access = false, state = "canceled", lapsed = true, monthlyCredit = null)
    private val waits = "You can use this credit once you subscribe."

    @Test
    fun theTappedPackShowsThatItIsBeingBought() {
        val sheet = CompletableDeferred<Unit>()
        page(plan, Nadi2FormFactor.TOUCH, PlanSale.Store(OnboardingViewModelTest.FakeStore().also { it.sheet = sheet })) {
            onNodeWithText("Add credit").performScrollTo().performClick()
            waitForIdle()
            // The spinner turns for as long as it shows, so the clock is moved by hand.
            mainClock.autoAdvance = false
            onNodeWithText("$20 Credit").performClick()
            mainClock.advanceTimeByFrame()
            val buying = "Purchase in progress"
            onNodeWithText("$20 Credit").assert(hasContentDescription(buying)).assertIsNotEnabled()
            onNodeWithText("RM 99.90").assertDoesNotExist()
            onNodeWithText("RM 24.90").assertIsNotEnabled()
            onAllNodesWithContentDescription(buying).assertCountEquals(1)
            sheet.complete(Unit)
            mainClock.advanceTimeByFrame()
            onNodeWithText("RM 99.90").assertIsEnabled()
            onNodeWithContentDescription(buying).assertDoesNotExist()
        }
    }

    @Test
    fun anIphoneAddsCreditWhateverThePlan() {
        for (each in listOf(plan, plan.copy(state = "trialing"), plan.copy(state = "none", freePlan = true, interval = null, monthlyCredit = null), ended)) {
            page(each, Nadi2FormFactor.TOUCH, PlanSale.Store(OnboardingViewModelTest.FakeStore())) {
                onNodeWithText("Add credit").performScrollTo().performClick()
                waitForIdle()
                onNodeWithText("$20 Credit").assertExists()
                // Without a plan it says first that the credit waits for one.
                if (each.access) onNodeWithText(waits).assertDoesNotExist() else onNodeWithText(waits).assertExists()
            }
        }
    }

    @Test
    fun onlyWhoManagesBillingAndOnlyAnIphoneIsOfferedCredit() {
        page(plan.copy(canManage = false), Nadi2FormFactor.TOUCH, PlanSale.Store(OnboardingViewModelTest.FakeStore())) { onNodeWithText("Add credit").assertDoesNotExist() }
        // Android sells nothing yet.
        page(plan, Nadi2FormFactor.TOUCH, PlanSale.None) { onNodeWithText("Add credit").assertDoesNotExist() }
    }

    @Test
    fun withoutPacksFromTheStoreTheyCanBeAskedForAgain() = page(plan, Nadi2FormFactor.TOUCH, PlanSale.Store(OnboardingViewModelTest.FakeStore(packs = emptyList()))) {
        onNodeWithText("Add credit").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Try again").assertExists()
    }

    @Test
    fun anEndedPlanIsBoughtAgainWithOnePress() = page(plan.copy(access = false, state = "canceled", lapsed = true, monthlyCredit = null)) {
        onNodeWithText("You have $18.40 credit. It never expires. Resubscribe to use it.").assertExists()
        onNodeWithText("Yearly, $50 / year").assertExists()
        onNodeWithText("Resubscribe, $5 / month").performClick()
        assertEquals(1, opened.size)
    }

    @Test
    fun saysWhyThePlanCannotBeSwitched() = page(plan.copy(cancelAtPeriodEnd = true)) {
        onNodeWithText("Switch to yearly").performClick()
        onNodeWithText("Can’t switch right now").assertExists()
        onNodeWithText("Resume it first, then switch.", substring = true).assertExists()
        onNodeWithText("Close").performClick()
        onNodeWithText("Can’t switch right now").assertDoesNotExist()
    }

    @Test
    fun switchesAndCancelsWithWhatItMeans() = page(plan) {
        onNodeWithText("Switch to yearly").performClick()
        for (text in listOf("$50.00", "−$2.90", "$47.10")) onNodeWithText(text).assertExists()
        onNodeWithText("Cancel").performClick()
        onNodeWithText("Cancel subscription").performClick()
        onNodeWithText("Monthly credit ($3.40) expires on", substring = true).assertExists()
        onNodeWithContentDescription("Why are you leaving? (optional)").performClick()
        onNodeWithText("Too expensive").performClick()
        onNodeWithText("Cancel").performClick()
        assertEquals("cancel too_expensive", billing.done.last { !it.startsWith("credit") })
    }

    @Test
    fun aPlanThatEndedSaysWhatIsLeft() = page(plan.copy(access = false, state = "canceled", endedAt = ends, currentPeriodEndsAt = null, monthlyCredit = null)) {
        for (text in listOf("Ended", "Your bots are paused.", "Resubscribe to use it.", "Resubscribe to add credit.")) onNodeWithText(text, substring = true).assertExists()
        // It shows, but the browser sells credit only with a plan that runs.
        onNodeWithText("Add credit").assertIsNotEnabled()
        onNodeWithText("Resubscribe, $5 / month").assertExists()
    }

    private val soon = LocalDateTime(2026, 12, 31, 12, 0).toInstant(TimeZone.currentSystemDefault())
    private val allSources = plan.copy(bonusCredit = DatedCredit(0.99, soon), allowances = Allowances(computer = AllowanceUsage(1.1, 2.0), endsAt = ends))
    private val topToBottom = "Credit is used from top to bottom."

    /** The rows are read as one item each, from top to bottom in this order. */
    private fun ComposeUiTest.assertRows(vararg rows: List<String>) {
        val tops = rows.map { row -> onNode(row.map { hasText(it) }.reduce { all, each -> all and each }).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops)
        assertEquals(tops.size, tops.distinct().size, "$tops")
    }

    @Test
    fun allCreditSharesACardInTheOrderItIsSpentUnderTheAllowance() {
        for (formFactor in Nadi2FormFactor.entries) {
            page(allSources, formFactor, balance = 19.39) {
                assertRows(
                    listOf("Allowance", "Used first"), listOf("Computers", "$1.10 of $2.00 left"), listOf("Refills on 16 Jan."),
                    // The total leaves the allowance out.
                    listOf("Credit left", "$19.39"),
                    listOf("Bonus", "Expires 31 Dec", "$0.99"), listOf("Monthly", "Refills 16 Jan, does not carry over", "$3.40"), listOf("Purchased", "Never expires", "$15.00"),
                    listOf(topToBottom),
                )
                onNodeWithText("Live voice").assertDoesNotExist()
            }
            // The other way round, when the monthly credit is the first to go.
            page(allSources.copy(monthlyCredit = DatedCredit(3.4, soon), bonusCredit = DatedCredit(0.99, ends)), formFactor, balance = 19.39) {
                assertRows(listOf("Credit left", "$19.39"), listOf("Monthly", "$3.40"), listOf("Bonus", "$0.99"), listOf("Purchased", "$15.00"))
            }
        }
    }

    @Test
    fun aSourceThatIsMissingHasNoRowAndOneAloneHasNoOrder() {
        page(plan.copy(monthlyCredit = null), balance = 15.0) {
            for (text in listOf("Allowance", "Used first", "Bonus", "Monthly", topToBottom)) onNodeWithText(text).assertDoesNotExist()
            assertRows(listOf("Credit left", "$15.00"), listOf("Purchased", "$15.00"))
        }
        // The allowance is in its own card, so it does not make an order.
        page(allSources.copy(monthlyCredit = null, bonusCredit = null), balance = 15.0) {
            onNodeWithText("Allowance").assertExists()
            onNodeWithText(topToBottom).assertDoesNotExist()
        }
    }

    @Test
    fun monthlyCreditUsedUpStaysAndOneThatDoesNotRefillSaysWhenItExpires() {
        page(plan.copy(monthlyCredit = DatedCredit(0.0, ends)), balance = 15.0) { assertRows(listOf("Monthly", "Refills 16 Jan, does not carry over", "$0.00"), listOf("Purchased", "$15.00")) }
        for (ending in listOf(plan.copy(cancelAtPeriodEnd = true), plan.copy(access = false, state = "canceled", lapsed = true))) {
            page(ending) { assertRows(listOf("Monthly", "Expires 16 Jan", "$3.40"), listOf("Purchased", "$15.00")) }
        }
    }

    @Test
    fun lowCreditIsSaidUnderTheTotal() = page(
        plan.copy(purchasedCreditUsd = 0.12, monthlyCredit = null, computerPricing = ComputerPricing(sizes = mapOf("s" to ComputerRate(200_000, 200_000)))), balance = 0.12,
    ) {
        assertRows(listOf("Credit left", "$0.12"), listOf("Low credit. A computer needs $0.20 to start."), listOf("Purchased", "$0.12"))
    }

    @Test
    fun onANarrowPhoneWithLargeTextNothingIsCutOff() = page(allSources, Nadi2FormFactor.TOUCH, PlanSale.Store(OnboardingViewModelTest.FakeStore()), balance = 19.39, size = DpSize(320.dp, 768.dp), fontScale = 2f) {
        val left = onNodeWithText("Credit left").fetchSemanticsNode().boundsInRoot
        val add = onNodeWithText("Add credit").fetchSemanticsNode().boundsInRoot
        assertTrue(add.top >= left.bottom, "Add credit goes under the total: $left, $add")
        for (text in listOf("Used first", "Computers", "Credit left", "Add credit", "Bonus", "Monthly", "Purchased", topToBottom)) {
            for (each in textLayouts(text)) {
                val cut = each.didOverflowHeight || (0..<each.lineCount).any { each.isLineEllipsized(it) || each.getLineRight(it) - each.getLineLeft(it) > each.size.width + 1 }
                assertTrue(!cut, "${each.layoutInput.text} is cut off")
            }
        }
        // Amounts stay on one line.
        for (text in listOf("Credit left", "Bonus", "Monthly", "Purchased")) for (each in textLayouts(text)) if (each.layoutInput.text.startsWith("$")) assertEquals(1, each.lineCount, "${each.layoutInput.text}")
    }

    private fun ComposeUiTest.textLayouts(text: String): List<TextLayoutResult> = onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().flatMap { it.parent?.children ?: listOf(it) }
        .flatMap { node -> mutableListOf<TextLayoutResult>().also { found -> node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(found) } }

    @Test
    fun aPlanBoughtOnTheWebSaysSoInAnIphoneThatSellsItsOwn() = page(plan, Nadi2FormFactor.TOUCH, PlanSale.Store(OnboardingViewModelTest.FakeStore())) {
        assertRows(listOf("Nadi Bot Subscription", "Monthly, renews 16 Jan 2027", "Active"), listOf("Billed by", "Subscribed on web"))
        onNodeWithText("This plan was bought outside the App Store", substring = true).assertExists()
    }

    @Test
    fun aPhoneSaysThePlanInOneRow() {
        fun row(plan: PlanStatus, vararg texts: String) = page(plan, Nadi2FormFactor.TOUCH) { assertRows(listOf("Nadi Bot Subscription", *texts)) }
        row(plan, "Monthly, renews 16 Jan 2027", "Active")
        row(plan.copy(interval = "year"), "Yearly, renews 16 Jan 2027", "Active")
        row(plan.copy(cancelAtPeriodEnd = true), "Monthly", "Cancels on 16 Jan 2027")
        row(plan.copy(access = false, state = "past_due"), "Monthly", "Payment failed, retrying")
        row(plan.copy(access = false, state = "canceled", lapsed = true, endedAt = ends), "Your bots are paused.", "Ended 16 Jan 2027")
        row(plan.copy(state = "none", freePlan = true, interval = null), "Free")
        row(plan.copy(state = "none", complimentary = true, interval = null), "Complimentary")
        row(plan.copy(state = "trialing", trialEndsAt = Clock.System.now() + 4.days + 12.hours), "Trial, 5 days left")
    }

    @Test
    fun aTrialSaysHowManyDaysAreLeft() = page(plan.copy(state = "trialing", trialEndsAt = Clock.System.now() + 4.days + 12.hours)) {
        onNodeWithText("Trial, 5 days left").assertExists()
        onNodeWithText("First charge on", substring = true).assertExists()
    }

    @Test
    fun onAPhoneATrialPaidOnTheWebSaysTheWebsPrice() = page(plan.copy(state = "trialing", trialEndsAt = ends), Nadi2FormFactor.TOUCH) {
        onNodeWithText("Monthly, first charge $5 on 16 Jan 2027").assertExists()
    }

    @Test
    fun aTrialFromTheStoreSaysOnlyItsDayAsTheStoreHasItsOwnPrice() = page(plan.copy(state = "trialing", trialEndsAt = ends, subscriptionStore = "app_store"), Nadi2FormFactor.TOUCH) {
        onNodeWithText("Monthly, first charge on 16 Jan 2027").assertExists()
        onNodeWithText("$5", substring = true).assertDoesNotExist()
    }

    @Test
    fun usageListsTheModelsAndTheCreditItsCalls() = runComposeUiTest {
        billing.usage = Usage(
            totals = UsageTotals(128, 3_626_200, 12.57), models = listOf(ModelUsage("openai", "gpt-6", modelCalls = 214, inputTokens = 2_140_300, costUsd = 8.92)),
            overTime = listOf(UsagePoint("2026-12-17"), UsagePoint("2026-12-18", 10)),
        )
        billing.pages = mapOf(null to CreditPage(rows = listOf(FakeBilling.models.copy(model = "anthropic/claude-sonnet-5.5"), FakeBilling.top), balanceMicros = 18_400_000))
        val sonnet = ModelChoice("openrouter", "anthropic/claude-sonnet-5.5", "Claude Sonnet 5.5", recommended = false, credit = true)
        val model = UsageViewModel(billing, { 18.4 }, { ModelCatalog(listOf(sonnet), null, null) }, CoroutineScope(Dispatchers.Unconfined))
        model.open()
        setContent {
            val state by model.state.collectAsState()
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(1000.dp, 768.dp)) { UsageScreen(model, state) }
            }
        }
        for (text in listOf("3,626,200", "$12.57", "GPT-6 OpenAI", "2,140,300")) onNodeWithText(text).assertExists()
        model.open(UsagePage.CREDIT)
        onNodeWithText("Models, Claude Sonnet 5.5, 14 calls").performClick()
        for (text in listOf("Tokens in", "1,200", "300", "$0.05")) onNodeWithText(text).assertExists()
        assertEquals(2, onAllNodesWithText("$18.40", substring = true).fetchSemanticsNodes().size + onAllNodesWithText("$18.44").fetchSemanticsNodes().size)
    }

    @Test
    fun theChartShowsRunsTokensOrCost() = runComposeUiTest {
        billing.usage = Usage(totals = UsageTotals(3, 10, 0.4), overTime = listOf(UsagePoint("2026-12-17", 4, null, 1), UsagePoint("2026-12-18", 6, 0.4, 2)))
        val model = UsageViewModel(billing, { null }, { ModelCatalog(emptyList(), null, null) }, CoroutineScope(Dispatchers.Unconfined))
        model.open()
        setContent {
            val state by model.state.collectAsState()
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(1000.dp, 768.dp)) { UsageScreen(model, state) }
            }
        }
        val unknown = "A grey bar is a day with runs whose cost is not known."
        onNodeWithText(unknown).assertDoesNotExist()
        onNode(hasContentDescription("6 tokens, $0.40, 2 runs", substring = true)).assertExists()
        fun choose(measure: String) = onNode(hasText(measure) and hasClickAction()).performClick()
        choose("Cost")
        onNodeWithText(unknown).assertExists()
        choose("Runs")
        onNodeWithText(unknown).assertDoesNotExist()
    }

    @Test
    fun creditRowsSayTheTimesTheMinutesAndTheAmounts() = runComposeUiTest {
        fun row(key: String, kind: String, micros: Long) = CreditRow(key, FakeBilling.at, kind, micros, 10_000_000)
        val from = LocalDateTime(2026, 12, 3, 16, 30).toInstant(TimeZone.currentSystemDefault())
        val to = LocalDateTime(2026, 12, 3, 17, 12).toInstant(TimeZone.currentSystemDefault())
        val computer = row("c", "computer", -140_000).copy(size = "s", minutes = 42, startedAt = from, endedAt = to, botId = "b", botName = "Researcher")
        billing.pages = mapOf(
            null to CreditPage(
                live = listOf(computer.copy(key = "l", live = true, endedAt = null, minutes = 12, balanceAfterMicros = null)),
                rows = listOf(
                    computer, computer.copy(key = "t", teamComputer = true, minutes = 7), computer.copy(key = "old", startedAt = null, endedAt = null, minutes = 3),
                    row("v", "voice", -180_000).copy(minutes = 6), row("r", "refund", -5_000_000), row("g", "grant", 5_000_000).copy(monthlyCreditExpiresAt = ends), row("f", "forfeit", -1_000_000).copy(expired = true),
                ),
                balanceMicros = 18_400_000,
            ),
        )
        val model = UsageViewModel(billing, { 18.4 }, { null }, CoroutineScope(Dispatchers.Unconfined))
        model.open(UsagePage.CREDIT)
        lateinit var time: (Instant) -> String
        setContent {
            val state by model.state.collectAsState()
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                val shown = listOf(from, to).associateWith { it.clock() }
                time = { shown.getValue(it) }
                Box(Modifier.requiredSize(1000.dp, 768.dp)) { UsageScreen(model, state) }
            }
        }
        val texts = listOf(
            "Computer, S, ${time(from)}, 12 min so far", "Computer, S, ${time(from)} to ${time(to)}, 42 min", "Computer, S, 3 min",
            "Live voice, 6 min", "Refunded to card, $5.00", "Expired, $1.00",
        )
        for (text in texts) onNodeWithText(text).assertExists()
        onNodeWithText("Monthly credit: $5.00, expires", substring = true).assertExists()
        // The one still running stands at the balance now.
        assertEquals(2, onAllNodesWithText("$18.40", substring = true).fetchSemanticsNodes().size)
        onNodeWithText("Computer, S, ${time(from)} to ${time(to)}, 7 min").performClick()
        onNodeWithText("Started by Researcher").assertExists()
    }
}
