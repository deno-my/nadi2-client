package com.nadi2.client.ui.affiliate

import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import kotlinx.coroutines.delay

/**
 * Holds the [Payouts] of a session that ended without the person signing out while one was in doubt, until it
 * is known who is signed in next. The same person goes on with them. For anyone else they are dropped, and so
 * they are when the person signs out.
 */
class PayoutsKeeper {
    private class Held(val payouts: Payouts, val server: String, val token: String)

    private var held: Held? = null

    /** Those for the home of [signedIn], or null while it is not known whether what is held is theirs. */
    internal fun open(signedIn: SessionState.SignedIn): Payouts? {
        val held = held ?: return Payouts()
        return when {
            held.server != signedIn.config.baseUrl -> settle(theirs = false)
            held.token == signedIn.replaces -> settle(theirs = true)
            else -> null
        }
    }

    /** Asks the server who is signed in until it says so. Without that nothing may be paid out, as it could be the second time. */
    internal suspend fun settle(session: SessionManager): Payouts {
        while (true) {
            val held = held ?: return Payouts()
            session.appApi().me().getOrNull()?.let { return settle(theirs = it.userId == held.payouts.owner) }
            delay(ASK_AGAIN_MILLIS)
        }
    }

    private fun settle(theirs: Boolean): Payouts {
        val kept = held?.payouts
        held = null
        if (theirs && kept != null) return kept
        kept?.clear()
        return Payouts()
    }

    /** The home of [signedIn] closed, and the session is [now] in this state. [payouts] is null when it was never known whose the held ones are. */
    internal fun closed(payouts: Payouts?, signedIn: SessionState.SignedIn, now: SessionState) {
        val goesOn = now is SessionState.SignedIn && now.replaces == signedIn.token || now is SessionState.SignedOut && now.refused
        when {
            !goesOn -> {
                payouts?.clear()
                drop()
            }
            payouts == null -> Unit
            payouts.inDoubt -> held = Held(payouts, signedIn.config.baseUrl, signedIn.token)
            else -> payouts.clear()
        }
    }

    /** The person signed out. */
    internal fun drop() {
        held?.payouts?.clear()
        held = null
    }

    private companion object {
        const val ASK_AGAIN_MILLIS = 5_000L
    }
}
