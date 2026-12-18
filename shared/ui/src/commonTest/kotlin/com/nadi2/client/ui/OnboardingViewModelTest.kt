package com.nadi2.client.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.onboarding.OnboardingApi
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanPrices
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.PlanStore
import com.nadi2.client.data.onboarding.PurchaseOutcome
import com.nadi2.client.data.onboarding.StoreCredit
import com.nadi2.client.data.onboarding.StorePlan
import com.nadi2.client.data.onboarding.StorePurchase
import com.nadi2.client.data.onboarding.SurveyAnswers
import com.nadi2.client.data.onboarding.SurveyUse
import com.nadi2.client.data.onboarding.TeamSize
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnboardingViewModelTest {
    private val noPlan = PlanStatus(false, "none", canManage = true, freePlanOffered = true, subscriptionPrices = PlanPrices(500, 5000), storePurchasesEnabled = true)
    private val paid = noPlan.copy(access = true, state = "active", modelChoicePending = true)

    internal class FakeApi(var plan: Nadi2Result<PlanStatus>, val afterPlan: PlanStatus) : OnboardingApi {
        val calls = mutableListOf<String>()
        var survey: SurveyAnswers? = null
        var surveyAnswer: Nadi2Result<Unit> = Nadi2Result.Success(Unit)
        var refreshed: PlanStatus = afterPlan
        var delivered: Nadi2Result<PlanStatus> = Nadi2Result.Success(afterPlan)
        var firstBot: Nadi2Result<String?> = Nadi2Result.Success("nadi")

        override suspend fun saveSurvey(answers: SurveyAnswers) = surveyAnswer.also { survey = answers; calls += "survey" }
        override suspend fun plan() = plan
        override suspend fun refreshPlan() = Nadi2Result.Success(refreshed).also { calls += "refresh" }
        override suspend fun startFree() = Nadi2Result.Success(afterPlan).also { calls += "free" }
        override suspend fun checkout(interval: PlanInterval) = Nadi2Result.Success("https://pay.example.test/${interval.wire}").also { calls += "checkout" }
        override suspend fun storeAccountToken() = Nadi2Result.Success("account")
        override suspend fun storePurchase(signedTransaction: String) = delivered.also { calls += "purchase $signedTransaction" }
        override suspend fun useCredit() = Nadi2Result.Success(Unit).also { calls += "credit" }
        override suspend fun decideLater() = Nadi2Result.Success(Unit).also { calls += "later" }
        override suspend fun firstBot() = firstBot.also { calls += "bot" }
        override suspend fun chooseFocus(botId: String, optionId: String) = error("not part of setting up")
        override suspend fun dismissFocus(botId: String) = error("not part of setting up")
    }

    internal class FakeStore(var outcome: PurchaseOutcome = PurchaseOutcome.Cancelled, var plans: List<StorePlan> = both, var owned: List<StorePurchase> = emptyList()) : PlanStore {
        val finished = mutableListOf<String>()
        val bought = mutableListOf<String>()
        override suspend fun plans() = plans
        override suspend fun buy(interval: PlanInterval, accountToken: String) = outcome.also { bought += "${interval.wire} $accountToken" }
        override suspend fun credits() = listOf(StoreCredit(5, "RM 24.90"), StoreCredit(20, "RM 99.90"))
        override suspend fun buyCredit(dollars: Int, accountToken: String) = outcome.also { bought += "credit $dollars $accountToken" }
        override suspend fun restore() = owned
        override suspend fun finish(id: String) { finished += id }
        override val updates = emptyFlow<StorePurchase>()
    }

    private val api = FakeApi(Nadi2Result.Success(noPlan), paid)
    private var newcomer: Nadi2Result<Newcomer> = Nadi2Result.Success(Newcomer(needsSurvey = true, needsModel = true, billing = true, credits = true))
    private var routes: Set<ServerRoute>? = ServerRoute.entries.toSet()
    private val opened = mutableListOf<String>()
    private var done: OnboardingEnd? = null

    private fun TestScope.model(sale: PlanSale = PlanSale.Browser) =
        OnboardingViewModel(api, { newcomer }, { routes }, sale, openUrl = { opened += it }, onDone = { done = it }, scope = TestScope(UnconfinedTestDispatcher(testScheduler)))

    private val OnboardingViewModel.step get() = state.value.step

    @Test
    fun theStepsAreSurveyPlanAiFirstBot() = runTest {
        val model = model()
        assertEquals(OnboardingStep.SURVEY, model.step)
        model.continueSurvey()
        assertEquals(OnboardingStep.PLAN, model.step)
        model.confirmPlan()
        assertEquals(OnboardingStep.AI, model.step)
        model.decideLater()
        assertEquals(listOf("survey", "free", "later", "bot"), api.calls)
        assertEquals(OnboardingEnd("nadi", finished = true), done)
    }

    @Test
    fun anAccountThatNeedsNothingGoesStraightIn() = runTest {
        newcomer = Nadi2Result.Success(Newcomer(needsSurvey = false, needsModel = false, billing = true, credits = true))
        api.plan = Nadi2Result.Success(paid.copy(modelChoicePending = false))
        model()
        assertEquals(OnboardingEnd(null, finished = true), done)
        assertEquals(emptyList(), api.calls)
    }

    @Test
    fun aServerThatCannotTakeAStepLeavesItOut() = runTest {
        routes = emptySet()
        val model = model()
        // Connecting a provider is an older route, so that step stays.
        assertEquals(OnboardingStep.AI, model.step)
        assertFalse(model.state.value.creditOffered)
        model.decideLater()
        assertEquals(emptyList(), api.calls)
        assertEquals(OnboardingEnd(null, finished = true), done)
    }

    @Test
    fun withNoAnswerTheAppOpensAndAsksNextTime() = runTest {
        newcomer = Nadi2Result.Failure(Nadi2Error.Network("x"))
        model()
        assertEquals(OnboardingEnd(null, finished = false), done)
    }

    @Test
    fun theSurveyGoesOnEvenWhenItCannotBeSaved() = runTest {
        api.surveyAnswer = Nadi2Result.Failure(Nadi2Error.Network("x"))
        val model = model()
        model.chooseUse(SurveyUse.WORK)
        model.chooseTeam(TeamSize.UP_TO_10)
        model.source.setTextAndPlaceCursorAtEnd("A friend")
        model.continueSurvey()
        assertEquals(SurveyAnswers(SurveyUse.WORK, TeamSize.UP_TO_10, "A friend", ""), api.survey)
        assertEquals(OnboardingStep.PLAN, model.step)
    }

    @Test
    fun aComputerPaysInTheBrowserAndGoesOnOnceThePlanStarted() = runTest {
        val model = model()
        model.continueSurvey()
        val offers = model.state.value.offers
        assertEquals(listOf(PlanChoice.FREE, PlanChoice.MONTHLY, PlanChoice.YEARLY), offers.map { it.choice })
        assertEquals(listOf(null, "$5", "$50"), offers.map { it.price })
        assertEquals(listOf(0, 0, 2), offers.map { it.monthsFree })
        assertEquals(PlanChoice.FREE, model.state.value.choice)
        model.choosePlan(PlanChoice.MONTHLY)
        model.confirmPlan()
        assertEquals(listOf("https://pay.example.test/month"), opened)
        assertTrue(model.state.value.paying)
        // Back too early: it waits.
        api.refreshed = noPlan
        model.checkPayment()
        assertEquals(OnboardingStep.PLAN, model.step)
        api.refreshed = paid
        model.checkPayment()
        assertEquals(OnboardingStep.AI, model.step)
    }

    @Test
    fun aPhoneShowsTheStoresPricesAndBuysThere() = runTest {
        val store = FakeStore(PurchaseOutcome.Bought(StorePurchase("t1", "jws")))
        val model = model(PlanSale.Store(store))
        model.continueSurvey()
        assertEquals(listOf(null, "RM 24.90", "RM 249.00"), model.state.value.offers.map { it.price })
        model.choosePlan(PlanChoice.YEARLY)
        model.confirmPlan()
        assertEquals(listOf("year account"), store.bought)
        assertTrue("purchase jws" in api.calls)
        assertEquals(listOf("t1"), store.finished)
        assertEquals(OnboardingStep.AI, model.step)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aPurchaseTheServerCouldNotCheckStaysInTheStoresQueue() = runTest {
        val store = FakeStore(PurchaseOutcome.Bought(StorePurchase("t1", "jws")))
        val model = model(PlanSale.Store(store))
        model.continueSurvey()
        model.choosePlan(PlanChoice.MONTHLY)
        for ((error, kept) in listOf(Nadi2Error.Network("x") to true, Nadi2Error.Http(400, "x", "STORE_PURCHASE_UNVERIFIED") to true, Nadi2Error.Http(500, "x") to true, Nadi2Error.Http(400, "x", "STORE_PURCHASE_OTHER_WORKSPACE") to false)) {
            store.finished.clear()
            api.delivered = Nadi2Result.Failure(error)
            model.confirmPlan()
            assertEquals(kept, store.finished.isEmpty(), "$error")
            assertEquals(OnboardingStep.PLAN, model.step)
            assertEquals(error, model.state.value.error)
        }
    }

    @Test
    fun cancellingSaysNothingAndWaitingForApprovalSaysSo() = runTest {
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val model = model(PlanSale.Store(store))
        model.continueSurvey()
        model.choosePlan(PlanChoice.MONTHLY)
        model.confirmPlan()
        assertNull(model.state.value.notice)
        assertNull(model.state.value.error)
        store.outcome = PurchaseOutcome.Pending
        model.confirmPlan()
        assertEquals(PlanNotice.WAITING_FOR_APPROVAL, model.state.value.notice)
        assertFalse(model.state.value.busy)
    }

    @Test
    fun restoringFindsThePlanOrSaysThereIsNone() = runTest {
        val store = FakeStore()
        val model = model(PlanSale.Store(store))
        model.continueSurvey()
        model.restorePurchases()
        assertEquals(PlanNotice.NOTHING_TO_RESTORE, model.state.value.notice)
        store.owned = listOf(StorePurchase("t0", "old"))
        model.restorePurchases()
        assertEquals(OnboardingStep.AI, model.step)
    }

    @Test
    fun withNoPricesFromTheStoreFreeCanStillBeChosenAndThePlansAskedForAgain() = runTest {
        val store = FakeStore(plans = emptyList())
        val model = model(PlanSale.Store(store))
        model.continueSurvey()
        assertEquals(listOf(PlanChoice.FREE), model.state.value.offers.map { it.choice })
        assertTrue(model.state.value.plansMissing)
        store.plans = both
        model.loadPlans()
        assertEquals(3, model.state.value.offers.size)
        assertFalse(model.state.value.plansMissing)
    }

    @Test
    fun withNothingToChooseThePlanIsLeftOut() = runTest {
        api.plan = Nadi2Result.Success(noPlan.copy(freePlanOffered = false))
        val model = model(PlanSale.None)
        model.continueSurvey()
        assertEquals(OnboardingStep.AI, model.step)
    }

    @Test
    fun creditOrAnOwnProviderSetsUpTheAi() = runTest {
        val model = model()
        model.continueSurvey()
        model.confirmPlan()
        model.useCredit()
        assertEquals(listOf("survey", "free", "credit", "bot"), api.calls)
        val other = model()
        other.continueSurvey()
        other.confirmPlan()
        other.providerConnected()
        assertEquals("bot", api.calls.last())
    }

    @Test
    fun aFirstBotThatCouldNotBeMadeCanBeTriedAgainOrLeft() = runTest {
        api.firstBot = Nadi2Result.Failure(Nadi2Error.Http(500, "x"))
        val model = model()
        model.continueSurvey()
        model.confirmPlan()
        model.decideLater()
        assertEquals(OnboardingStep.FIRST_BOT, model.step)
        assertIs<Nadi2Error.Http>(model.state.value.error)
        assertNull(done)
        api.firstBot = Nadi2Result.Success("nadi")
        model.makeFirstBot()
        assertEquals(OnboardingEnd("nadi", finished = true), done)
    }

    internal companion object {
        val both = listOf(StorePlan(PlanInterval.MONTH, "RM 24.90", 24.9), StorePlan(PlanInterval.YEAR, "RM 249.00", 249.0))
    }
}
