package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.billing.CancelReason
import com.nadi2.client.data.onboarding.AllowanceUsage
import com.nadi2.client.data.onboarding.Allowances
import com.nadi2.client.data.onboarding.ComputerPricing
import com.nadi2.client.data.onboarding.ComputerRate
import com.nadi2.client.data.onboarding.DatedCredit
import com.nadi2.client.data.onboarding.OnboardingApi
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanPrices
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.PurchaseOutcome
import com.nadi2.client.data.onboarding.StorePurchase
import com.nadi2.client.data.onboarding.StuckSubscription
import com.nadi2.client.ui.OnboardingViewModelTest.FakeApi
import com.nadi2.client.ui.OnboardingViewModelTest.FakeStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

class BillingViewModelTest {
    private val free = PlanStatus(true, "none", canManage = true, freePlanOffered = true, subscriptionPrices = PlanPrices(500, 5000), storePurchasesEnabled = true)
    private val active = free.copy(state = "active")
    private val api = FakeApi(Nadi2Result.Success(free), active)
    private var balance: Nadi2Result<Double?> = Nadi2Result.Success(18.4)
    private val opened = mutableListOf<String>()
    private var signedIn = "ali"

    private val billing = FakeBilling(active)

    private fun TestScope.model(sale: PlanSale = PlanSale.Browser) =
        BillingViewModel(api, billing, { balance }, { ServerRoute.entries.toSet() }, sale, { opened += it }, { null }, TestScope(UnconfinedTestDispatcher(testScheduler)), signedInAs = { signedIn }).also { it.load() }

    @Test
    fun saysHowThePlanStands() {
        fun standing(access: Boolean, state: String) = PlanStatus(access, state).standing
        assertEquals(PlanStanding.ACTIVE, standing(true, "active"))
        assertEquals(PlanStanding.TRIAL, standing(true, "trialing"))
        for (state in listOf("past_due", "unpaid", "paused")) assertEquals(PlanStanding.PAYMENT_FAILED, standing(false, state))
        assertEquals(PlanStanding.ENDED, standing(false, "canceled"))
        // Free after a subscription: the bots are not paused.
        assertEquals(PlanStanding.UNPAID, standing(true, "canceled"))
        assertEquals(PlanStanding.UNPAID, standing(true, "none"))
        assertEquals(PlanStanding.FREE, PlanStatus(true, "canceled", freePlan = true).standing)
        assertEquals(PlanStanding.GIVEN, PlanStatus(true, "none", complimentary = true).standing)
    }

    @Test
    fun creditThatExpiresSoonerIsSpentFirst() {
        val soon = DatedCredit(0.99, Instant.parse("2026-12-31T00:00:00Z"))
        val later = DatedCredit(3.4, Instant.parse("2027-01-16T00:00:00Z"))
        val plan = active.copy(monthlyCredit = later, bonusCredit = soon, purchasedCreditUsd = 15.0)
        assertEquals(listOf(CreditSource.BONUS, CreditSource.MONTHLY, CreditSource.PURCHASED), plan.creditSources())
        assertEquals(listOf(CreditSource.MONTHLY, CreditSource.BONUS, CreditSource.PURCHASED), plan.copy(monthlyCredit = soon, bonusCredit = later).creditSources())
        assertEquals(listOf(CreditSource.MONTHLY, CreditSource.PURCHASED), plan.copy(bonusCredit = soon.copy(usd = 0.0)).creditSources())
        // Free has no monthly credit, but can be given a bonus.
        assertEquals(listOf(CreditSource.BONUS, CreditSource.PURCHASED), plan.copy(freePlan = true).creditSources())
        assertEquals(listOf(CreditSource.BONUS, CreditSource.PURCHASED), plan.copy(complimentary = true).creditSources())
        assertEquals(listOf(CreditSource.PURCHASED), plan.copy(freePlan = true, bonusCredit = null).creditSources())
        // The allowance goes before all of it.
        val allowances = Allowances(computer = AllowanceUsage(1.1, 2.0), endsAt = later.expiresAt)
        assertEquals(listOf(CreditSource.ALLOWANCE, CreditSource.BONUS, CreditSource.MONTHLY, CreditSource.PURCHASED), plan.copy(allowances = allowances).creditSources())
        assertEquals(listOf(CreditSource.ALLOWANCE, CreditSource.PURCHASED), plan.copy(allowances = allowances, freePlan = true, bonusCredit = null).creditSources())
    }

