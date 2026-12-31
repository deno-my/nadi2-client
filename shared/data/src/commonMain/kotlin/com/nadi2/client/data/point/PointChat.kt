package com.nadi2.client.data.point

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

/**
 * A bot's chat while a person asks it from other apps. It is the chat itself, with the [store] the app has of it, and
 * only what begins with the first question asked here is shown ([exchange]). Each question says which [computer] it was
 * asked on, so that the bot acts there. For the thread of [store].
 */
class PointChat(val store: ThreadStore, private val asks: Flow<Boolean>, private val computer: () -> PointComputer?, private val leave: () -> Unit) {
    private val asked = HashSet<String>()

    /** The place in the chat of the first question asked here, once the server has it. */
    private var since: Long? = null

    /** The next question, or an ordinary message when nothing was picked. */
    fun message() = PointMessage(store, asks, computer) { nonce -> nonce?.let(asked::add) }

    /** Loads the chat and follows it, so that the answers are seen. */
    fun follow() = store.start()

    /**
     * [state] with only what was said and done since the first question. A message the server does not have is left
     * out: the box it was written in still has it.
     */
    fun exchange(state: ThreadState): ThreadState {
        val from = since ?: state.messages.firstOrNull { it.clientNonce in asked && it.place != null }?.place?.also { since = it }
            ?: return ThreadState(loading = state.loading)
        return state.copy(messages = state.messages.filter { message -> message.place?.let { it >= from } == true }, helpers = state.helpers.filter { it.afterSeq >= from }, hasOlder = false, readUpTo = null)
    }

    /** It is no longer shown here. The bot goes on, and what still waits to be sent goes out. */
    fun close() = leave()

    companion object {
        /** The chat [key] in [stores], with the store it has there or one from [make]. */
        fun of(stores: ThreadStores, key: Any, asks: Flow<Boolean>, computer: () -> PointComputer? = { null }, make: (CoroutineScope) -> ThreadStore): PointChat {
            val store = stores.beside(key, make)
            return PointChat(store, asks, computer) { stores.leaveBeside(store) }
        }
    }
}

/** Where the server has it in the chat; null for one it may not have. */
private val ChatMessage.place: Long? get() = if (delivery == Delivery.SENT) seq else acceptedSeq
