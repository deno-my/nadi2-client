package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.billing.BillingApi
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.models.ModelRole
import com.nadi2.client.data.models.ModelRolesApi
import com.nadi2.client.data.onboarding.OnboardingApi
import com.nadi2.client.data.onboarding.OrganizationInvitation
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.PlanStore
import com.nadi2.client.data.onboarding.PurchaseOutcome
import com.nadi2.client.data.onboarding.StoreCredit
import com.nadi2.client.data.onboarding.StorePlan
import com.nadi2.client.data.onboarding.StorePurchase
import com.nadi2.client.data.onboarding.SurveyAnswers
import com.nadi2.client.data.onboarding.SurveyUse
import com.nadi2.client.data.onboarding.TeamSize
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The steps of a new account, in order. */
enum class OnboardingStep {
    SURVEY, PLAN, AI,

    /** The main model, of those credit runs. */
    MODEL,

    /** More credit, which may be skipped. */
    CREDIT, READY, FIRST_BOT,
}

/** The credit a new account can add: what it has, and the amounts for sale. */
data class CreditOffer(
    val balanceUsd: Double? = null,
    val feeBps: Int = 0,
    /** The store's amounts; null while they load. A computer takes any amount instead. */
    val packs: List<StoreCredit>? = null,
)

/** What the account says it still needs (`GET /me`). */
data class Newcomer(val needsSurvey: Boolean, val needsModel: Boolean, val billing: Boolean, val credits: Boolean)

/** [botId] is the chat to open. Not [finished] means the server could not be asked, so the next start asks again. */
data class OnboardingEnd(val botId: String?, val finished: Boolean)

/** Where this app sells a plan. */
sealed interface PlanSale {
    /** A computer: the payment page opens in the browser. */
    data object Browser : PlanSale

    /** An iPhone: the App Store. */
    class Store(val store: PlanStore) : PlanSale {
        /** A purchase went through on a workspace that had a plan already, and the person was not told yet that both bill. */
        val twoPlans = MutableStateFlow(false)
    }

    /** Nowhere, so there is no plan to choose. */
    data object None : PlanSale
}

enum class PlanChoice(val interval: PlanInterval?) { FREE(null), MONTHLY(PlanInterval.MONTH), YEARLY(PlanInterval.YEAR) }

/** A plan to pick. Free has no [price]. */
data class PlanOffer(val choice: PlanChoice, val price: String? = null, val monthsFree: Int = 0)

enum class PlanNotice { WAITING_FOR_APPROVAL, NOTHING_TO_RESTORE }

@Immutable
data class OnboardingUiState(
    /** Null while the server is asked what the account needs, and once there is nothing left. */
    val step: OnboardingStep? = null,
    val use: SurveyUse? = null,
    val teamSize: TeamSize? = null,
    val offers: List<PlanOffer> = emptyList(),
    val choice: PlanChoice? = null,
    /** The store did not give its prices. */
    val plansMissing: Boolean = false,
    /** The payment page is open in the browser. */
    val paying: Boolean = false,
    val notice: PlanNotice? = null,
    /** What the plan page is about when it is not a first plan. */
    val plan: PlanStatus? = null,
    /** The steps this account goes through, for the bar over them. */
    val parts: List<OnboardingStep> = emptyList(),
    /** The models credit runs, the one a new workspace starts on first; null while they load. */
    val models: List<ModelChoice>? = null,
    val starter: ModelChoice? = null,
    val model: ModelChoice? = null,
    val credit: CreditOffer = CreditOffer(),
    val welcomeCreditCents: Int? = null,
    /** What was connected cannot run the main model. */
    val cannotRunMain: Boolean = false,
    /** "Nadi Bot Credit" can run the AI. */
    val creditOffered: Boolean = false,
    /** Credit can be paid for together with the plan, in the browser. */
    val sellsCreditToo: Boolean = false,
    /** The person wants credit with the plan: so many dollars, null while the amount typed is not one the server sells. */
    val addsCredit: Boolean = false,
    val creditDollars: Int? = USUAL_AMOUNT,
    val invitations: List<OrganizationInvitation> = emptyList(),
    val busy: Boolean = false,
    val error: Nadi2Error? = null,
)

