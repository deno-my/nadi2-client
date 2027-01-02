package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.billing.BillingApi
import com.nadi2.client.data.billing.CancelReason
import com.nadi2.client.data.billing.CreditRow
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.billing.SwitchPreview
import com.nadi2.client.data.onboarding.OnboardingApi
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.PlanStore
import com.nadi2.client.data.onboarding.PurchaseOutcome
import com.nadi2.client.data.onboarding.StoreCredit
import com.nadi2.client.data.onboarding.StuckSubscription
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
    FREE,

    /** The workspace was given its plan. */
    GIVEN,

    /** No subscription, from a server that does not say more. */
    UNPAID,
}

val PlanStatus.standing: PlanStanding
    get() = when (state) {
        "active" -> PlanStanding.ACTIVE
        "trialing" -> PlanStanding.TRIAL
        "past_due", "unpaid", "paused" -> PlanStanding.PAYMENT_FAILED
        else -> when {
            complimentary -> PlanStanding.GIVEN
            freePlan -> PlanStanding.FREE
            state == "canceled" && !access -> PlanStanding.ENDED
            else -> PlanStanding.UNPAID
        }
    }

/** A subscription runs, so there is none to buy. */
internal val PlanStatus.subscribed: Boolean get() = standing == PlanStanding.ACTIVE || standing == PlanStanding.TRIAL || standing == PlanStanding.PAYMENT_FAILED

/** What Billing asks over its page. */
sealed interface BillingStep {
    /** [packs] are the store's amounts: null while they load. A computer takes any amount instead. */
    data class AddCredit(val packs: List<StoreCredit>? = null) : BillingStep

    /** [preview] is null in a trial, when nothing is charged yet. */
    data class Switch(val to: PlanInterval, val preview: SwitchPreview?) : BillingStep
    data object Cancel : BillingStep

    /** Switching has to wait for the plan to be resumed, or for its payment. */
    data object CannotSwitch : BillingStep

    /** Ending the trial today, which charges the card. */
    data object StartNow : BillingStep

    /** Ending a web subscription left unpaid beside the store's plan. */
    data object CancelWeb : BillingStep
}

/** Redeeming a credit code, on its own page over Billing. */
data class RedeemState(
    /** The credit code that waits for the account's address to be verified, with the code emailed to it. */
    val verifying: String? = null,
    val busy: Boolean = false,
    val error: Nadi2Error? = null,
    /** The credit that was added. */
    val addedCents: Int? = null,
)

/** Verifies the address of the account, which redeeming needs: emails a code, and signs in again with it. */
class AddressCheck(val send: suspend () -> Nadi2Result<Unit>, val verify: suspend (code: String, redeeming: String) -> Nadi2Result<Unit>)

/** The pages of Billing. */
enum class BillingPage { PLAN, PLANS, REDEEM }