    @Test
    fun anOlderServersPurchasedCreditIsWhatTheOtherSourcesLeaveOfTheBalance() {
        val ends = Instant.parse("2027-01-16T00:00:00Z")
        val plan = active.copy(monthlyCredit = DatedCredit(3.4, ends), bonusCredit = DatedCredit(1.0, ends), purchasedCreditUsd = 15.0)
        assertEquals(15.0, plan.purchasedLeft(19.4))
        assertEquals(15.0, plan.copy(purchasedCreditUsd = null).purchasedLeft(19.4), 0.001)
        assertEquals(18.4, active.purchasedLeft(18.4))
        // Computers can take the balance a little under nothing.
        assertEquals(0.0, plan.copy(purchasedCreditUsd = null).purchasedLeft(-0.2))
    }

    @Test
    fun creditIsLowBelowAnHourOfTheSmallestComputer() {
        val plan = active.copy(computerPricing = ComputerPricing(sizes = mapOf("s" to ComputerRate(200_000, 200_000))))
        assertEquals(0.2, plan.neededToStart(0.19))
        assertEquals(null, plan.neededToStart(0.2))
        // Computers use their allowance first; the voice one is not for them.
        val allowances = Allowances(voice = AllowanceUsage(1.0, 1.0), computer = AllowanceUsage(0.01, 2.0), endsAt = Instant.parse("2027-01-16T00:00:00Z"))
        assertEquals(null, plan.copy(allowances = allowances).neededToStart(0.0))
        assertEquals(0.2, plan.copy(allowances = allowances.copy(computer = AllowanceUsage(0.0, 2.0))).neededToStart(0.0))
        // An older server does not say the price.
        assertEquals(null, active.neededToStart(0.0))
    }

    @Test
    fun aTrialCountsTheDayUnderWay() {
        val now = Instant.parse("2026-12-22T10:00:00Z")
        fun left(ends: String, state: String = "trialing", cancelled: Boolean = false) =
            PlanStatus(true, state, trialEndsAt = Instant.parse(ends), cancelAtPeriodEnd = cancelled).trialDaysLeft(now)
        assertEquals(5, left("2026-12-27T04:00:00Z"))
        assertEquals(1, left("2026-12-23T10:00:00Z"))
        assertEquals(1, left("2026-12-22T10:01:00Z"))
        assertEquals(0, left("2026-12-22T09:00:00Z"))
        assertNull(left("2026-12-27T04:00:00Z", state = "active"))
        // It ends on its date, which the plan says instead.
        assertNull(left("2026-12-27T04:00:00Z", cancelled = true))
    }

    private val monthly = active.copy(interval = "month", subscriptionStore = "web", hasCustomer = true)

    @Test
    fun aGivenPlanIsNotOfferedAnother() = runTest {
        api.plan = Nadi2Result.Success(free.copy(complimentary = true, freePlan = true))
        val state = model().state.value
        assertFalse(state.canSubscribe)
        assertTrue(state.canAddCredit)
    }

    @Test
    fun aComputerAddsCreditInTheBrowserAndReadsItOnComingBack() = runTest {
        api.plan = Nadi2Result.Success(monthly)
        api.refreshed = monthly
        val model = model()
        model.askToAddCredit()
        assertEquals(BillingStep.AddCredit(), model.state.value.step)
        model.addCredit(20)
        assertEquals("add 20", billing.done.last())
        assertEquals(listOf("https://pay.example.test/credit"), opened)
        assertNull(model.state.value.step)
        balance = Nadi2Result.Success(38.4)
        model.returned()
        assertEquals(38.4, model.state.value.balanceUsd)
        assertEquals(listOf(FakeBilling.top), model.state.value.transactions)
    }

