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
 *
 * A chat can be on screen in the app, [beside] it in a window of its own, or both, with one store.
 */
class ThreadStores(private val scope: CoroutineScope) {
    private class Held(val key: Any, val store: ThreadStore, val scope: CoroutineScope) {
        var onScreen = false
        var beside = false
    }

    private val open = ArrayList<Held>()
    private val left = ArrayList<Held>()
    private var front = true

    /** The store of the chat [key], as it was left or from [make], which gets the scope it runs in. */
    fun open(key: Any, make: (CoroutineScope) -> ThreadStore): ThreadStore {
        val held = open.firstOrNull { it.key == key && !it.onScreen } ?: hold(key, make)
        held.onScreen = true
        held.store.inFront(front)
        return held.store
    }

    /** The same for a chat shown beside the app. That alone never marks it read: only the app in front of the person does. */
    fun beside(key: Any, make: (CoroutineScope) -> ThreadStore): ThreadStore {
        val held = open.lastOrNull { it.key == key } ?: hold(key, make).also { it.store.inFront(false) }
        held.beside = true
        return held.store
    }

    private fun hold(key: Any, make: (CoroutineScope) -> ThreadStore): Held {
        val held = left.firstOrNull { it.key == key }?.also { left -= it }
            ?: CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job])).let { Held(key, make(it), it) }
        open += held
        return held
    }

    /** The chat is no longer on screen in the app. */
    fun leave(store: ThreadStore) {
        val held = open.firstOrNull { it.store === store } ?: return store.stop()
        held.onScreen = false
        if (held.beside) store.inFront(false) else letGo(held)
    }

    /** The chat is no longer shown beside the app. */
    fun leaveBeside(store: ThreadStore) {
        val held = open.firstOrNull { it.store === store } ?: return
        held.beside = false
        if (!held.onScreen) letGo(held)
    }

    private fun letGo(held: Held) {
        held.store.stop()
        open -= held
        if (!held.store.state.value.unsent) return held.scope.cancel()
        left += held
        held.scope.launch {
            held.store.state.first { !it.unsent }
            if (left.remove(held)) held.scope.cancel()
        }
    }

    /** The server was reached: every chat sends what waited for that. */
    fun online() = (open + left).forEach { it.store.online() }

    /** Whether the person has the app in front of them: only then are the open chats marked read by themselves. */
    fun inFront(active: Boolean) {
        front = active
        open.forEach { if (it.onScreen) it.store.inFront(active) }
    }

    /** The session is over: nothing more is sent. */
    fun close() {
        (open + left).forEach { it.scope.cancel() }
        open.clear()
        left.clear()
    }
}