@Immutable
data class BillingUiState(
    /** Null until it is loaded. */
    val plan: PlanStatus? = null,
    /** Null where the server sells no credit. */
    val balanceUsd: Double? = null,
    /** The newest changes of the credit; null where they cannot be read. */
    val transactions: List<CreditRow>? = null,
    /** Names the models in [transactions]. */
    val catalog: ModelCatalog? = null,
    val error: Nadi2Error? = null,
    /** The server has no plans and no credit. */
    val unused: Boolean = false,
    /** The page to choose a paid plan is open. */
    val choosing: Boolean = false,
    /** The plans to buy and how buying goes, for the same cards a new account chooses from. */
    val plans: OnboardingUiState = OnboardingUiState(),
    /** Null while its page is closed. */
    val redeem: RedeemState? = null,
    val routes: Set<ServerRoute> = emptySet(),
    /** This app buys in the device's store. */
    val soldInStore: Boolean = false,
    val step: BillingStep? = null,
    /** A change of the plan, or a payment for credit, is under way. */
    val busy: Boolean = false,
    /** The amount of credit being bought in the store. */
    val buyingCredit: Int? = null,
    /** Why the last change was refused. */
    val refused: Nadi2Error? = null,
    /** The card did not take the first charge, so the trial goes on. */
    val trialUncharged: Boolean = false,
    /** Someone else must approve the credit that was bought, such as a parent. */
    val creditPending: Boolean = false,
    /** A page to pay or manage on is open in the browser, so the plan and the credit are read again on coming back. */
    val inBrowser: Boolean = false,
) {
    val page: BillingPage get() = if (redeem != null) BillingPage.REDEEM else if (choosing) BillingPage.PLANS else BillingPage.PLAN

    val canRedeem: Boolean get() = plan?.canManage == true && balanceUsd != null && ServerRoute.REDEEM in routes

    /** This person can buy a plan in this app, and the workspace has no subscription and was given none. */
    val canSubscribe: Boolean get() = plan?.let { it.canManage && !it.subscribed && !it.complimentary } == true && (plans.offers.isNotEmpty() || plans.plansMissing)

    /** This account buys its own credit, and this app sells it. */
    val sellsCredit: Boolean get() = plan != null && plan.canManage && plan.creditPurchasesEnabled && if (soldInStore) plan.storePurchasesEnabled else ServerRoute.ADD_CREDIT in routes

    /** In the browser credit needs a plan that runs. The server takes the store's in every state, and it waits for one. */
    val canAddCredit: Boolean get() = sellsCredit && (soldInStore || plan?.access == true)

    /** The subscription was sold by the store this app buys in, or by the web for an app that pays in the browser. */
    val soldHere: Boolean get() = plan?.subscriptionStore.let { if (soldInStore) it == "app_store" else it == null || it == "web" }

    private val changeable: Boolean get() = plan != null && plan.canManage && plan.subscribed && soldHere

    /** The store's own page, or the payment provider's, with the card and the invoices. */
    val canManage: Boolean get() = changeable && (soldInStore || (ServerRoute.BILLING_PORTAL in routes && plan?.hasCustomer == true))
    val canCancel: Boolean get() = changeable && !soldInStore && ServerRoute.CANCEL_PLAN in routes

    /** The trial can end today, so that the plan and its credit start. */
    val canStartNow: Boolean get() = changeable && !soldInStore && plan?.canEndTrial == true && plan.billedEvery != null && ServerRoute.END_TRIAL in routes

    /** The unpaid web subscription beside the store's plan, which the owner can put right or end. */
    val stuckWeb: StuckSubscription? get() = plan?.takeIf { it.canManage && it.soldByStore }?.stuckWebSubscription

    /** The interval to switch to. While the last payment failed or the plan is ending, asking for it says what to settle first. */
    val switchTo: PlanInterval?
        get() = plan?.billedEvery?.takeIf { changeable && !soldInStore && ServerRoute.SWITCH_PLAN in routes }
            ?.let { if (it == PlanInterval.YEAR) PlanInterval.MONTH else PlanInterval.YEAR }
}