    @Test
    fun aPurchaseOnTopOfAnotherPlanIsToldWhereverItWasMade() = runTest {
        api.delivered = Nadi2Result.Success(active.copy(subscriptionStore = "app_store"))
        val sale = PlanSale.Store(FakeStore())
        val bought = StorePurchase("7", "signed")
        deliverPurchase(api, sale, bought)
        assertFalse(sale.twoPlans.value)
        api.delivered = Nadi2Result.Success(active.copy(subscriptionStore = "app_store", doubleSubscription = true))
        deliverPurchase(api, sale, bought)
        assertTrue(sale.twoPlans.value)
    }

    @Test
    fun addCreditInModelsOpensBillingOnTheQuestionOnce() = runTest {
        api.plan = Nadi2Result.Success(monthly)
        val model = model()
        model.askForCreditOnOpening()
        model.open()
        assertEquals(BillingStep.AddCredit(), model.state.value.step)
        model.open()
        assertNull(model.state.value.step)
    }

    @Test
    fun anIPhoneBuysCreditInTheStore() = runTest {
        val sold = Nadi2Result.Success(active.copy(subscriptionStore = "app_store"))
        api.plan = sold
        api.delivered = sold
        val store = FakeStore(PurchaseOutcome.Bought(StorePurchase("7", "signed")))
        val model = model(PlanSale.Store(store))
        model.askToAddCredit()
        assertEquals(listOf(5, 20), (model.state.value.step as BillingStep.AddCredit).packs?.map { it.dollars })
        balance = Nadi2Result.Success(23.4)
        model.addCredit(5)
        assertEquals(listOf("credit 5 account"), store.bought)
        assertEquals(listOf("7"), store.finished)
        assertNull(model.state.value.step)
        assertEquals(23.4, model.state.value.balanceUsd)
        store.outcome = PurchaseOutcome.Pending
        model.askToAddCredit()
        model.addCredit(5)
        assertTrue(model.state.value.creditPending)
        // Its subscription is kept on Apple's page.
        model.manage()
        assertEquals(listOf(APPLE_SUBSCRIPTIONS), opened)
        assertFalse(model.state.value.canCancel)
    }

    @Test
    fun thePlansOpenFromElsewhereForWhoeverCanBuyOne() = runTest {
        val model = model()
        model.openPlansOnOpening()
        model.open()
        assertEquals(BillingPage.PLANS, model.state.value.page)
        // Only that once.
        model.open()
        assertEquals(BillingPage.PLAN, model.state.value.page)
        api.plan = Nadi2Result.Success(active)
        val subscribed = model()
        subscribed.openPlansOnOpening()
        subscribed.open()
        assertEquals(BillingPage.PLAN, subscribed.state.value.page)
    }

    @Test
    fun theStoreAccountIsAskedForOnceAndAhead() = runTest {
        api.plan = Nadi2Result.Success(active)
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val model = model(PlanSale.Store(store))
        assertEquals(0, api.accountsAsked)
        model.askToAddCredit()
        assertEquals(1, api.accountsAsked)
        model.addCredit(5)
        model.addCredit(20)
        model.closeStep()
        model.askToAddCredit()
        model.addCredit(5)
        assertEquals(1, api.accountsAsked)
        assertEquals(listOf("credit 5 account", "credit 20 account", "credit 5 account"), store.bought)
    }

    @Test
    fun theStoreAccountIsNeverReusedForAnotherAccount() = runTest {
        api.plan = Nadi2Result.Success(active)
        api.accounts = listOf(Nadi2Result.Success("ali's"), Nadi2Result.Success("mei's"))
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val model = model(PlanSale.Store(store))
        model.askToAddCredit()
        signedIn = "mei"
        model.addCredit(5)
        assertEquals(listOf("credit 5 mei's"), store.bought)
    }

