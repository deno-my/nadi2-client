package com.nadi2.client.data.thread

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** One message the server does not have, with what goes out with it. */
class UnsentMessage internal constructor(
    internal val message: ChatMessage,
    internal val files: List<OutgoingFile>?,
    internal val mentions: List<JsonObject>?,
    internal val toHelper: Boolean,
) {
    /** It will not be sent: the app's copies of its files go. */
    fun discard() = files.orEmpty().forEach { it.discard() }
}

/**
 * The stores of the open chats, and of those that were left with a message the server does not have.
 * Such a chat is no longer followed, but its messages still go out once the server is reached, and
 * they are there when it is opened again. Kept in memory only, for one signed-in session.
 *
 * @param waiting What an earlier session of the same account had not sent, by chat, from its [close].
 */
class ThreadStores(private val scope: CoroutineScope, waiting: Map<Any, List<UnsentMessage>> = emptyMap()) {
    private val waiting = HashMap(waiting)

    private class Held(val key: Any, val store: ThreadStore, val scope: CoroutineScope)

    private val open = ArrayList<Held>()
    private val left = ArrayList<Held>()
    private var front = true

    /** The store of the chat [key], as it was left or from [make], which gets the scope it runs in. */
    fun open(key: Any, make: (CoroutineScope) -> ThreadStore): ThreadStore {
        val held = left.firstOrNull { it.key == key }?.also { left -= it }
            ?: CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job])).let { life ->
                Held(key, make(life).also { store -> waiting.remove(key)?.let(store::goOnWith) }, life)
            }
        open += held
        held.store.inFront(front)
        return held.store
    }

    /** The chat is no longer on screen. */
    fun leave(store: ThreadStore) {
        store.stop()
        val held = open.firstOrNull { it.store === store } ?: return
        open -= held
        if (!store.state.value.unsent) return held.scope.cancel()
        left += held
        held.scope.launch {
            store.state.first { !it.unsent }
            if (left.remove(held)) held.scope.cancel()
        }
    }

    /** Sends what waits in the chat [key] from an earlier session, without opening it. */
    fun sendWaiting(key: Any, make: (CoroutineScope) -> ThreadStore) {
        if (key !in waiting) return
        val store = open(key, make)
        leave(store)
        store.online()
    }

    /** The server was reached: every chat sends what waited for that. */
    fun online() = (open + left).forEach { it.store.online() }

    /** Whether the person has the app in front of them: only then are the open chats marked read by themselves. */
    fun inFront(active: Boolean) {
        front = active
        open.forEach { it.store.inFront(active) }
    }

    /** The session is over: nothing more is sent. Returns what was not, by chat. */
    fun close(): Map<Any, List<UnsentMessage>> {
        val held = open + left
        held.forEach { it.scope.cancel() }
        for (one in held) one.store.unsent().takeIf { it.isNotEmpty() }?.let { waiting[one.key] = waiting[one.key].orEmpty() + it }
        open.clear()
        left.clear()
        return HashMap(waiting).also { waiting.clear() }
    }
}
