package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.models.MediaKind
import com.nadi2.client.data.models.MediaModel
import com.nadi2.client.data.models.ModelRole
import com.nadi2.client.data.models.ModelRolesApi
import com.nadi2.client.data.models.RoleModels
import com.nadi2.client.data.onboarding.OrganizationInvitation
import com.nadi2.client.data.onboarding.StarterModel
import com.nadi2.client.data.onboarding.OnboardingApi
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanPrices
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.PlanStore
import com.nadi2.client.data.onboarding.PurchaseOutcome
import com.nadi2.client.data.onboarding.StoreCredit
import com.nadi2.client.data.onboarding.StorePlan
import com.nadi2.client.data.onboarding.StorePurchase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.channels.Channel
import kotlin.test.assertTrue

class OnboardingViewModelTest {
    private val noPlan = PlanStatus(false, "none", canManage = true, freePlanOffered = true, subscriptionPrices = PlanPrices(500, 5000), storePurchasesEnabled = true)
    private val paid = noPlan.copy(access = true, state = "active", modelChoicePending = true)

    internal class FakeApi(var plan: Nadi2Result<PlanStatus>, val afterPlan: PlanStatus) : OnboardingApi {
        val calls = mutableListOf<String>()
        var refreshed: PlanStatus = afterPlan
        var delivered: Nadi2Result<PlanStatus> = Nadi2Result.Success(afterPlan)
        var firstBot: Nadi2Result<String?> = Nadi2Result.Success("nadi")

        override suspend fun plan() = plan
        override suspend fun refreshPlan() = Nadi2Result.Success(refreshed).also { calls += "refresh" }
        override suspend fun startFree() = Nadi2Result.Success(afterPlan).also { calls += "free" }
        override suspend fun checkout(interval: PlanInterval, creditDollars: Int?) = Nadi2Result.Success("https://pay.example.test/${interval.wire}").also { calls += listOfNotNull("checkout", creditDollars).joinToString(" ") }
        /** Each answer in turn, then the last one again. */
        var accounts: List<Nadi2Result<String>> = listOf(Nadi2Result.Success("account"))
        var accountsAsked = 0
        override suspend fun storeAccountToken() = accounts[minOf(accountsAsked++, accounts.lastIndex)]
        override suspend fun storePurchase(signedTransaction: String) = delivered.also { calls += "purchase $signedTransaction" }
        override suspend fun useCredit() = Nadi2Result.Success(Unit).also { calls += "credit" }
        override suspend fun decideLater() = Nadi2Result.Success(Unit).also { calls += "later" }
        override suspend fun firstBot() = firstBot.also { calls += "bot" }
        override suspend fun chooseFocus(botId: String, optionId: String) = error("not part of setting up")
        override suspend fun dismissFocus(botId: String) = error("not part of setting up")
    }

    internal class FakeStore(var outcome: PurchaseOutcome = PurchaseOutcome.Cancelled, var plans: List<StorePlan> = both, var owned: List<StorePurchase> = emptyList(), var packs: List<StoreCredit> = listOf(StoreCredit(5, "RM 24.90"), StoreCredit(20, "RM 99.90"))) : PlanStore {
        val finished = mutableListOf<String>()
        val bought = mutableListOf<String>()

        /** Holds the store's sheet open until it completes. */
        var sheet: CompletableDeferred<Unit>? = null
        override suspend fun plans() = plans
        override suspend fun buy(interval: PlanInterval, accountToken: String) = sold("${interval.wire} $accountToken")
        private suspend fun sold(what: String): PurchaseOutcome {
            bought += what
            sheet?.await()
            return outcome
        }
        override suspend fun credits() = packs
        override suspend fun buyCredit(dollars: Int, accountToken: String) = sold("credit $dollars $accountToken")
        override suspend fun restore() = owned
        override suspend fun finish(id: String) { finished += id }
        override val updates = emptyFlow<StorePurchase>()
    }

    private val api = FakeApi(Nadi2Result.Success(noPlan), paid)
    private var newcomer: Nadi2Result<Newcomer> = Nadi2Result.Success(Newcomer(needsModel = true, billing = true, credits = true))
    private var routes: Set<ServerRoute>? = ServerRoute.entries.toSet()
    private val opened = mutableListOf<String>()
    private var done: OnboardingEnd? = null
    private var signedIn = "ali"