    @Test
    fun anAccountThatChangesWhileTheServerAnswersBuysNothing() = runTest {
        val answer = CompletableDeferred<Unit>()
        val api = object : OnboardingApi by api {
            override suspend fun storeAccountToken(): Nadi2Result<String> {
                answer.await()
                return Nadi2Result.Success("ali's")
            }
        }
        val account = StoreAccount(api) { signedIn }
        val asked = async(UnconfinedTestDispatcher(testScheduler)) { account.token() }
        signedIn = "mei"
        answer.complete(Unit)
        assertTrue(asked.await() is Nadi2Result.Failure)
    }

    @Test
    fun aStoreAccountThatCouldNotBeReadAheadIsAskedForByTheTap() = runTest {
        api.plan = Nadi2Result.Success(active)
        val offline = Nadi2Result.Failure(Nadi2Error.Http(503, "Try later"))
        api.accounts = listOf(offline, offline, Nadi2Result.Success("account"))
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val model = model(PlanSale.Store(store))
        model.askToAddCredit()
        // Nobody asked to pay yet, so nothing is said.
        assertNull(model.state.value.refused)
        model.addCredit(5)
        assertEquals(offline.error, model.state.value.refused)
        assertNull(model.state.value.buyingCredit)
        assertEquals(emptyList(), store.bought)
        model.addCredit(5)
        assertNull(model.state.value.refused)
        assertEquals(listOf("credit 5 account"), store.bought)
    }

    @Test
    fun thePackBeingBoughtShowsItAndASecondTapBuysNothing() = runTest {
        api.plan = Nadi2Result.Success(active)
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val model = model(PlanSale.Store(store))
        model.askToAddCredit()
        val sheet = CompletableDeferred<Unit>().also { store.sheet = it }
        model.addCredit(20)
        assertEquals(20, model.state.value.buyingCredit)
        model.addCredit(20)
        model.addCredit(5)
        assertEquals(20, model.state.value.buyingCredit)
        sheet.complete(Unit)
        assertNull(model.state.value.buyingCredit)
        assertFalse(model.state.value.busy)
        assertEquals(listOf("credit 20 account"), store.bought)
    }

    @Test
    fun aPlanIsBoughtWithTheStoreAccountReadAheadAndOnlyOnce() = runTest {
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val model = model(PlanSale.Store(store))
        assertEquals(0, api.accountsAsked)
        model.openPlans()
        assertEquals(1, api.accountsAsked)
        val sheet = CompletableDeferred<Unit>().also { store.sheet = it }
        model.subscribe()
        assertTrue(model.state.value.plans.busy)
        model.subscribe()
        sheet.complete(Unit)
        assertFalse(model.state.value.plans.busy)
        assertEquals(1, api.accountsAsked)
        assertEquals(listOf("month account"), store.bought)
    }

    @Test
    fun aSubscriptionIsSwitchedCancelledAndResumed() = runTest {
        api.plan = Nadi2Result.Success(monthly)
        val model = model()
        assertEquals(PlanInterval.YEAR, model.state.value.switchTo)
        model.askToSwitch()
        assertEquals(4710, (model.state.value.step as BillingStep.Switch).preview?.totalCents)
        billing.changed = monthly.copy(interval = "year")
        model.switchPlan()
        assertEquals(PlanInterval.MONTH, model.state.value.switchTo)

        model.askToCancel()
        billing.changed = monthly.copy(cancelAtPeriodEnd = true)
        model.cancelPlan(CancelReason.UNUSED)
        assertNull(model.state.value.step)
        // Switching waits until it is resumed, and says so.
        model.askToSwitch()
        assertEquals(BillingStep.CannotSwitch, model.state.value.step)
        assertTrue(model.state.value.canCancel)
        billing.changed = monthly
        model.resumePlan()
        assertEquals(listOf("preview year", "switch year", "cancel unused", "resume"), billing.done.filterNot { it.startsWith("credit") })
        assertFalse(model.state.value.plan!!.cancelAtPeriodEnd)
        assertNull(model.state.value.step)
    }

