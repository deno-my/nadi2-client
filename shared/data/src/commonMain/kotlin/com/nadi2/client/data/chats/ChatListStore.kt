package com.nadi2.client.data.chats

import com.nadi2.client.api.LiveUpdate
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.notificationUpdates
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the chat list screen shows. */
data class ChatListState(
    val list: ChatList = ChatList.EMPTY,
    val loading: Boolean = true,
    val error: Nadi2Error? = null,
    /** False while the live connection is down; the list may be out of date. */
    val live: Boolean = false,
)

/**
 * Loads the chat list from `GET /spaces` and keeps it current: it listens to the account's
 * notification stream and loads again when the server signals a change, and after every reconnect
 * to catch up on what was missed.
 *
 * @param onSessionRefused Called when the server refuses the session, so the app can sign out.
 */
class ChatListStore(
    private val api: Nadi2AppApi,
    private val scope: CoroutineScope,
    private val onSessionRefused: suspend () -> Unit = {},
    private val refreshDebounceMillis: Long = 300,
) {
    private val mutableState = MutableStateFlow(ChatListState())
    private val loadLock = Mutex()
    private var watchJob: Job? = null

    val state: StateFlow<ChatListState> = mutableState.asStateFlow()

    /** Loads the list once. */
    suspend fun refresh() = loadLock.withLock {
        mutableState.update { it.copy(loading = true) }
        when (val result = api.spacesList()) {
            is Nadi2Result.Success -> mutableState.update {
                it.copy(list = ChatList.from(result.value), loading = false, error = null)
            }
            is Nadi2Result.Failure -> {
                mutableState.update { it.copy(loading = false, error = result.error) }
                if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
            }
        }
    }

    /** Starts loading and listening. Calling it again does nothing while it runs. */
    fun start() {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            launch { refresh() }
            var connectedBefore = false
            var pending: Job? = null
            api.notificationUpdates().collect { update ->
                when (update) {
                    LiveUpdate.Connected -> {
                        mutableState.update { it.copy(live = true) }
                        if (connectedBefore) launch { refresh() }
                        connectedBefore = true
                    }
                    is LiveUpdate.Event -> if (update.value.type in LIST_CHANGES) {
                        // Bursts of signals become one load.
                        pending?.cancel()
                        pending = launch {
                            delay(refreshDebounceMillis)
                            refresh()
                        }
                    }
                    is LiveUpdate.Reconnecting -> mutableState.update { it.copy(live = false) }
                    is LiveUpdate.Stopped -> {
                        mutableState.update { it.copy(live = false, error = update.error) }
                        onSessionRefused()
                    }
                }
            }
        }
    }

    fun stop() {
        watchJob?.cancel()
        watchJob = null
    }

    private companion object {
        /** Notification types that can change names, order, previews or unread marks. */
        val LIST_CHANGES = setOf("roster", "runs", "alert", "pins", "organizations")
    }
}