/**
 * Takes a new account through the survey, the plan, how its AI runs, and the first bot. A step the
 * account does not need, or the server has no route for, is left out, so nobody is kept on a page
 * that cannot be finished.
 */
class OnboardingViewModel(
    private val api: OnboardingApi,
    private val loadNewcomer: suspend () -> Nadi2Result<Newcomer>,
    private val loadRoutes: suspend () -> Set<ServerRoute>?,
    private val sale: PlanSale,
    private val openUrl: (String) -> Unit,
    private val onDone: (OnboardingEnd) -> Unit,
    /** Opens the page to manage a plan, and pays for credit. */
    private val billing: BillingApi? = null,
    private val modelRoles: ModelRolesApi? = null,
    private val loadBalance: suspend () -> Double? = { null },
    private val loadInvitations: suspend () -> List<OrganizationInvitation> = { emptyList() },
    /** Joins an organization and opens its space. */
    private val join: suspend (OrganizationInvitation) -> Nadi2Result<Unit> = { Nadi2Result.Success(Unit) },
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** Who is signed in, and the organization in use: a store purchase is only ever tied to theirs. */
    signedInAs: () -> Any?,
) : ViewModel(scope) {
    private val storeAccount = StoreAccount(api, signedInAs)
    private val mutableState = MutableStateFlow(OnboardingUiState())

    val state: StateFlow<OnboardingUiState> = mutableState.asStateFlow()

    val source = TextFieldState()
    val reason = TextFieldState()

    private lateinit var newcomer: Newcomer
    private var routes: Set<ServerRoute> = emptySet()
    private var plan: PlanStatus? = null

    /** A step was shown, so this is a new account, which gets its first bot. */
    private var asked = false

    init {
        scope.launch {
            // Nobody waits long for this: the app opens, and the next start asks again.
            val (me, routes) = withTimeoutOrNull(CHECK_WAIT) { loadNewcomer().getOrNull() to loadRoutes() } ?: (null to null)
            if (me == null || routes == null) return@launch onDone(OnboardingEnd(null, finished = false))
            newcomer = me
            this@OnboardingViewModel.routes = routes
            // Read before the survey, as the bar over it counts what the plan leaves to do.
            if (me.billing && ServerRoute.PLAN in routes) plan = api.plan().getOrNull()
            countParts()
            if (me.needsSurvey && ServerRoute.SURVEY in routes) show(OnboardingStep.SURVEY) else choosePlanIfNeeded()
        }
    }

    private fun show(step: OnboardingStep) {
        asked = true
        mutableState.update { it.copy(step = step, busy = false, error = null, notice = null, cannotRunMain = false) }
    }

    /** The owner still chooses how the AI runs, or will once there is a plan. */
    private val settingUp: Boolean get() = plan?.let { it.modelChoicePending || (!it.access && it.canManage) } == true

    private val sellsCredit: Boolean
        get() = plan?.let { it.canManage && it.creditPurchasesEnabled } == true && billing != null && when (sale) {
            is PlanSale.Store -> plan?.storePurchasesEnabled == true && ServerRoute.STORE_PURCHASE in routes
            PlanSale.Browser -> ServerRoute.ADD_CREDIT in routes
            PlanSale.None -> false
        }

    private fun countParts() {
        val parts = buildList {
            if (newcomer.needsSurvey && ServerRoute.SURVEY in routes) add(OnboardingStep.SURVEY)
            if (settingUp || newcomer.needsModel) add(OnboardingStep.AI)
            if (choosesModel) add(OnboardingStep.MODEL)
            if (settingUp && sellsCredit) add(OnboardingStep.CREDIT)
            if (settingUp) add(OnboardingStep.READY)
        }
        mutableState.update { it.copy(parts = parts) }
    }

    private val choosesModel: Boolean get() = (settingUp || newcomer.needsModel) && newcomer.credits && modelRoles != null && ServerRoute.MODEL_ROLES in routes

    // ---- survey ----

    fun chooseUse(use: SurveyUse) = mutableState.update { it.copy(use = use) }

    fun chooseTeam(size: TeamSize) = mutableState.update { it.copy(teamSize = size) }

    /** The answers help the product, not the person, so a failure to save them does not stop anyone. */
    fun continueSurvey() = work {
        api.saveSurvey(SurveyAnswers(state.value.use, state.value.teamSize, source.text.toString(), reason.text.toString()))
        choosePlanIfNeeded()
    }

    // ---- plan ----

    private suspend fun choosePlanIfNeeded() {
        // It could not be read before the survey, or the survey took a while.
        if (newcomer.billing && ServerRoute.PLAN in routes) api.plan().getOrNull()?.let { plan = it }
        val plan = plan
        if (plan != null && !plan.access) {
            val invitations = if (ServerRoute.INVITATIONS in routes) loadInvitations() else emptyList()
            mutableState.update { it.copy(plan = plan, invitations = invitations) }
            readPlans()
            // Nobody is kept on a page with nothing to do on it.
            val waits = !plan.canManage || plan.soldByStore || canManageBilling(plan) || invitations.isNotEmpty()
            if (waits || state.value.offers.isNotEmpty() || state.value.plansMissing) return show(OnboardingStep.PLAN)
        }
        askAboutAi()
    }

    private fun canManageBilling(plan: PlanStatus) = plan.fixableOnTheWeb && billing != null && ServerRoute.BILLING_PORTAL in routes

    /** Opens the page with the card and the invoices, or the store's own. */
    fun manageBilling() = work {
        val plan = plan ?: return@work
        if (plan.subscriptionStore == "app_store" && sale is PlanSale.Store) {
            mutableState.update { it.copy(paying = true) }
            return@work openUrl(APPLE_SUBSCRIPTIONS)
        }
        if (!canManageBilling(plan)) return@work
        when (val page = billing?.portal() ?: return@work) {
            is Nadi2Result.Failure -> fail(page.error)
            is Nadi2Result.Success -> {
                mutableState.update { it.copy(paying = true) }
                openUrl(page.value)
            }
        }
    }

    fun loadPlans() = work { readPlans() }

    private suspend fun readPlans() {
        val plan = plan ?: return
        if (!plan.canManage || plan.resumable || plan.soldByStore) return mutableState.update { it.copy(offers = emptyList(), plansMissing = false, choice = null) }
        // A phone sells only the paid plans. A workspace already on Free has access and never gets here.
        val free = listOfNotNull(PlanOffer(PlanChoice.FREE).takeIf { sale is PlanSale.Browser && plan.freePlanOffered && ServerRoute.START_FREE in routes })
        val (sold, missing) = paidOffers(plan, sale, routes)
        val offers = free + sold
        mutableState.update { it.copy(offers = offers, plansMissing = missing, choice = it.choice ?: offers.first(plan)?.choice, sellsCreditToo = sellsCreditToo(plan, sale, routes)) }
        if (sold.isNotEmpty()) prepareToBuy()
    }

    /** Asks for the store account now, so that a tap to pay goes straight to the store. The tap asks again if this fails. */
    private fun prepareToBuy() {
        if (sale is PlanSale.Store) scope.launch { storeAccount.token() }
    }

    fun setAddsCredit(adds: Boolean) = mutableState.update { it.copy(addsCredit = adds, creditDollars = USUAL_AMOUNT) }

    fun setCreditDollars(dollars: Int?) = mutableState.update { it.copy(creditDollars = dollars) }

    /** Goes to an organization that invited the person, whose owner may pay for the plan. */
    fun acceptInvitation(invitation: OrganizationInvitation) = work {
        when (val joined = join(invitation)) {
            is Nadi2Result.Failure -> fail(joined.error)
            // The person's own workspace still has no plan, so the next start looks again.
            is Nadi2Result.Success -> onDone(OnboardingEnd(null, finished = false))
        }
    }

    fun choosePlan(choice: PlanChoice) {
        if (!state.value.busy) mutableState.update { it.copy(choice = choice, paying = false, notice = null, error = null) }
    }

    /** Starts what is chosen: Free at once, a paid plan in the store or the browser. */
    fun confirmPlan() = work {
        val interval = (state.value.choice ?: return@work).interval
        val credit = state.value.creditWithPlan
        if (state.value.withCredit && credit == null) return@work
        when {
            interval == null -> planAnswered(startFree(credit))
            sale is PlanSale.Store -> buy(sale, interval)
            else -> when (val page = api.checkout(interval, credit)) {
                is Nadi2Result.Failure -> fail(page.error)
                is Nadi2Result.Success -> {
                    mutableState.update { it.copy(paying = true) }
                    openUrl(page.value)
                }
            }
        }
    }

    /** Free starts at once. The credit chosen with it is paid for on a page that may also be left, which changes nothing about Free. */
    private suspend fun startFree(credit: Int?): Nadi2Result<PlanStatus> {
        val answer = api.startFree()
        if (answer is Nadi2Result.Success && credit != null) (billing?.addCredit(credit) as? Nadi2Result.Success)?.let { openUrl(it.value) }
        return answer
    }

    private suspend fun buy(sale: PlanSale.Store, interval: PlanInterval) {
        val account = when (val token = storeAccount.token()) {
            is Nadi2Result.Failure -> return fail(token.error)
            is Nadi2Result.Success -> token.value
        }
        when (val outcome = sale.store.buy(interval, account)) {
            is PurchaseOutcome.Bought -> planAnswered(deliverPurchase(api, sale, outcome.purchase))
            PurchaseOutcome.Pending -> mutableState.update { it.copy(notice = PlanNotice.WAITING_FOR_APPROVAL) }
            PurchaseOutcome.Cancelled -> Unit
            PurchaseOutcome.Failed -> fail(Nadi2Error.Unexpected(""))
        }
    }

    fun restorePurchases() = work {
        if (sale !is PlanSale.Store) return@work
        val owned = sale.store.restore()
        if (owned.isEmpty()) mutableState.update { it.copy(notice = PlanNotice.NOTHING_TO_RESTORE) }
        for (purchase in owned) {
            planAnswered(deliverPurchase(api, sale, purchase))
            if (state.value.step != OnboardingStep.PLAN) return@work
        }
    }

    /** Asks whether the plan has started, as when the person comes back from the browser or the store told the app by itself. */
    fun checkPayment() {
        if (state.value.step != OnboardingStep.PLAN) return
        work {
            val status = if (ServerRoute.REFRESH_PLAN in routes) api.refreshPlan() else api.plan()
            if (status is Nadi2Result.Failure || status.getOrNull()?.access == true) planAnswered(status)
        }
    }

    private suspend fun planAnswered(answer: Nadi2Result<PlanStatus>) = when (answer) {
        is Nadi2Result.Failure -> fail(answer.error)
        is Nadi2Result.Success -> {
            plan = answer.value
            mutableState.update { it.copy(plan = answer.value) }
            if (answer.value.access) askAboutAi() else Unit
        }
    }

    // ---- AI ----

    private suspend fun askAboutAi() {
        countParts()
        if (!newcomer.needsModel && plan?.modelChoicePending != true) return finish()
        mutableState.update { it.copy(creditOffered = newcomer.credits && ServerRoute.USE_CREDIT in routes) }
        show(OnboardingStep.AI)
    }

    /** A connection that cannot run the main model leaves the choice open, and going on would only bring the owner back here. */
    fun providerConnected() = work {
        val asked = plan?.modelChoicePending == true
        api.takeIf { asked }?.plan()?.getOrNull()?.let { plan = it }
        if (asked && plan?.modelChoicePending == true) return@work mutableState.update { it.copy(cannotRunMain = true) }
        modelChosen(asked)
    }

    /** To the models credit runs, or with an older server straight to the one it starts on. */
    fun useCredit() = work {
        if (choosesModel) {
            show(OnboardingStep.MODEL)
            mutableState.update { it.copy(busy = true) }
            return@work readModels()
        }
        val asked = plan?.modelChoicePending == true
        when (val answer = api.useCredit()) {
            is Nadi2Result.Failure -> fail(answer.error)
            is Nadi2Result.Success -> modelChosen(asked)
        }
    }

    fun loadModels() = work { readModels() }

    private suspend fun readModels() {
        val roles = modelRoles ?: return
        if (state.value.models != null) return
        when (val answer = roles.options(ModelRole.MAIN)) {
            is Nadi2Result.Failure -> fail(answer.error)
            is Nadi2Result.Success -> {
                val credit = answer.value.filter { it.creditOfferingId != null }
                val starter = plan?.starterModel?.let { first -> credit.firstOrNull { it.provider == first.provider && it.id == first.modelId } }
                val models = listOfNotNull(starter) + credit.filter { it !== starter }
                mutableState.update { it.copy(models = models, starter = starter, model = models.firstOrNull()) }
            }
        }
    }

    fun chooseModel(model: ModelChoice) {
        if (!state.value.busy) mutableState.update { it.copy(model = model, error = null) }
    }

    fun confirmModel() = work {
        val chosen = state.value.model ?: return@work
        val asked = plan?.modelChoicePending == true
        val main = BotModel(chosen.provider, chosen.id, creditOfferingId = chosen.creditOfferingId)
        when (val saved = modelRoles?.save(ModelRole.MAIN, BotModels(null), BotModels(main)) ?: return@work) {
            is Nadi2Result.Failure -> fail(saved.error)
            is Nadi2Result.Success -> modelChosen(asked)
        }
    }

    /** Back to how the AI runs. */
    fun back() {
        if (state.value.step == OnboardingStep.MODEL && !state.value.busy) show(OnboardingStep.AI)
    }

    /** The AI can run. An owner who was asked how is then offered credit, and told all is ready. */
    private suspend fun modelChosen(asked: Boolean) {
        if (!asked) return finish()
        // The welcome credit may have arrived with the choice.
        api.plan().getOrNull()?.let { plan = it }
        if (!sellsCredit) return ready()
        mutableState.update { it.copy(credit = CreditOffer(loadBalance(), plan?.processingFeeBps ?: 0)) }
        show(OnboardingStep.CREDIT)
        readPacks()
    }

    private suspend fun readPacks() {
        val store = (sale as? PlanSale.Store)?.store ?: return
        prepareToBuy()
        mutableState.update { it.copy(credit = it.credit.copy(packs = null)) }
        val packs = store.credits()
        mutableState.update { it.copy(credit = it.credit.copy(packs = packs)) }
    }

    fun loadPacks() = work { readPacks() }

    /** Pays for [dollars] of credit. In the browser the page to pay on opens and the steps go on without waiting. */
    fun addCredit(dollars: Int) = work {
        if (sale !is PlanSale.Store) {
            when (val page = billing?.addCredit(dollars) ?: return@work) {
                is Nadi2Result.Failure -> fail(page.error)
                is Nadi2Result.Success -> {
                    openUrl(page.value)
                    ready()
                }
            }
            return@work
        }
        val account = when (val token = storeAccount.token()) {
            is Nadi2Result.Failure -> return@work fail(token.error)
            is Nadi2Result.Success -> token.value
        }
        when (val outcome = sale.store.buyCredit(dollars, account)) {
            is PurchaseOutcome.Bought -> when (val delivered = deliverPurchase(api, sale, outcome.purchase)) {
                is Nadi2Result.Failure -> fail(delivered.error)
                is Nadi2Result.Success -> ready()
            }
            PurchaseOutcome.Pending -> mutableState.update { it.copy(notice = PlanNotice.WAITING_FOR_APPROVAL) }
            PurchaseOutcome.Cancelled -> Unit
            PurchaseOutcome.Failed -> fail(Nadi2Error.Unexpected(""))
        }
    }

    fun skipCredit() {
        if (!state.value.busy) ready()
    }

    private fun ready() {
        mutableState.update { it.copy(welcomeCreditCents = plan?.welcomeCreditCents) }
        show(OnboardingStep.READY)
    }

    fun leaveReady() = work { finish() }

    fun decideLater() = work {
        if (ServerRoute.DECIDE_LATER in routes) api.decideLater()
        finish()
    }

    // ---- first bot ----

    fun makeFirstBot() = work { finish() }

    fun leaveFirstBot() = onDone(OnboardingEnd(null, finished = true))

    private suspend fun finish() {
        if (!asked || ServerRoute.FIRST_BOT !in routes) return onDone(OnboardingEnd(null, finished = true))
        mutableState.update { it.copy(step = OnboardingStep.FIRST_BOT) }
        when (val bot = api.firstBot()) {
            is Nadi2Result.Failure -> fail(bot.error)
            is Nadi2Result.Success -> onDone(OnboardingEnd(bot.value, finished = true))
        }
    }

    private fun fail(error: Nadi2Error) = mutableState.update { it.copy(error = error) }

    /** One thing at a time: a press while something is under way does nothing. */
    private fun work(block: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, error = null, notice = null) }
        scope.launch {
            block()
            mutableState.update { it.copy(busy = false) }
        }
    }

}

