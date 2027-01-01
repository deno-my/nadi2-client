package com.nadi2.client.ui.affiliate

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.affiliate.AffiliateApi
import com.nadi2.client.data.affiliate.AffiliateOverview
import com.nadi2.client.data.affiliate.affiliateCode
import com.nadi2.client.data.affiliate.mayHaveGoneThrough
import com.nadi2.client.data.affiliate.refusal
import com.nadi2.client.data.onboarding.PlanStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The three lists of the affiliate page. */
enum class AffiliateList { REFERRALS, EARNINGS, PAYOUTS }

/** What is open over the affiliate page. */
sealed interface AffiliatePlace {
    data class Of(val list: AffiliateList) : AffiliatePlace

    /** Has the form itself, so that a page sliding out never shows or sends the one opened after it. */
    data class Payout(val form: PayoutForm) : AffiliatePlace
}

/** What was just done, said once on the page. */
enum class AffiliateNotice { CONVERTED, CASH_OUT_REQUESTED, CODE_ADDED }

/** Why a code was not taken. */
sealed interface CodeProblem {
    data object Shape : CodeProblem
    data class Refused(val error: Nadi2Error) : CodeProblem
}

@Immutable
data class AffiliateUiState(
    /** The plan says this person has the page. */
    val offered: Boolean = false,
    val overview: AffiliateOverview? = null,
    val error: Nadi2Error? = null,
    /** The program was switched off, or the person is no owner any more. */
    val gone: Boolean = false,
    val place: AffiliatePlace? = null,
    val customizing: Boolean = false,
    val savingCode: Boolean = false,
    val codeProblem: CodeProblem? = null,
    val addingCode: Boolean = false,
    val addProblem: CodeProblem? = null,
    val notice: AffiliateNotice? = null,
    /** What was sent and may have gone through. It can be opened again whatever the balance is. */
    val unsettled: Set<PayoutKind> = emptySet(),
)

