package com.nadi2.client.ui

import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.thread.FileUploader
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.affiliate.Payouts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Holds the [ChatDrafts] and [Payouts] of a session that ended without the person signing out, until the same account is
 * back: a new password ends every session, this one gets another token and other devices have to sign in again.
 *
 * Whose they are is the server's word: the token took the place of the one they were written under, or the
 * account that signed in has the same id on the same server. For anyone else they are dropped, and so they are
 * when the person signs out or the account is deleted. They are in memory only and nothing is sent meanwhile.
 */
class DraftsKeeper {
    private class Held(val drafts: ChatDrafts, val payouts: Payouts, val server: String, val token: String)

    private var held: Held? = null

    /** What [settle] found to be of the account that is signed in now. */
    private var theirs: ChatDrafts? = null
    private var theirPayouts: Payouts? = null

    /** The homes on screen. The one of the token before is still there while the next is first composed. */
    private var homes = 0

    /** Nothing is held, nor can be by the time the next home opens. */
    internal val empty: Boolean get() = homes == 0 && held == null

    /** Decides on what is held, before the home of [signedIn] opens. When the server does not say who that is, it stays held. */
    internal suspend fun settle(session: SessionManager, signedIn: SessionState.SignedIn) {
        val held = held ?: return
        if (held.server != signedIn.config.baseUrl) return drop()
        if (held.token != signedIn.replaces) {
            val user = withTimeoutOrNull(ASK_MILLIS) { session.appApi().me() }?.getOrNull()?.userId ?: return
            if (user != held.drafts.owner) return drop()
        }
        theirs = held.drafts
        theirPayouts = held.payouts
        this.held = null
    }

    /** The drafts for a home that opens: those of the session before when they are this account's, or none yet. */
    internal fun drafts(scope: CoroutineScope, uploader: (ChatRow) -> FileUploader): ChatDrafts {
        val kept = theirs ?: return ChatDrafts(scope, uploader)
        theirs = null
        kept.goOn(scope, uploader)
        return kept
    }

    /** As [drafts]. What was sent goes on meanwhile, as its answer is what is waited for. */
    internal fun payouts(): Payouts = (theirPayouts ?: Payouts()).also { theirPayouts = null }

    internal fun opened() {
        homes++
    }

    /** The home of [signedIn] closed, and the session is [now] in this state. */
    internal fun closed(drafts: ChatDrafts, payouts: Payouts, signedIn: SessionState.SignedIn, now: SessionState) {
        homes--
        drafts.end()
        drop()
        held = when {
            now is SessionState.SignedIn && now.replaces == signedIn.token -> Held(drafts, payouts, now.config.baseUrl, signedIn.token)
            now is SessionState.SignedOut && now.refused && drafts.owner != null -> Held(drafts, payouts, now.config.baseUrl, signedIn.token)
            else -> null
        }
        if (held == null) payouts.clear()
    }

    /** The person signed out. */
    internal fun drop() {
        held?.drafts?.clear()
        held?.payouts?.clear()
        held = null
    }

    private companion object {
        const val ASK_MILLIS = 5_000L
    }
}
