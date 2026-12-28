package com.nadi2.client.data.thread

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The stores of the open chats, and of those that were left with a message the server does not have.
 * Such a chat is no longer followed, but its messages still go out once the server is reached, and
 * they are there when it is opened again. Kept in memory only, for one signed-in session.
 */
class ThreadStores(private val scope: CoroutineScope) {
    private class Held(val key: Any, val store: ThreadStore, val scope: CoroutineScope)

    private val open = ArrayList<Held>()
    private val left = ArrayList<Held>()
    private var front = true

    /** The store of the chat [key], as it was left or from [make], which gets the scope it runs in. */
    fun open(key: Any, make: (CoroutineScope) -> ThreadStore): ThreadStore {
        val held = left.firstOrNull { it.key == key }?.also { left -= it }
            ?: CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job])).let { Held(key, make(it), it) }
        open += held
        held.store.inFront(front)
        return held.store
    }

    /** The store of the chat [key] while it is on screen. */
    fun shown(key: Any): ThreadStore? = open.lastOrNull { it.key == key }?.store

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

    /** The server was reached: every chat sends what waited for that. */
    fun online() = (open + left).forEach { it.store.online() }

    /** Whether the person has the app in front of them: only then are the open chats marked read by themselves. */
    fun inFront(active: Boolean) {
        front = active
        open.forEach { it.store.inFront(active) }
    }

    /** The session is over: nothing more is sent. */
    fun close() {
        (open + left).forEach { it.scope.cancel() }
        open.clear()
        left.clear()
    }
}
