package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.onboarding.PlanPrices
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.PurchaseOutcome
import com.nadi2.client.data.onboarding.StorePurchase
import com.nadi2.client.ui.OnboardingViewModelTest.FakeApi
import com.nadi2.client.ui.OnboardingViewModelTest.FakeStore
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BillingViewModelTest {
    private val free = PlanStatus(true, "none", canManage = true, freePlanOffered = true, subscriptionPrices = PlanPrices(500, 5000), storePurchasesEnabled = true)
    private val active = free.copy(state = "active")
    private val api = FakeApi(Nadi2Result.Success(free), active)
    private var balance: Nadi2Result<Double?> = Nadi2Result.Success(18.4)
    private val opened = mutableListOf<String>()

    private fun TestScope.model(sale: PlanSale = PlanSale.Browser) =
        BillingViewModel(api, { balance }, { ServerRoute.entries.toSet() }, sale, { opened += it }, TestScope(UnconfinedTestDispatcher(testScheduler))).also { it.load() }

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
}
