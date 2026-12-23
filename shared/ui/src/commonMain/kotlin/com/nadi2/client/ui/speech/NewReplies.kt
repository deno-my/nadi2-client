package com.nadi2.client.ui.speech

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.speech
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/** Finds the reply to read by itself: the newest finished one that came while the chat was open, once. */
class NewReplies {
    private var opened = false
    private var last: String? = null

    /** The reply to read now. With the chat out of sight a finished one waits until it is back. */
    fun next(state: ThreadState, inSight: Boolean): ChatMessage? {
        if (state.loading) return null
        val newest = state.messages.lastOrNull { it.role == MessageRole.BOT && it.delivery == Delivery.SENT && it.speech.isNotBlank() }
        if (!opened) {
            opened = true
            last = newest?.id
            return null
        }
        if (!inSight || state.working || newest == null || newest.id == last) return null
        last = newest.id
        return newest
    }
}

/** Reads each new reply of an open chat aloud while [wanted] says the bot does that. */
@Composable
internal fun ReadNewReplies(state: StateFlow<ThreadState>, aloud: ReadAloud, botId: String, dictating: () -> Boolean, wanted: suspend () -> Boolean) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val latest by rememberUpdatedState(lifecycle)
    LaunchedEffect(state, aloud) {
        val replies = NewReplies()
        combine(state, snapshotFlow { latest.isAtLeast(Lifecycle.State.STARTED) }, ::Pair).collect { (thread, inSight) ->
            val reply = replies.next(thread, inSight) ?: return@collect
            // Asked each time, as the switch may have been turned meanwhile, here or on another device.
            if (aloud.ready && !dictating() && wanted()) aloud.say(reply.id, reply.speech, reply.botId ?: botId)
        }
    }
}