/** Settings, Affiliate: an owner's link, what it earned, and using that. */
class AffiliateViewModel(
    private val api: AffiliateApi,
    /** The plan, which says whether there is a page at all. */
    private val loadPlan: suspend () -> Nadi2Result<PlanStatus>,
    /** Earnings became credit, so what shows the credit is out of date. */
    private val onCreditAdded: () -> Unit = {},
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** Outlives the view model, see [Payouts]. */
    private val forms: PayoutForms = PayoutForms(api, scope),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(AffiliateUiState(unsettled = forms.unsettled))
    val state: StateFlow<AffiliateUiState> = mutableState.asStateFlow()

    val referrals = PagedList(scope, { it.id }, api::referrals)
    val earnings = PagedList(scope, { it.id }, api::earnings)
    val payouts = PagedList(scope, { it.id }, api::payouts)

    /** The code being changed, and the one of who invited the person. */
    val code = TextFieldState()
    val theirCode = TextFieldState()

    private val onSettled = ::settled
    private var reading: Job? = null

    init {
        forms.onSettled = onSettled
    }

    override fun onCleared() {
        // The next one of the same organization may be there already.
        if (forms.onSettled !== onSettled) return
        forms.onSettled = null
        forms.closeAll()
    }

    /** Asks whether there is a page. Without an answer it stays as it was. */
    fun check() {
        scope.launch { loadPlan().getOrNull()?.let { plan -> mutableState.update { it.copy(offered = plan.affiliate) } } }
    }

    /** Reads everything again. */
    fun load() {
        loadOverview()
        loadLists()
    }

    fun loadOverview() {
        reading?.cancel()
        reading = scope.launch { readOverview() }
    }

    private suspend fun readOverview() {
        val answer = api.overview()
        mutableState.update { now ->
            when (answer) {
                is Nadi2Result.Success -> now.copy(overview = answer.value, error = null, gone = false)
                is Nadi2Result.Failure -> if (answer.error.refusal in Gone) now.copy(overview = null, error = null, gone = true) else now.copy(error = answer.error)
            }
        }
    }

    private fun loadLists() {
        referrals.load()
        earnings.load()
        payouts.load()
    }

    fun openPayout(kind: PayoutKind) {
        val overview = state.value.overview ?: return
        val form = forms.open(kind, money(overview.availableCents.coerceAtLeast(0)))
        mutableState.update { it.copy(place = AffiliatePlace.Payout(form), notice = null) }
    }

    fun openList(list: AffiliateList) = mutableState.update { it.copy(place = AffiliatePlace.Of(list), notice = null) }

    private fun settled(form: PayoutForm, made: Boolean) {
        val kind = form.kind
        val shown = (state.value.place as? AffiliatePlace.Payout)?.form === form
        if (!made && !shown) forms.close(form)
        mutableState.update { it.copy(unsettled = forms.unsettled) }
        if (made) {
            mutableState.update {
                it.copy(
                    place = it.place.takeUnless { shown },
                    notice = if (kind == PayoutKind.CREDIT) AffiliateNotice.CONVERTED else AffiliateNotice.CASH_OUT_REQUESTED,
                )
            }
            if (kind == PayoutKind.CREDIT) onCreditAdded()
        }
        load()
    }

    /** Goes back to the page; false when it shows already. A form being sent stays open. */
    fun back(): Boolean {
        val place = state.value.place ?: return false
        if (place is AffiliatePlace.Payout) {
            if (place.form.state.value.sending) return true
            closed(place.form)
        }
        mutableState.update { it.copy(place = null, unsettled = forms.unsettled) }
        return true
    }

    /** What may have been sent changes the balance and the credit. Any other form takes the bank account with it. */
    private fun closed(form: PayoutForm) {
        forms.close(form)
        if (form.state.value.unconfirmedCents == null) return
        load()
        if (form.kind == PayoutKind.CREDIT) onCreditAdded()
    }

    /** Settings went out of sight. */
    fun leave() {
        (state.value.place as? AffiliatePlace.Payout)?.let { closed(it.form) }
        theirCode.clearText()
        mutableState.update { it.copy(place = null, unsettled = forms.unsettled, customizing = false, codeProblem = null, addProblem = null, notice = null) }
    }

    fun customize() {
        code.setTextAndPlaceCursorAtEnd(state.value.overview?.code ?: return)
        mutableState.update { it.copy(customizing = true, codeProblem = null, notice = null) }
    }

    fun closeCustomize() {
        if (!state.value.savingCode) mutableState.update { it.copy(customizing = false, codeProblem = null) }
    }

    fun codeEdited() = mutableState.update { if (it.codeProblem != null) it.copy(codeProblem = null) else it }

    fun saveCode() {
        val now = state.value
        if (now.savingCode || now.overview?.codeChangeAt != null) return
        val next = affiliateCode(code.text.toString())
        if (next == null) {
            mutableState.update { it.copy(codeProblem = CodeProblem.Shape) }
            return
        }
        if (next == now.overview?.code) return
        mutableState.update { it.copy(savingCode = true, codeProblem = null) }
        scope.launch {
            when (val answer = api.setCode(next)) {
                is Nadi2Result.Success -> mutableState.update { it.copy(overview = answer.value, savingCode = false, customizing = false) }
                is Nadi2Result.Failure -> {
                    // It may have been changed although no answer came, and a refusal can come with a new date.
                    readOverview()
                    val changed = answer.error.mayHaveGoneThrough && state.value.overview?.code == next
                    mutableState.update { it.copy(savingCode = false, customizing = it.customizing && !changed, codeProblem = if (changed) null else CodeProblem.Refused(answer.error)) }
                }
            }
        }
    }

    fun theirCodeEdited() = mutableState.update { if (it.addProblem != null) it.copy(addProblem = null) else it }

    fun addCode() {
        if (state.value.addingCode || theirCode.text.isBlank()) return
        val typed = affiliateCode(theirCode.text.toString())
        if (typed == null) {
            mutableState.update { it.copy(addProblem = CodeProblem.Shape) }
            return
        }
        mutableState.update { it.copy(addingCode = true, addProblem = null, notice = null) }
        scope.launch {
            when (val answer = api.addCode(typed)) {
                is Nadi2Result.Success -> {
                    theirCode.clearText()
                    readOverview()
                    mutableState.update { it.copy(addingCode = false, notice = AffiliateNotice.CODE_ADDED) }
                }
                is Nadi2Result.Failure -> {
                    readOverview()
                    mutableState.update { it.copy(addingCode = false, addProblem = CodeProblem.Refused(answer.error)) }
                }
            }
        }
    }

    private companion object {
        val Gone = setOf("NOT_FOUND", "FORBIDDEN")
    }
}
