package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.onboarding.OnboardingApi
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.PlanStore
import com.nadi2.client.data.onboarding.PurchaseOutcome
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
enum class OnboardingStep { SURVEY, PLAN, AI, FIRST_BOT }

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

    /** Nowhere, so only Free can be chosen. */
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
    /** "Nadi Bot Credit" can run the AI. */
    val creditOffered: Boolean = false,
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
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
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
            if (me.needsSurvey && ServerRoute.SURVEY in routes) show(OnboardingStep.SURVEY) else choosePlanIfNeeded()
        }
    }

    private fun show(step: OnboardingStep) {
        asked = true
        mutableState.update { it.copy(step = step, busy = false, error = null, notice = null) }
    }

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
        if (newcomer.billing && ServerRoute.PLAN in routes) {
            plan = api.plan().getOrNull()
            if (plan?.choosing == true) {
                readPlans()
                if (state.value.offers.isNotEmpty() || state.value.plansMissing) return show(OnboardingStep.PLAN)
            }
        }
        askAboutAi()
    }

    fun loadPlans() = work { readPlans() }

    private suspend fun readPlans() {
        val plan = plan ?: return
        val free = listOfNotNull(PlanOffer(PlanChoice.FREE).takeIf { plan.freePlanOffered && ServerRoute.START_FREE in routes })
        val (sold, missing) = paidOffers(plan, sale, routes)
        val offers = free + sold
        mutableState.update { it.copy(offers = offers, plansMissing = missing, choice = it.choice ?: offers.firstOrNull()?.choice) }
    }

    fun choosePlan(choice: PlanChoice) {
        if (!state.value.busy) mutableState.update { it.copy(choice = choice, paying = false, notice = null, error = null) }
    }

    /** Starts what is chosen: Free at once, a paid plan in the store or the browser. */
    fun confirmPlan() = work {
        val interval = (state.value.choice ?: return@work).interval
        when {
            interval == null -> planAnswered(api.startFree())
            sale is PlanSale.Store -> buy(sale, interval)
            else -> when (val page = api.checkout(interval)) {
                is Nadi2Result.Failure -> fail(page.error)
                is Nadi2Result.Success -> {
                    mutableState.update { it.copy(paying = true) }
                    openUrl(page.value)
                }
            }
        }
    }

    private suspend fun buy(sale: PlanSale.Store, interval: PlanInterval) {
        val account = when (val token = api.storeAccountToken()) {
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
            if (answer.value.access) askAboutAi() else Unit
        }
    }

    // ---- AI ----

    private suspend fun askAboutAi() {
        if (!newcomer.needsModel && plan?.modelChoicePending != true) return finish()
        mutableState.update { it.copy(creditOffered = newcomer.credits && ServerRoute.USE_CREDIT in routes) }
        show(OnboardingStep.AI)
    }

    fun providerConnected() = work { finish() }

    fun useCredit() = work {
        when (val answer = api.useCredit()) {
            is Nadi2Result.Failure -> fail(answer.error)
            is Nadi2Result.Success -> finish()
        }
    }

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