    @Test
    fun aTrialSwitchesWithNothingToPayAndARefusalStaysInItsQuestion() = runTest {
        api.plan = Nadi2Result.Success(monthly.copy(state = "trialing"))
        val model = model()
        model.askToSwitch()
        assertEquals(BillingStep.Switch(PlanInterval.YEAR, null), model.state.value.step)
        billing.refusal = Nadi2Error.Http(400, "The card was declined", "BAD_REQUEST")
        model.switchPlan()
        assertTrue(model.state.value.step != null)
        assertEquals(billing.refusal, model.state.value.refused)
        assertFalse(model.state.value.busy)
        model.closeStep()
        assertNull(model.state.value.refused)
    }

    @Test
    fun aPlanSoldElsewhereIsNotChangedHere() = runTest {
        api.plan = Nadi2Result.Success(monthly.copy(subscriptionStore = "app_store"))
        val computer = model().state.value
        assertFalse(computer.canManage || computer.canCancel || computer.switchTo != null)
        assertTrue(computer.canAddCredit)
        api.plan = Nadi2Result.Success(monthly)
        assertFalse(model(PlanSale.Store(FakeStore())).state.value.canManage)
    }

    @Test
    fun theAppStoreSellsCreditWhateverThePlanToWhoeverManagesIt() = runTest {
        suspend fun offered(plan: PlanStatus, sale: PlanSale): Boolean {
            api.plan = Nadi2Result.Success(plan)
            return model(sale).state.value.let { it.soldInStore && it.canAddCredit }
        }
        val states = listOf(monthly, monthly.copy(state = "trialing"), monthly.copy(state = "past_due"), free, monthly.copy(access = false, state = "canceled", lapsed = true))
        for (plan in states) {
            assertTrue(offered(plan, PlanSale.Store(FakeStore())), plan.toString())
            assertFalse(offered(plan.copy(canManage = false), PlanSale.Store(FakeStore())), plan.toString())
            // The server would turn the purchase down.
            assertFalse(offered(plan.copy(storePurchasesEnabled = false), PlanSale.Store(FakeStore())), plan.toString())
            assertFalse(offered(plan.copy(creditPurchasesEnabled = false), PlanSale.Store(FakeStore())), plan.toString())
            assertFalse(offered(plan, PlanSale.None), plan.toString())
        }
    }

    @Test
    fun creditNeedsAPlanThatRunsAndAFailedPaymentIsSettledFirst() = runTest {
        api.plan = Nadi2Result.Success(monthly.copy(access = false, state = "canceled"))
        val ended = model().state.value
        assertTrue(ended.sellsCredit)
        assertFalse(ended.canAddCredit)
        api.plan = Nadi2Result.Success(monthly.copy(state = "past_due"))
        val failed = model()
        assertTrue(failed.state.value.canManage)
        failed.askToSwitch()
        assertEquals(BillingStep.CannotSwitch, failed.state.value.step)
        failed.manage()
        assertEquals("portal", billing.done.last())
        assertNull(failed.state.value.step)
    }

    @Test
    fun aComputerPaysInTheBrowserAndThePlansCloseOnceItIsPaid() = runTest {
        val model = model()
        assertEquals(18.4, model.state.value.balanceUsd)
        assertEquals(listOf("$5", "$50"), model.state.value.plans.offers.map { it.price })
        model.openPlans()
        model.choosePlan(PlanChoice.YEARLY)
        model.subscribe()
        assertEquals(listOf("https://pay.example.test/year"), opened)
        assertTrue(model.state.value.plans.paying)
        // Back too early: access alone, which Free has too, does not mean it was paid.
        api.refreshed = free
        model.checkPayment()
        assertTrue(model.state.value.choosing)
        assertTrue(model.state.value.plans.paying)
        api.refreshed = active
        balance = Nadi2Result.Success(20.0)
        model.checkPayment()
        assertFalse(model.state.value.choosing)
        assertFalse(model.state.value.canSubscribe)
        assertEquals(PlanStanding.ACTIVE, model.state.value.plan?.standing)
        assertEquals(20.0, model.state.value.balanceUsd)
    }

