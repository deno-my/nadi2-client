package com.nadi2.client.ui.affiliate

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.affiliate.AffiliateApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

/**
 * The payout forms of one signed-in person, by organization. The home starts over when another organization
 * is chosen or the session gets a new token, and a request that may have gone through must outlive that: with
 * its id forgotten, the next try would move the money again. In memory only, as a form can hold a bank account.
 */
class Payouts(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) {
    private val all = mutableMapOf<String?, PayoutForms>()

    /** The person's id, once the server said it. */
    var owner: String? by mutableStateOf(null)
        private set

    /** One was sent and may have gone through. */
    val inDoubt: Boolean get() = all.values.any { it.unsettled.isNotEmpty() }

    suspend fun know(ask: suspend () -> String?) {
        while (owner == null) {
            owner = ask()
            if (owner == null) delay(5_000)
        }
    }

    /** Those of [organizationId]. [api] has to stay in that organization, whichever is chosen later. */
    fun of(organizationId: String?, api: () -> AffiliateApi): PayoutForms = all.getOrPut(organizationId) { PayoutForms(api(), scope) }

    /** The person signed out, or is someone else. Nothing of them is left. */
    fun clear() {
        scope.cancel()
        all.clear()
    }
}

/** The forms of one organization. Only one that waits for the server's final word is kept when it is closed. */
class PayoutForms(private val api: AffiliateApi, private val scope: CoroutineScope) {
    private val forms = mutableMapOf<PayoutKind, PayoutForm>()

    /** The page on screen, told of a form the server settled and whether it made the payout. */
    var onSettled: ((PayoutForm, made: Boolean) -> Unit)? = null

    /** What was sent and may have gone through. */
    val unsettled: Set<PayoutKind> get() = forms.filterValues { it.state.value.locked }.keys.toSet()

    /** The form that still waits, or else a new one with [amount] in it. */
    fun open(kind: PayoutKind, amount: String): PayoutForm {
        forms[kind]?.let(::close)
        return forms.getOrPut(kind) { PayoutForm(kind, api, scope, amount, onSettled = ::settled) }
    }

    /** [form] was closed. */
    fun close(form: PayoutForm) {
        if (form.state.value.locked) return
        form.end()
        if (forms[form.kind] === form) forms.remove(form.kind)
    }

    fun closeAll() = forms.values.toList().forEach(::close)

    private fun settled(form: PayoutForm, made: Boolean) {
        val page = onSettled
        // A refusal stays to be read where the form still shows, which is for the page to say.
        if (made || page == null) close(form)
        page?.invoke(form, made)
    }
}
