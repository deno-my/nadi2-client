package com.nadi2.client.ui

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How the workspace's plan stands, as far as the server says. */
enum class PlanStanding {
    ACTIVE,
    TRIAL,
    PAYMENT_FAILED,

    /** The subscription ended and nothing took its place, so the bots are paused. */
    ENDED,

    /** No subscription. The workspace may still have access, on Free or on a plan it was given; the server does not say which. */
    UNPAID,
}

val PlanStatus.standing: PlanStanding
    get() = when (state) {
        "active" -> PlanStanding.ACTIVE
        "trialing" -> PlanStanding.TRIAL
        "past_due", "unpaid", "paused" -> PlanStanding.PAYMENT_FAILED
        "canceled" -> if (access) PlanStanding.UNPAID else PlanStanding.ENDED
        else -> PlanStanding.UNPAID
    }

/** A subscription runs, so there is none to buy. */
private val PlanStatus.subscribed: Boolean get() = standing == PlanStanding.ACTIVE || standing == PlanStanding.TRIAL || standing == PlanStanding.PAYMENT_FAILED

@Immutable
data class BillingUiState(
    /** Null until it is loaded. */
    val plan: PlanStatus? = null,
    /** Null where the server sells no credit. */
    val balanceUsd: Double? = null,
    val error: Nadi2Error? = null,
    /** The server has no plans and no credit. */
    val unused: Boolean = false,
    /** The page to choose a paid plan is open. */
    val choosing: Boolean = false,
    /** The plans to buy and how buying goes, for the same cards a new account chooses from. */
    val plans: OnboardingUiState = OnboardingUiState(),
) {
    /** This person can buy a plan in this app, and the workspace has no subscription. */
    val canSubscribe: Boolean get() = plan?.let { it.canManage && !it.subscribed } == true && (plans.offers.isNotEmpty() || plans.plansMissing)
}

/** Settings' Billing: the plan, the credit left, and buying a paid plan in the browser or the store. */
class BillingViewModel(
    private val api: OnboardingApi,
    private val loadBalance: suspend () -> Nadi2Result<Double?>,
    private val loadRoutes: suspend () -> Set<ServerRoute>?,
    private val sale: PlanSale,
    private val openUrl: (String) -> Unit,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(BillingUiState())

    val state: StateFlow<BillingUiState> = mutableState.asStateFlow()

    private var routes: Set<ServerRoute>? = null

    /** The page opens, on the plan rather than on the plans to buy. */
    fun open() {
        back()
        load()
    }

    /** Reads everything again. */
    fun load() {
        scope.launch {
            val known = routes ?: loadRoutes()?.also { routes = it }
            when (val plan = api.plan()) {
                is Nadi2Result.Failure -> {
                    val unused = (plan.error as? Nadi2Error.Http)?.status == 404
                    mutableState.update { it.copy(unused = unused, error = plan.error.takeIf { !unused }) }
                }
                is Nadi2Result.Success -> {
                    val balance = loadBalance()
                    mutableState.update { it.copy(plan = plan.value, balanceUsd = (balance.getOrNull() ?: it.balanceUsd), error = (balance as? Nadi2Result.Failure)?.error, unused = false) }
                    // It started elsewhere, as when a store purchase arrived by itself: nothing is left to choose.
                    if (plan.value.subscribed) back()
                    readOffers(plan.value, known.orEmpty())
                }
            }
        }
    }

    private suspend fun readOffers(plan: PlanStatus, routes: Set<ServerRoute>) {
        if (!plan.canManage || plan.subscribed) return editPlans { it.copy(offers = emptyList(), plansMissing = false) }
        val (offers, missing) = paidOffers(plan, sale, routes)
        editPlans { it.copy(offers = offers, plansMissing = missing, choice = it.choice ?: offers.firstOrNull()?.choice) }
    }

    fun loadPlans() = work { readOffers(state.value.plan ?: return@work, routes.orEmpty()) }

    fun openPlans() = mutableState.update { if (it.canSubscribe) it.copy(choosing = true) else it }

    /** Back from the plans. False when they are not open. */
    fun back(): Boolean {
        if (!state.value.choosing) return false
        mutableState.update { it.copy(choosing = false, plans = it.plans.copy(paying = false, notice = null, error = null)) }
        return true
    }

    fun choosePlan(choice: PlanChoice) {
        if (!state.value.plans.busy) editPlans { it.copy(choice = choice, paying = false, notice = null, error = null) }
    }

    /** Opens the payment page in the browser, or the store's own purchase sheet. */
    fun subscribe() = work {
        val interval = state.value.plans.choice?.interval ?: return@work
        if (sale is PlanSale.Store) return@work buy(sale.store, interval)
        when (val page = api.checkout(interval)) {
            is Nadi2Result.Failure -> fail(page.error)
            is Nadi2Result.Success -> {
                editPlans { it.copy(paying = true) }
                openUrl(page.value)
            }
        }
    }

    private suspend fun buy(store: PlanStore, interval: PlanInterval) {
        val account = when (val token = api.storeAccountToken()) {
            is Nadi2Result.Failure -> return fail(token.error)
            is Nadi2Result.Success -> token.value
        }
        when (val outcome = store.buy(interval, account)) {
            is PurchaseOutcome.Bought -> answered(deliverPurchase(api, store, outcome.purchase))
            PurchaseOutcome.Pending -> editPlans { it.copy(notice = PlanNotice.WAITING_FOR_APPROVAL) }
            PurchaseOutcome.Cancelled -> Unit
            PurchaseOutcome.Failed -> fail(Nadi2Error.Unexpected(""))
        }
    }

    fun restorePurchases() = work {
        val store = (sale as? PlanSale.Store)?.store ?: return@work
        val owned = store.restore()
        if (owned.isEmpty()) editPlans { it.copy(notice = PlanNotice.NOTHING_TO_RESTORE) }
        for (purchase in owned) {
            answered(deliverPurchase(api, store, purchase))
            if (!state.value.choosing) return@work
        }
    }

    /** Asks whether the plan has started, as when the person comes back from the browser or a purchase arrived by itself. */
    fun checkPayment() = work {
        answered(if (ServerRoute.REFRESH_PLAN in routes.orEmpty()) api.refreshPlan() else api.plan())
    }

    /** A subscription that runs closes the plans. Any other answer leaves them as they are, since paying may still go on. */
    private suspend fun answered(answer: Nadi2Result<PlanStatus>) {
        when (answer) {
            is Nadi2Result.Failure -> fail(answer.error)
            is Nadi2Result.Success -> {
                mutableState.update { it.copy(plan = answer.value) }
                if (!answer.value.subscribed) return
                back()
                // A plan may come with credit.
                loadBalance().getOrNull()?.let { balance -> mutableState.update { it.copy(balanceUsd = balance) } }
            }
        }
    }

    private fun fail(error: Nadi2Error) = editPlans { it.copy(error = error) }

    private fun editPlans(change: (OnboardingUiState) -> OnboardingUiState) = mutableState.update { it.copy(plans = change(it.plans)) }

    /** One thing at a time: a press while something is under way does nothing. */
    private fun work(block: suspend () -> Unit) {
        if (state.value.plans.busy) return
        editPlans { it.copy(busy = true, error = null, notice = null) }
        scope.launch {
            block()
            editPlans { it.copy(busy = false) }
        }
    }
}