    private val billing = FakeBilling()
    private val roles = FakeRoles()

    /** What credit runs, and a model of the person's own that it does not. */
    private class FakeRoles : ModelRolesApi {
        val saved = mutableListOf<BotModel?>()
        var options: Nadi2Result<List<ModelChoice>> = Nadi2Result.Success(
            listOf(
                ModelChoice("anthropic", "opus", "Claude Opus 5.5", recommended = false, credit = true, creditOfferingId = "o2"),
                ModelChoice("anthropic", "sonnet", "Claude Sonnet 5.5", recommended = true, credit = true, creditOfferingId = "o1"),
                ModelChoice("openrouter", "own", "Own", recommended = false),
            ),
        )

        override suspend fun approvesByModel() = error("not read here")
        override suspend fun role(role: ModelRole) = error("not read here")
        override suspend fun options(role: ModelRole) = options
        override suspend fun save(role: ModelRole, before: BotModels, after: BotModels) = Nadi2Result.Success(RoleModels(after)).also { saved += after.main }
        override suspend fun media() = error("not read here")
        override suspend fun setMedia(kind: MediaKind, model: MediaModel?) = error("not set here")
    }

    private fun TestScope.model(sale: PlanSale = PlanSale.Browser, withBilling: Boolean = false) =
        OnboardingViewModel(api, { newcomer }, { routes }, sale, openUrl = { opened += it }, onDone = { done = it }, billing.takeIf { withBilling }, roles.takeIf { withBilling }, loadBalance = { 1.0 }, scope = TestScope(UnconfinedTestDispatcher(testScheduler)), signedInAs = { signedIn })

    private val OnboardingViewModel.step get() = state.value.step

    @Test
    fun theStepsArePlanAiFirstBot() = runTest {
        val model = model()
        assertEquals(OnboardingStep.PLAN, model.step)
        model.confirmPlan()
        assertEquals(OnboardingStep.AI, model.step)
        model.decideLater()
        assertEquals(listOf("free", "later", "bot"), api.calls)
        assertEquals(OnboardingEnd("nadi", finished = true), done)
    }