    @Test
    fun anIPhoneBuysInTheStoreAtItsPrices() = runTest {
        val store = FakeStore(PurchaseOutcome.Bought(StorePurchase("1", "signed")))
        val model = model(PlanSale.Store(store))
        assertEquals(listOf("RM 24.90", "RM 249.00"), model.state.value.plans.offers.map { it.price })
        model.openPlans()
        model.subscribe()
        assertEquals(listOf("month account"), store.bought)
        assertEquals(listOf("1"), store.finished)
        assertTrue(opened.isEmpty())
        assertFalse(model.state.value.choosing)
    }

    @Test
    fun aFailedPurchaseStaysOnThePlans() = runTest {
        val model = model(PlanSale.Store(FakeStore(PurchaseOutcome.Failed)))
        model.openPlans()
        model.subscribe()
        assertTrue(model.state.value.choosing)
        assertFalse(model.state.value.plans.busy)
        assertTrue(model.state.value.plans.error != null)
    }

    @Test
    fun aPlanThatStartedElsewhereClosesThePlans() = runTest {
        val model = model(PlanSale.Store(FakeStore(PurchaseOutcome.Pending)))
        model.openPlans()
        model.subscribe()
        assertEquals(PlanNotice.WAITING_FOR_APPROVAL, model.state.value.plans.notice)
        // Approved later: the purchase is delivered by the app, and the page reads the plan again.
        api.plan = Nadi2Result.Success(active)
        model.load()
        assertFalse(model.state.value.choosing)
        assertEquals(active, model.state.value.plan)
    }

    @Test
    fun thePageOpensOnThePlanNotOnThePlansLeftOpen() = runTest {
        val model = model()
        model.openPlans()
        model.load()
        assertTrue(model.state.value.choosing)
        model.open()
        assertFalse(model.state.value.choosing)
    }

    @Test
    fun nothingIsSoldToSomeoneWhoCannotBuyOrAlreadySubscribes() = runTest {
        api.plan = Nadi2Result.Success(free.copy(canManage = false))
        assertFalse(model().state.value.canSubscribe)
        api.plan = Nadi2Result.Success(active)
        assertFalse(model().state.value.canSubscribe)
        // A failed payment is fixed on the subscription, not with a second one.
        api.plan = Nadi2Result.Success(free.copy(access = false, state = "past_due"))
        assertFalse(model().state.value.canSubscribe)
        api.plan = Nadi2Result.Success(free)
        val model = model(PlanSale.None)
        assertFalse(model.state.value.canSubscribe)
        model.openPlans()
        assertFalse(model.state.value.choosing)
    }

    @Test
    fun aServerWithoutPlansSaysSoAndAnErrorCanBeTriedAgain() = runTest {
        api.plan = Nadi2Result.Failure(Nadi2Error.Http(404, "Billing is not enabled", "NOT_FOUND"))
        val model = model()
        assertTrue(model.state.value.unused)
        assertNull(model.state.value.error)
        api.plan = Nadi2Result.Failure(Nadi2Error.Http(503, "Not now", "UNAVAILABLE"))
        model.load()
        assertFalse(model.state.value.unused)
        assertTrue(model.state.value.error != null)
        api.plan = Nadi2Result.Success(active)
        model.load()
        assertNull(model.state.value.error)
        assertEquals(active, model.state.value.plan)
    }

    @Test
    fun aTrialEndsTodayOnlyWhereTheServerOffersIt() = runTest {
        val trial = active.copy(state = "trialing", interval = "month", subscriptionStore = "web")
        api.plan = Nadi2Result.Success(trial)
        assertEquals(false, model().state.value.canStartNow)
        api.plan = Nadi2Result.Success(trial.copy(canEndTrial = true))
        val model = model()
        model.askToStartNow()
        assertEquals(BillingStep.StartNow, model.state.value.step)
        model.startNow()
        assertEquals(PlanStanding.ACTIVE, model.state.value.plan?.standing)
        assertNull(model.state.value.step)
        // The card was refused: the question closes, and the page says that the trial goes on.
        api.plan = Nadi2Result.Success(trial.copy(canEndTrial = true))
        billing.refusal = Nadi2Error.Http(402, "Declined")
        model().let {
            it.askToStartNow()
            it.startNow()
            assertNull(it.state.value.step)
            assertEquals(true, it.state.value.trialUncharged)
        }
    }