/** Settings' Billing: the plan, the credit, and paying for either in the browser or the store. */
class BillingViewModel(
    private val api: OnboardingApi,
    private val billing: BillingApi,
    private val loadBalance: suspend () -> Nadi2Result<Double?>,
    private val loadRoutes: suspend () -> Set<ServerRoute>?,
    private val sale: PlanSale,
    private val openUrl: (String) -> Unit,
    private val loadCatalog: suspend () -> ModelCatalog?,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val address: AddressCheck? = null,
    /** Who is signed in, and the organization in use: a store purchase is only ever tied to theirs. */
    signedInAs: () -> Any?,
) : ViewModel(scope) {
    private val storeAccount = StoreAccount(api, signedInAs)
    private val mutableState = MutableStateFlow(BillingUiState(soldInStore = sale is PlanSale.Store))

    val state: StateFlow<BillingUiState> = mutableState.asStateFlow()

    private var routesKnown = false
    private var askForCredit = false
    private var showPlans = false
    private var redeemNext: String? = null

    /** The page opens, on the plan rather than on the plans to buy. */
    fun open() {
        closePlans()
        mutableState.update { it.copy(step = null, refused = null, creditPending = false, inBrowser = false, redeem = null) }
        val code = redeemNext.also { redeemNext = null }
        if (code == null) return load()
        openRedeem()
        redeem(code)
    }

    /** Reads everything again. */
    fun load() {
        scope.launch { read(api.plan()) }
    }

    /** The person is back from the browser, where they may have paid or changed the plan. */
    fun returned() {
        if (!state.value.inBrowser) return
        scope.launch { read(freshPlan()) }
    }

    /** The next [open] asks at once how much credit to add. */
    fun askForCreditOnOpening() {
        askForCredit = true
    }

    /** The next [open] goes on to the plans, for whoever can buy one. */
    fun openPlansOnOpening() {
        showPlans = true
    }

    private suspend fun read(plan: Nadi2Result<PlanStatus>) {
        val showPlans = showPlans.also { showPlans = false }
        val askForCredit = askForCredit.also { askForCredit = false }
        if (!routesKnown) loadRoutes()?.let { routes ->
            routesKnown = true
            mutableState.update { it.copy(routes = routes) }
        }
        when (plan) {
            is Nadi2Result.Failure -> {
                val unused = (plan.error as? Nadi2Error.Http)?.status == 404
                mutableState.update { it.copy(unused = unused, error = plan.error.takeIf { !unused }) }
            }
            is Nadi2Result.Success -> {
                val balance = loadBalance()
                mutableState.update { it.copy(plan = plan.value, balanceUsd = (balance.getOrNull() ?: it.balanceUsd), error = (balance as? Nadi2Result.Failure)?.error, unused = false) }
                // It started elsewhere, as when a store purchase arrived by itself: nothing is left to choose.
                if (plan.value.subscribed) closePlans()
                if (askForCredit) askToAddCredit()
                readOffers(plan.value)
                if (showPlans) openPlans()
                readTransactions(plan.value)
            }
        }
    }

    private suspend fun freshPlan() = if (ServerRoute.REFRESH_PLAN in state.value.routes) api.refreshPlan() else api.plan()

    private suspend fun readTransactions(plan: PlanStatus) {
        if (!plan.canManage || ServerRoute.CREDIT_USAGE !in state.value.routes) return
        val page = billing.credit(CreditRange.LAST_3_MONTHS.filter(), limit = LATEST).getOrNull() ?: return
        val catalog = loadCatalog()
        mutableState.update { it.copy(transactions = (page.live + page.rows).take(LATEST), catalog = catalog) }
    }

    private suspend fun readOffers(plan: PlanStatus) {
        if (!plan.canManage || plan.subscribed || plan.complimentary) return editPlans { it.copy(offers = emptyList(), plansMissing = false) }
        val (offers, missing) = paidOffers(plan, sale, state.value.routes)
        editPlans { it.copy(plan = plan, offers = offers, plansMissing = missing, choice = it.choice ?: offers.first(plan)?.choice, sellsCreditToo = sellsCreditToo(plan, sale, state.value.routes)) }
    }

    fun loadPlans() = work { readOffers(state.value.plan ?: return@work) }

    /** Buys the ended plan again without the page of plans, which has nothing more to say to someone who had one. */
    fun resubscribe(interval: PlanInterval) = change { openPage(api.checkout(interval)) }

    fun openPlans() {
        if (!state.value.canSubscribe) return
        mutableState.update { it.copy(choosing = true) }
        prepareToBuy()
    }

    /** Asks for the store account now, so that a tap on a price goes straight to the store. The tap asks again if this fails. */
    private fun prepareToBuy() {
        if (sale is PlanSale.Store) scope.launch { storeAccount.token() }
    }

    /** The next [open] goes on with a credit code, once its account's address was verified. */
    fun redeemOnOpening(code: String) {
        redeemNext = code
    }

    fun openRedeem() = mutableState.update { it.copy(redeem = RedeemState()) }

    fun redeem(code: String) = redeeming {
        when (val answer = billing.redeem(code.trim())) {
            is Nadi2Result.Success -> {
                editRedeem { it.copy(addedCents = answer.value) }
                load()
            }
            is Nadi2Result.Failure -> {
                val unverified = (answer.error as? Nadi2Error.Http)?.code == "CREDIT_CODE_EMAIL_UNVERIFIED"
                // Without an email that reaches the person the refusal itself is the answer.
                if (unverified && address?.send?.invoke() is Nadi2Result.Success) editRedeem { it.copy(verifying = code.trim()) }
                else editRedeem { it.copy(error = answer.error) }
            }
        }
    }

    fun sendAddressCode() = redeeming {
        (address?.send?.invoke() as? Nadi2Result.Failure)?.let { failed -> editRedeem { it.copy(error = failed.error) } }
    }

    /** Verifies the address. The app then starts over with a new sign-in and redeems the code that waited. */
    fun verifyAddress(code: String) = redeeming {
        val waiting = state.value.redeem?.verifying ?: return@redeeming
        (address?.verify?.invoke(code, waiting) as? Nadi2Result.Failure)?.let { failed -> editRedeem { it.copy(error = failed.error) } }
    }

    private fun redeeming(block: suspend () -> Unit) {
        if (state.value.redeem?.busy != false) return
        editRedeem { it.copy(busy = true, error = null) }
        scope.launch {
            block()
            editRedeem { it.copy(busy = false) }
        }
    }

    private fun editRedeem(change: (RedeemState) -> RedeemState) = mutableState.update { it.copy(redeem = it.redeem?.let(change)) }

    /** Back from the page over Billing. False when none is open. */
    fun back(): Boolean {
        val redeem = state.value.redeem ?: return closePlans()
        mutableState.update { it.copy(redeem = if (redeem.verifying != null && redeem.addedCents == null) RedeemState() else null) }
        return true
    }

    private fun closePlans(): Boolean {
        if (!state.value.choosing) return false
        mutableState.update { it.copy(choosing = false, plans = it.plans.copy(paying = false, notice = null, error = null)) }
        return true
    }

    fun choosePlan(choice: PlanChoice) {
        if (!state.value.plans.busy) editPlans { it.copy(choice = choice, paying = false, notice = null, error = null) }
    }

    fun setAddsCredit(adds: Boolean) = editPlans { it.copy(addsCredit = adds, creditDollars = USUAL_AMOUNT) }

    fun setCreditDollars(dollars: Int?) = editPlans { it.copy(creditDollars = dollars) }

    /** Opens the payment page in the browser, or the store's own purchase sheet. */
    fun subscribe() = work {
        val plans = state.value.plans
        val interval = plans.choice?.interval ?: return@work
        if (sale is PlanSale.Store) return@work buy(sale, interval)
        if (plans.withCredit && plans.creditWithPlan == null) return@work
        when (val page = api.checkout(interval, plans.creditWithPlan)) {
            is Nadi2Result.Failure -> fail(page.error)
            is Nadi2Result.Success -> {
                editPlans { it.copy(paying = true) }
                openUrl(page.value)
            }
        }
    }

    private suspend fun buy(sale: PlanSale.Store, interval: PlanInterval) {
        val account = when (val token = storeAccount.token()) {
            is Nadi2Result.Failure -> return fail(token.error)
            is Nadi2Result.Success -> token.value
        }
        when (val outcome = sale.store.buy(interval, account)) {
            is PurchaseOutcome.Bought -> answered(deliverPurchase(api, sale, outcome.purchase))
            PurchaseOutcome.Pending -> editPlans { it.copy(notice = PlanNotice.WAITING_FOR_APPROVAL) }
            PurchaseOutcome.Cancelled -> Unit
            PurchaseOutcome.Failed -> fail(Nadi2Error.Unexpected(""))
        }
    }

    fun restorePurchases() = work {
        if (sale !is PlanSale.Store) return@work
        val owned = sale.store.restore()
        if (owned.isEmpty()) editPlans { it.copy(notice = PlanNotice.NOTHING_TO_RESTORE) }
        for (purchase in owned) {
            answered(deliverPurchase(api, sale, purchase))
            if (!state.value.choosing) return@work
        }
    }

    /** Asks whether the plan has started, as when the person comes back from the browser or a purchase arrived by itself. */
    fun checkPayment() = work { answered(freshPlan()) }

    /** A subscription that runs closes the plans. Any other answer leaves them as they are, since paying may still go on. */
    private suspend fun answered(answer: Nadi2Result<PlanStatus>) {
        when (answer) {
            is Nadi2Result.Failure -> fail(answer.error)
            // The plan may come with credit, which is read with it.
            is Nadi2Result.Success -> if (answer.value.subscribed) read(answer) else mutableState.update { it.copy(plan = answer.value) }
        }
    }

    fun askToAddCredit() {
        if (!state.value.canAddCredit || state.value.busy) return
        mutableState.update { it.copy(step = BillingStep.AddCredit(), refused = null, creditPending = false) }
        prepareToBuy()
        loadPacks()
    }

    fun loadPacks() {
        val store = (sale as? PlanSale.Store)?.store ?: return
        fun show(packs: List<StoreCredit>?) = mutableState.update { if (it.step is BillingStep.AddCredit) it.copy(step = BillingStep.AddCredit(packs)) else it }
        show(null)
        scope.launch { show(store.credits()) }
    }

    /** Pays for [dollars] of credit, in the browser or in the store. */
    fun addCredit(dollars: Int) = change {
        if (sale !is PlanSale.Store) return@change openPage(billing.addCredit(dollars))
        mutableState.update { it.copy(buyingCredit = dollars) }
        val account = when (val token = storeAccount.token()) {
            is Nadi2Result.Failure -> return@change refuse(token.error)
            is Nadi2Result.Success -> token.value
        }
        when (val outcome = sale.store.buyCredit(dollars, account)) {
            is PurchaseOutcome.Bought -> settle(deliverPurchase(api, sale, outcome.purchase))
            PurchaseOutcome.Pending -> mutableState.update { it.copy(step = null, creditPending = true) }
            PurchaseOutcome.Cancelled -> Unit
            PurchaseOutcome.Failed -> refuse(Nadi2Error.Unexpected(""))
        }
    }

    /** Opens the page where the subscription, its card and its invoices are kept. */
    fun manage() {
        if (!state.value.canManage) return
        if (sale is PlanSale.Store) {
            mutableState.update { it.copy(inBrowser = true) }
            openUrl(APPLE_SUBSCRIPTIONS)
        } else {
            change { openPage(billing.portal()) }
        }
    }

    fun askToStartNow() {
        if (state.value.canStartNow && !state.value.busy) ask(BillingStep.StartNow)
    }

    /** Ends the trial and charges the first period. The question closes either way, as the page says how it went. */
    fun startNow() = change {
        val answer = billing.endTrial()
        mutableState.update { it.copy(step = null, trialUncharged = ((answer as? Nadi2Result.Failure)?.error as? Nadi2Error.Http)?.status == 402) }
        settle(answer)
    }

    /** The payment provider's page for the web subscription beside the store's plan. */
    fun manageWeb() {
        if (state.value.stuckWeb != null) change { openPage(billing.portal()) }
    }

    fun askToCancelWeb() {
        if (state.value.stuckWeb != null && !state.value.busy) ask(BillingStep.CancelWeb)
    }

    fun askToSwitch() {
        val to = state.value.switchTo ?: return
        val plan = state.value.plan ?: return
        if (plan.cancelAtPeriodEnd || plan.standing == PlanStanding.PAYMENT_FAILED) {
            if (!state.value.busy) ask(BillingStep.CannotSwitch)
            return
        }
        change {
            if (state.value.plan?.standing == PlanStanding.TRIAL) return@change ask(BillingStep.Switch(to, null))
            when (val preview = billing.previewSwitch(to)) {
                is Nadi2Result.Failure -> refuse(preview.error)
                is Nadi2Result.Success -> ask(BillingStep.Switch(to, preview.value))
            }
        }
    }

    fun switchPlan() {
        val to = (state.value.step as? BillingStep.Switch)?.to ?: return
        change { settle(billing.switchTo(to)) }
    }

    fun askToCancel() {
        if (state.value.canCancel && !state.value.busy) ask(BillingStep.Cancel)
    }

    fun cancelPlan(reason: CancelReason?) = change { settle(billing.cancel(reason)) }

    /** Keeps a plan that was to end. */
    fun resumePlan() = change { settle(billing.resume()) }

    fun closeStep() = mutableState.update { if (it.busy) it else it.copy(step = null, refused = null) }

    private fun ask(step: BillingStep) = mutableState.update { it.copy(step = step, refused = null) }

    private fun refuse(error: Nadi2Error) = mutableState.update { it.copy(refused = error) }

    private fun openPage(page: Nadi2Result<String>) {
        when (page) {
            is Nadi2Result.Failure -> refuse(page.error)
            is Nadi2Result.Success -> {
                mutableState.update { it.copy(step = null, inBrowser = true) }
                openUrl(page.value)
            }
        }
    }

    private suspend fun settle(answer: Nadi2Result<PlanStatus>) {
        when (answer) {
            is Nadi2Result.Failure -> refuse(answer.error)
            is Nadi2Result.Success -> {
                mutableState.update { it.copy(step = null) }
                read(answer)
            }
        }
    }

    private fun change(block: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, refused = null, trialUncharged = false) }
        scope.launch {
            block()
            mutableState.update { it.copy(busy = false, buyingCredit = null) }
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

    private companion object {
        const val LATEST = 4
    }
}