/** The paid plans this app can sell. [missing] means the store should have them but did not give its prices. */
internal data class PaidOffers(val offers: List<PlanOffer>, val missing: Boolean)

/** Both paid plans with their prices, from the device's store or, on a computer, from the server; none where this app sells nothing. */
internal suspend fun paidOffers(plan: PlanStatus, sale: PlanSale, routes: Set<ServerRoute>): PaidOffers {
    val storeSells = sale is PlanSale.Store && plan.storePurchasesEnabled && ServerRoute.STORE_PURCHASE in routes
    val paid: List<StorePlan> = when {
        sale is PlanSale.Store && storeSells -> sale.store.plans()
        sale is PlanSale.Browser && ServerRoute.CHECKOUT in routes -> plan.subscriptionPrices?.let {
            listOf(StorePlan(PlanInterval.MONTH, priceText(it.month), it.month / 100.0), StorePlan(PlanInterval.YEAR, priceText(it.year), it.year / 100.0))
        }.orEmpty()
        else -> emptyList()
    }
    val month = paid.firstOrNull { it.interval == PlanInterval.MONTH }
    val year = paid.firstOrNull { it.interval == PlanInterval.YEAR }
    val sold = if (month == null || year == null) emptyList() else listOf(
        PlanOffer(PlanChoice.MONTHLY, month.price),
        PlanOffer(PlanChoice.YEARLY, year.price, monthsFree = (12 - year.amount / month.amount + 0.01).toInt().coerceAtLeast(0)),
    )
    return PaidOffers(sold, missing = storeSells && sold.isEmpty())
}