    @Test
    fun anUnpaidWebPlanBesideTheStoresCanBePutRightOrEnded() = runTest {
        api.plan = Nadi2Result.Success(active.copy(subscriptionStore = "app_store", stuckWebSubscription = StuckSubscription()))
        val model = model(PlanSale.Store(FakeStore()))
        model.manageWeb()
        assertEquals(listOf("https://pay.example.test/portal"), opened)
        model.askToCancelWeb()
        assertEquals(BillingStep.CancelWeb, model.state.value.step)
        // Only an owner sees it.
        api.plan = Nadi2Result.Success(active.copy(canManage = false, subscriptionStore = "app_store", stuckWebSubscription = StuckSubscription()))
        assertNull(model().state.value.stuckWeb)
    }

    @Test
    fun bankedMonthsTakeAtMostTheWholeRenewal() {
        assertEquals(833, freeMonthsOffCents(2, 5000))
        assertEquals(5000, freeMonthsOffCents(30, 5000))
    }

    @Test
    fun aCreditCodeIsRedeemedOnceTheAddressIsVerified() = runTest {
        api.plan = Nadi2Result.Success(active)
        var sends: Nadi2Result<Unit> = Nadi2Result.Failure(Nadi2Error.Http(404, "No email"))
        var verified: String? = null
        var checks: Nadi2Result<Unit> = Nadi2Result.Failure(Nadi2Error.Http(400, "", "INVALID_OTP"))
        fun open() = BillingViewModel(
            api, billing, { Nadi2Result.Success(1.0) }, { ServerRoute.entries.toSet() }, PlanSale.Browser, {}, { null }, TestScope(UnconfinedTestDispatcher(testScheduler)),
            AddressCheck({ sends }, { _, code -> checks.also { if (it is Nadi2Result.Success) verified = code } }), signedInAs = { signedIn },
        ).also { it.open() }
        val model = open()
        assertEquals(true, model.state.value.canRedeem)
        model.openRedeem()
        assertEquals(BillingPage.REDEEM, model.state.value.page)
        billing.redeemed = Nadi2Result.Failure(Nadi2Error.Http(403, "Verify first", "CREDIT_CODE_EMAIL_UNVERIFIED"))
        // No code can be emailed: the refusal is the answer.
        model.redeem(" WELCOME ")
        assertNull(model.state.value.redeem?.verifying)
        assertEquals("Verify first", (model.state.value.redeem?.error as? Nadi2Error.Http)?.message)

        sends = Nadi2Result.Success(Unit)
        model.redeem(" WELCOME ")
        assertEquals("WELCOME", model.state.value.redeem?.verifying)
        assertNull(model.state.value.redeem?.error)
        model.verifyAddress("000000")
        assertEquals("INVALID_OTP", (model.state.value.redeem?.error as? Nadi2Error.Http)?.code)
        checks = Nadi2Result.Success(Unit)
        model.verifyAddress("123456")
        assertEquals("WELCOME", verified)

        // The app starts over with the new sign-in and goes on.
        billing.redeemed = Nadi2Result.Success(1000)
        val next = BillingViewModel(api, billing, { Nadi2Result.Success(11.0) }, { ServerRoute.entries.toSet() }, PlanSale.Browser, {}, { null }, TestScope(UnconfinedTestDispatcher(testScheduler)), signedInAs = { signedIn })
        next.redeemOnOpening("WELCOME")
        next.open()
        assertEquals(1000, next.state.value.redeem?.addedCents)
        assertEquals(11.0, next.state.value.balanceUsd)
        next.back()
        assertEquals(BillingPage.PLAN, next.state.value.page)
        next.open()
        assertNull(next.state.value.redeem)
    }
}
