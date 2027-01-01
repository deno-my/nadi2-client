package com.nadi2.client.ui.affiliate

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.affiliate.AffiliateApi
import com.nadi2.client.data.affiliate.AffiliateOverview
import com.nadi2.client.data.affiliate.BankAccount
import com.nadi2.client.data.affiliate.DUITNOW
import com.nadi2.client.data.affiliate.accountNumber
import com.nadi2.client.data.affiliate.mayHaveGoneThrough
import com.nadi2.client.data.affiliate.refusal
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The two ways to use what was earned. */
enum class PayoutKind { CREDIT, BANK }

data class PayoutFormState(
    val sending: Boolean = false,
    /** What was sent last and may have gone through, in cents. Until that is known the form only sends the same again. */
    val unconfirmedCents: Long? = null,
    val refused: Nadi2Error? = null,
    /** The chosen [AffiliateOverview.Bank.id]. */
    val bankId: String = "",
    /** The number typed cannot be one of the chosen bank. */
    val wrongNumber: Boolean = false,
    /** It is done or was closed, and sends nothing more. Its page can still be pressed while it slides out. */
    val over: Boolean = false,
) {
    val locked: Boolean get() = sending || unconfirmedCents != null
}

/**
 * One form that takes money from the balance. Each confirmed press has a request id of its own, which the
 * server counts once. While it is not known whether a request went through, its id and all it said are
 * kept and sent again as they were, so that the money never moves twice.
 */
class PayoutForm(
    val kind: PayoutKind,
    private val api: AffiliateApi,
    private val scope: CoroutineScope,
    amount: String,
    private val newRequestId: () -> String = ::randomRequestId,
    /** The server gave its final word: it made the payout, or refused. */
    private val onSettled: (PayoutForm, made: Boolean) -> Unit,
) {
    private val mutableState = MutableStateFlow(PayoutFormState())
    val state: StateFlow<PayoutFormState> = mutableState.asStateFlow()

    val amount = TextFieldState(amount)
    val accountName = TextFieldState()
    val accountNumber = TextFieldState()

    /** What was sent and not answered for good. It can hold a bank account, so it stays in here. */
    private class Request(val id: String, val cents: Long, val to: BankAccount?)

    private var unconfirmed: Request? = null

    fun chooseBank(id: String) {
        if (state.value.locked) return
        // An account number is no DuitNow ID, nor the other way round.
        if ((id == DUITNOW) != (state.value.bankId == DUITNOW)) accountNumber.clearText()
        mutableState.update { it.copy(bankId = id, wrongNumber = false) }
    }

    fun numberEdited() = mutableState.update { if (it.wrongNumber) it.copy(wrongNumber = false) else it }

    /** All that is needed was filled in. */
    fun ready(overview: AffiliateOverview): Boolean {
        val now = state.value
        if (now.sending || now.over) return false
        if (now.unconfirmedCents != null) return true
        if (cents(overview) == null) return false
        return kind == PayoutKind.CREDIT || now.bankId.isNotEmpty() && accountName.text.trim().length >= 2 && accountNumber.text.isNotBlank()
    }

    /** The cents to take, or null while what is typed cannot be taken. */
    fun cents(overview: AffiliateOverview): Long? = state.value.unconfirmedCents ?: (checkAmount(amount.text.toString(), overview.availableCents, minimum(overview)) as? AmountCheck.Takes)?.cents

    fun minimum(overview: AffiliateOverview): Long = if (kind == PayoutKind.CREDIT) overview.credit.minimumCents else overview.cashOut?.minimumCents ?: Long.MAX_VALUE

    /** The button was pressed. */
    fun send(overview: AffiliateOverview) {
        if (!ready(overview)) return
        val request = unconfirmed ?: newRequest(cents(overview) ?: return) ?: return
        val again = unconfirmed != null
        mutableState.update { it.copy(sending = true, refused = null) }
        scope.launch {
            val answer = if (request.to == null) api.convert(request.cents, request.id) else api.cashOut(request.cents, request.id, request.to)
            when {
                answer is Nadi2Result.Success -> {
                    unconfirmed = null
                    end()
                    onSettled(this@PayoutForm, true)
                }
                answer is Nadi2Result.Failure && answer.error.leavesOpen(again) -> {
                    unconfirmed = request
                    mutableState.update { it.copy(sending = false, unconfirmedCents = request.cents) }
                }
                answer is Nadi2Result.Failure -> {
                    unconfirmed = null
                    mutableState.update { it.copy(sending = false, unconfirmedCents = null, refused = answer.error) }
                    onSettled(this@PayoutForm, false)
                }
            }
        }
    }

    /** Lets go of the bank account, and of ever sending again. */
    fun end() {
        mutableState.value = PayoutFormState(over = true)
        accountName.clearText()
        accountNumber.clearText()
    }

    /**
     * It is still not known whether the money moved. Once a request may have gone through, only the
     * program's own refusal settles it: a session that ended meanwhile says nothing of the first try.
     */
    private fun Nadi2Error.leavesOpen(again: Boolean) = mayHaveGoneThrough || again && refusal?.startsWith("AFFILIATE_") != true

    private fun newRequest(cents: Long): Request? {
        if (kind == PayoutKind.CREDIT) return Request(newRequestId(), cents, null)
        val bank = state.value.bankId
        val number = accountNumber(bank, accountNumber.text.toString())
        if (number == null) {
            mutableState.update { it.copy(wrongNumber = true) }
            return null
        }
        return Request(newRequestId(), cents, BankAccount(bank, accountName.text.trim().toString(), number))
    }
}

@OptIn(ExperimentalUuidApi::class)
private fun randomRequestId() = Uuid.random().toString()

/** What becomes of an amount that was typed. */
internal sealed interface AmountCheck {
    data class Takes(val cents: Long) : AmountCheck
    data object NotAnAmount : AmountCheck
    data object TooLittle : AmountCheck
    data object TooMuch : AmountCheck
}

internal fun checkAmount(typed: String, availableCents: Long, minimumCents: Long): AmountCheck {
    val cents = typedCents(typed) ?: return AmountCheck.NotAnAmount
    return if (cents < minimumCents) AmountCheck.TooLittle else if (cents > availableCents) AmountCheck.TooMuch else AmountCheck.Takes(cents)
}

private val AMOUNT = Regex("""(\d+|[1-9]\d{0,2}(?:,\d{3})+)(?:\.(\d{1,2}))?|(\d+),(\d{1,2})""")

/**
 * Whole cents, or null when [typed] is not clearly an amount. A comma with three digits after it is between
 * thousands. With one or two it is before the cents, as the number pad of some regions has no point.
 */
internal fun typedCents(typed: String): Long? {
    val (dollars, cents, dollarsToo, centsToo) = AMOUNT.matchEntire(typed.trim().removePrefix("$").trim())?.destructured ?: return null
    return (dollars + dollarsToo).replace(",", "").toLongOrNull()?.takeIf { it < 1_000_000_000 }?.let { it * 100 + (cents + centsToo).padEnd(2, '0').toLong() }
}