/** What to offer first: the plan the workspace had before, or the first one. */
internal fun List<PlanOffer>.first(plan: PlanStatus): PlanOffer? =
    if (firstOrNull()?.choice == PlanChoice.FREE) first() else firstOrNull { it.choice.interval?.wire == plan.lastInterval } ?: firstOrNull()

/** The plan's payment page in the browser can also charge for credit. */
internal fun sellsCreditToo(plan: PlanStatus, sale: PlanSale, routes: Set<ServerRoute>): Boolean = sale is PlanSale.Browser && plan.creditPurchasesEnabled && ServerRoute.END_TRIAL in routes

internal val OnboardingUiState.withCredit: Boolean get() = sellsCreditToo && addsCredit

/** The dollars of credit to pay for with the plan; null for none, and while the amount is not one the server sells. */
internal val OnboardingUiState.creditWithPlan: Int? get() = creditDollars.takeIf { withCredit }

/** "$5" for 500 cents, "$5.50" for 550. */
internal fun priceText(cents: Int): String = if (cents % 100 == 0) "$${cents / 100}" else "$${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"

/** How long a start waits to learn whether the account is new. */
private val CHECK_WAIT = 8.seconds

/**
 * Hands a store [purchase] to the server, and takes it off the store's queue once the server has
 * it or will never take it. One the server could not check stays, and the store offers it again.
 */
suspend fun deliverPurchase(api: OnboardingApi, sale: PlanSale.Store, purchase: StorePurchase): Nadi2Result<PlanStatus> {
    val answer = api.storePurchase(purchase.signedTransaction)
    if (answer.getOrNull()?.doubleSubscription == true) sale.twoPlans.value = true
    val settled = when (answer) {
        is Nadi2Result.Success -> true
        is Nadi2Result.Failure -> (answer.error as? Nadi2Error.Http)?.code in FINAL_REFUSALS
    }
    if (settled) sale.store.finish(purchase.id)
    return answer
}

/** Refusals for what the purchase itself says, which sending it again cannot change. */
private val FINAL_REFUSALS = setOf("STORE_PURCHASE_OTHER_WORKSPACE", "STORE_PURCHASE_NO_TOKEN", "STORE_SUBSCRIPTION_ELSEWHERE", "STORE_PURCHASE_SANDBOX_NOT_ALLOWED")