    @Test
    fun anAccountThatNeedsNothingGoesStraightIn() = runTest {
        newcomer = Nadi2Result.Success(Newcomer(needsModel = false, billing = true, credits = true))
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
    fun aComputerPaysInTheBrowserAndGoesOnOnceThePlanStarted() = runTest {
        val model = model()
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
        // No Free on a phone, and a paid plan is chosen already.
        assertEquals(listOf(PlanChoice.MONTHLY to "RM 24.90", PlanChoice.YEARLY to "RM 249.00"), model.state.value.offers.map { it.choice to it.price })
        assertEquals(PlanChoice.MONTHLY, model.state.value.choice)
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
    fun theStoreAccountIsReadWithThePlansAndKeptForThisSignIn() = runTest {
        api.accounts = listOf(Nadi2Result.Success("ali's"), Nadi2Result.Success("mei's"))
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val model = model(PlanSale.Store(store))
        assertEquals(1, api.accountsAsked)
        val sheet = CompletableDeferred<Unit>().also { store.sheet = it }
        model.confirmPlan()
        model.confirmPlan()
        assertTrue(model.state.value.busy)
        sheet.complete(Unit)
        assertEquals(1, api.accountsAsked)
        assertEquals(listOf("month ali's"), store.bought)
        signedIn = "mei"
        model.confirmPlan()
        assertEquals(listOf("month ali's", "month mei's"), store.bought)
    }

    @Test
    fun cancellingSaysNothingAndWaitingForApprovalSaysSo() = runTest {
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val model = model(PlanSale.Store(store))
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
        model.restorePurchases()
        assertEquals(PlanNotice.NOTHING_TO_RESTORE, model.state.value.notice)
        store.owned = listOf(StorePurchase("t0", "old"))
        model.restorePurchases()
        assertEquals(OnboardingStep.AI, model.step)
    }

    @Test
    fun withNoPricesFromTheStoreThePlansCanBeAskedForAgain() = runTest {
        val store = FakeStore(plans = emptyList())
        val model = model(PlanSale.Store(store))
        assertEquals(emptyList(), model.state.value.offers)
        assertNull(model.state.value.choice)
        assertTrue(model.state.value.plansMissing)
        store.plans = both
        model.loadPlans()
        assertEquals(2, model.state.value.offers.size)
        assertEquals(PlanChoice.MONTHLY, model.state.value.choice)
        assertFalse(model.state.value.plansMissing)
    }

    @Test
    fun aPhoneNeverStopsAWorkspaceThatIsOnFree() = runTest {
        api.plan = Nadi2Result.Success(paid.copy(freePlan = true, interval = null))
        for (sale in listOf(PlanSale.Store(FakeStore()), PlanSale.None)) {
            val model = model(sale)
            assertEquals(OnboardingStep.AI, model.step)
        }
    }

    @Test
    fun withNothingToChooseThePlanIsLeftOut() = runTest {
        val model = model(PlanSale.None)
        assertEquals(OnboardingStep.AI, model.step)
    }

    @Test
    fun creditOrAnOwnProviderSetsUpTheAi() = runTest {
        val model = model()
        model.confirmPlan()
        model.useCredit()
        assertEquals(OnboardingStep.READY, model.step)
        model.leaveReady()
        assertEquals(listOf("free", "credit", "bot"), api.calls)
        val other = model()
        other.confirmPlan()
        other.providerConnected()
        assertEquals(OnboardingStep.READY, other.step)
        other.leaveReady()
        assertEquals("bot", api.calls.last())
    }

    @Test
    fun onCreditTheMainModelIsChosenThenCreditIsOfferedThenItIsReady() = runTest {
        api.refreshed = paid
        val model = model(withBilling = true)
        api.plan = Nadi2Result.Success(paid.copy(starterModel = StarterModel("anthropic", "sonnet"), welcomeCreditCents = 100))
        model.choosePlan(PlanChoice.FREE)
        model.confirmPlan()
        assertEquals(listOf(OnboardingStep.AI, OnboardingStep.MODEL, OnboardingStep.CREDIT, OnboardingStep.READY), model.state.value.parts)
        model.useCredit()
        assertEquals(OnboardingStep.MODEL, model.step)
        model.back()
        assertEquals(OnboardingStep.AI, model.step)
        model.useCredit()
        // Only what credit runs is offered.
        assertEquals(setOf("opus", "sonnet"), model.state.value.models!!.map { it.id }.toSet())
        model.chooseModel(model.state.value.models!!.first { it.id == "opus" })
        model.confirmModel()
        assertEquals(listOf<BotModel?>(BotModel("anthropic", "opus", creditOfferingId = "o2")), roles.saved)
        assertEquals(OnboardingStep.CREDIT, model.step)
        assertEquals(1.0, model.state.value.credit.balanceUsd)
        model.skipCredit()
        assertEquals(OnboardingStep.READY, model.step)
        assertEquals(100, model.state.value.welcomeCreditCents)
        model.leaveReady()
        assertEquals(OnboardingEnd("nadi", finished = true), done)
    }

    @Test
    fun aStartHalfwayGoesOnFromWhatIsStillToDo() = runTest {
        // The plan was started earlier, and how the AI runs was not chosen yet.
        api.plan = Nadi2Result.Success(paid)
        val model = model(withBilling = true)
        assertEquals(OnboardingStep.AI, model.step)
        assertEquals(listOf(OnboardingStep.AI, OnboardingStep.MODEL, OnboardingStep.CREDIT, OnboardingStep.READY), model.state.value.parts)
        model.decideLater()
        assertEquals(OnboardingEnd("nadi", finished = true), done)
    }

    @Test
    fun theModelANewWorkspaceStartsOnComesFirst() = runTest {
        newcomer = Nadi2Result.Success(Newcomer(needsModel = true, billing = true, credits = true))
        api.plan = Nadi2Result.Success(paid.copy(starterModel = StarterModel("anthropic", "sonnet")))
        val model = model(withBilling = true)
        assertEquals(OnboardingStep.AI, model.step)
        model.useCredit()
        assertEquals(listOf("sonnet", "opus"), model.state.value.models!!.map { it.id })
        assertEquals("sonnet", model.state.value.model?.id)
        assertEquals("sonnet", model.state.value.starter?.id)
    }

    @Test
    fun modelsThatCouldNotBeReadCanBeAskedForAgain() = runTest {
        newcomer = Nadi2Result.Success(Newcomer(needsModel = true, billing = true, credits = true))
        api.plan = Nadi2Result.Success(paid)
        val read = roles.options
        roles.options = Nadi2Result.Failure(Nadi2Error.Network("x"))
        val model = model(withBilling = true)
        model.useCredit()
        assertNull(model.state.value.models)
        assertIs<Nadi2Error.Network>(model.state.value.error)
        roles.options = read
        model.loadModels()
        assertEquals(2, model.state.value.models?.size)
    }

    @Test
    fun aConnectionThatCannotRunTheMainModelKeepsAsking() = runTest {
        newcomer = Nadi2Result.Success(Newcomer(needsModel = true, billing = true, credits = true))
        api.plan = Nadi2Result.Success(paid)
        val model = model(withBilling = true)
        model.providerConnected()
        assertEquals(OnboardingStep.AI, model.step)
        assertTrue(model.state.value.cannotRunMain)
        api.plan = Nadi2Result.Success(paid.copy(modelChoicePending = false))
        model.providerConnected()
        assertEquals(OnboardingStep.CREDIT, model.step)
    }

    @Test
    fun creditIsPaidForInTheBrowserOrInTheStore() = runTest {
        newcomer = Nadi2Result.Success(Newcomer(needsModel = true, billing = true, credits = true))
        api.plan = Nadi2Result.Success(paid)
        val mac = model(withBilling = true)
        mac.useCredit()
        mac.confirmModel()
        mac.addCredit(20)
        assertEquals(1, opened.size)
        assertEquals(OnboardingStep.READY, mac.step)
        val store = FakeStore(PurchaseOutcome.Cancelled)
        val phone = model(PlanSale.Store(store), withBilling = true)
        phone.useCredit()
        phone.confirmModel()
        assertEquals(listOf(5, 20), phone.state.value.credit.packs?.map { it.dollars })
        phone.addCredit(20)
        assertEquals(OnboardingStep.CREDIT, phone.step)
        store.outcome = PurchaseOutcome.Bought(StorePurchase("c1", "jws"))
        phone.addCredit(20)
        assertEquals(OnboardingStep.READY, phone.step)
        assertEquals(1, opened.size)
    }

    @Test
    fun aPlanThatEndedOrWasNotPaidIsPutRightFirst() = runTest {
        newcomer = Nadi2Result.Success(Newcomer(needsModel = false, billing = true, credits = true))
        // Unpaid: a new subscription beside it would bill twice, so only its own page is offered.
        api.plan = Nadi2Result.Success(noPlan.copy(state = "unpaid", hasCustomer = true, freePlanOffered = false))
        val unpaid = model(withBilling = true)
        assertEquals(OnboardingStep.PLAN, unpaid.step)
        assertEquals(emptyList(), unpaid.state.value.offers)
        unpaid.manageBilling()
        assertEquals(1, opened.size)
        assertTrue(unpaid.state.value.paying)
        api.refreshed = paid.copy(modelChoicePending = false)
        unpaid.checkPayment()
        assertEquals(OnboardingEnd(null, finished = true), done?.copy(botId = null))
        // Ended: it can also be bought again.
        api.plan = Nadi2Result.Success(noPlan.copy(state = "canceled", hasCustomer = true, freePlanOffered = false, lapsed = true))
        val ended = model(withBilling = true)
        assertEquals(listOf(PlanChoice.MONTHLY, PlanChoice.YEARLY), ended.state.value.offers.map { it.choice })
        assertEquals(true, ended.state.value.plan?.fixableOnTheWeb)
    }

    @Test
    fun aMemberIsToldTheOwnerChooses() = runTest {
        newcomer = Nadi2Result.Success(Newcomer(needsModel = false, billing = true, credits = true))
        api.plan = Nadi2Result.Success(noPlan.copy(canManage = false))
        val model = model(withBilling = true)
        assertEquals(OnboardingStep.PLAN, model.step)
        assertEquals(emptyList(), model.state.value.offers)
        assertNull(done)
        api.refreshed = noPlan.copy(canManage = false, access = true, state = "active")
        model.checkPayment()
        assertEquals(true, done?.finished)
    }

    @Test
    fun aFirstBotThatCouldNotBeMadeCanBeTriedAgainOrLeft() = runTest {
        api.firstBot = Nadi2Result.Failure(Nadi2Error.Http(500, "x"))
        val model = model()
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

    @Test
    fun creditIsPaidForWithThePlan() = runTest {
        api.plan = Nadi2Result.Success(noPlan.copy(freePlanOffered = false, lastInterval = "year"))
        val model = model(withBilling = true)
        // The plan it had before is offered first.
        assertEquals(PlanChoice.YEARLY, model.state.value.choice)
        model.setAddsCredit(true)
        model.setCreditDollars(null)
        model.confirmPlan()
        assertFalse("checkout" in api.calls)
        model.setCreditDollars(50)
        model.confirmPlan()
        assertTrue("checkout 50" in api.calls)
        model.setAddsCredit(false)
        model.confirmPlan()
        assertTrue("checkout" in api.calls)
    }

    @Test
    fun freeStartsBeforeItsCreditIsPaidFor() = runTest {
        val model = model(withBilling = true)
        model.setAddsCredit(true)
        model.confirmPlan()
        assertTrue("free" in api.calls)
        assertEquals(listOf("add 20"), billing.done)
        assertEquals(OnboardingStep.AI, model.step)
    }

    @Test
    fun anOlderServerSellsNoCreditWithThePlan() = runTest {
        routes = ServerRoute.entries.toSet() - ServerRoute.END_TRIAL
        val model = model(withBilling = true)
        model.setAddsCredit(true)
        assertFalse(model.state.value.withCredit)
        api.plan = Nadi2Result.Success(noPlan)
        assertFalse(model.state.value.sellsCreditToo)
    }

    @Test
    fun anInvitationLeadsToTheOrganizationThatSentIt() = runTest {
        val invitation = OrganizationInvitation("i1", "Rahman Studio")
        val joined = mutableListOf<String>()
        val model = OnboardingViewModel(
            api, { newcomer }, { routes }, PlanSale.Browser, openUrl = { opened += it }, onDone = { done = it },
            loadInvitations = { listOf(invitation) }, join = { joined += it.id; Nadi2Result.Success(Unit) }, scope = TestScope(UnconfinedTestDispatcher(testScheduler)), signedInAs = { signedIn },
        )
        assertEquals(listOf(invitation), model.state.value.invitations)
        model.acceptInvitation(invitation)
        assertEquals(listOf("i1"), joined)
        // The person's own workspace still has to be set up, so it is asked again.
        assertEquals(OnboardingEnd(null, finished = false), done)
    }

    @Test
    fun joiningIsSentOnceAndARefusalStaysWithItsInvitation() = runTest {
        val invitation = OrganizationInvitation("i1", "Rahman Studio")
        val answers = Channel<Nadi2Result<Unit>>(Channel.UNLIMITED)
        var asked = 0
        val model = OnboardingViewModel(
            api, { newcomer }, { routes }, PlanSale.Browser, openUrl = { opened += it }, onDone = { done = it },
            loadInvitations = { listOf(invitation) }, join = { asked++; answers.receive() }, scope = TestScope(UnconfinedTestDispatcher(testScheduler)), signedInAs = { signedIn },
        )
        model.acceptInvitation(invitation)
        model.acceptInvitation(invitation)
        assertEquals(1, asked)
        assertEquals("i1", model.state.value.joining)
        val refusal = Nadi2Error.Http(409, "server words", "JOIN_TRY_AGAIN")
        answers.send(Nadi2Result.Failure(refusal))
        assertEquals(mapOf("i1" to refusal), model.state.value.notJoined)
        assertNull(model.state.value.joining)
        assertNull(model.state.value.error)
        model.acceptInvitation(invitation)
        assertEquals(emptyMap(), model.state.value.notJoined)
        // What has nothing to do with the organization is said where it always was.
        answers.send(Nadi2Result.Failure(Nadi2Error.Network("down")))
        assertEquals(emptyMap(), model.state.value.notJoined)
        assertEquals(Nadi2Error.Network("down"), model.state.value.error)
        assertEquals(2, asked)
    }
}
