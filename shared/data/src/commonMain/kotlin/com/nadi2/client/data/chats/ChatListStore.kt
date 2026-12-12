package com.nadi2.client.data.chats

import com.nadi2.client.api.LiveUpdate
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.notificationUpdates
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.nadi2.client.api.app.ThreadsMarkReadRequest
import com.nadi2.client.api.app.ThreadsMarkUnreadRequest
import com.nadi2.client.data.notify.ChatAlert
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    /** True until the first answer (or failure) of `GET /spaces`. */
    val loading: Boolean = true,
    /** True while a refresh the person asked for (pull to refresh) is running. */
    val refreshing: Boolean = false,
    /** The last load failed for a reason other than the connection; shown with Try again. */
    val error: Nadi2Error? = null,
    /** The server could not be reached on the last load; the list shown is the last one loaded. */
    val unreachable: Boolean = false,
    /** False while the live connection is down; the list may be out of date. */
    val live: Boolean = false,
) {
    /** Loaded at least once, so the list (possibly empty) can be shown. */
    val loaded: Boolean get() = !loading || list.sections.isNotEmpty()

    /** Offline: the server cannot be reached, or the live connection dropped after the list loaded. */
    val offline: Boolean get() = unreachable || (!live && !loading && error == null)

    /** The account has no chats at all (not just none matching a search). */
    val empty: Boolean get() = !loading && error == null && !unreachable && list.isEmpty
}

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
    private val mutableAlerts = MutableSharedFlow<ChatAlert>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val loadLock = Mutex()
    private var watchJob: Job? = null

    val state: StateFlow<ChatListState> = mutableState.asStateFlow()

    /** The server's chat alerts (a bot replied, failed or needs help) as they arrive, for system notifications. */
    val alerts: SharedFlow<ChatAlert> = mutableAlerts.asSharedFlow()

    /**
     * Marks a chat read or unread at once, then on the server (`POST /thread/read` or
     * `/thread/unread`). When the server refuses, the mark goes back and the failure is returned.
     */
    suspend fun setUnread(row: ChatRow, unread: Boolean): Nadi2Result<Unit> {
        fun mark(value: Boolean) = mutableState.update { s -> s.copy(list = s.list.withUnread(row.kind, row.id, value)) }
        val before = state.value.list.sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.kind == row.kind && it.id == row.id } }?.unread ?: row.unread
        mark(unread)
        val botId = row.id.takeIf { row.kind == ChatRow.Kind.BOT }
        val groupId = row.id.takeIf { row.kind == ChatRow.Kind.GROUP }
        val result = if (unread) {
            api.threadsMarkUnread(ThreadsMarkUnreadRequest(botId = botId, groupId = groupId))
        } else {
            api.threadsMarkRead(ThreadsMarkReadRequest(botId = botId, groupId = groupId))
        }
        return when (result) {
            is Nadi2Result.Success -> Nadi2Result.Success(Unit)
            is Nadi2Result.Failure -> {
                mark(before)
                if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
                result
            }
        }
    }

    /**
     * Loads the list once. [userInitiated] marks a refresh the person asked for, so the screen
     * shows its pull-to-refresh spinner. When the server cannot be reached the last list stays
     * and the state says [ChatListState.unreachable].
     */
    suspend fun refresh(userInitiated: Boolean = false) = loadLock.withLock {
        if (userInitiated) mutableState.update { it.copy(refreshing = true) }
        when (val result = api.spacesList()) {
            is Nadi2Result.Success -> mutableState.update {
                it.copy(list = ChatList.from(result.value), loading = false, refreshing = false, error = null, unreachable = false)
            }
            is Nadi2Result.Failure -> {
                val error = result.error
                mutableState.update {
                    if (error is Nadi2Error.Network) {
                        it.copy(loading = false, refreshing = false, unreachable = true)
                    } else {
                        it.copy(loading = false, refreshing = false, error = error, unreachable = false)
                    }
                }
                if (error is Nadi2Error.Unauthorized) onSessionRefused()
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
                        // Back online: catch up on what was missed, or load for the first time.
                        if (connectedBefore || state.value.unreachable) launch { refresh() }
                        connectedBefore = true
                    }
                    is LiveUpdate.Event -> if (update.value.type in LIST_CHANGES) {
                        update.value.alert?.let { alert ->
                            ChatAlert.kindOf(alert.kind)?.let { kind ->
                                mutableAlerts.tryEmit(ChatAlert(kind, alert.title, alert.body, alert.botId, alert.groupId))
                            }
                        }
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
        /**
         * Notification types that can change names, order, previews, unread or working marks:
         * `roster` (bots, groups, spaces; a chat read, unread or snoozed; any event in a chat of
         * any space, at most every 10 seconds), `runs` and `alert` (a turn of the current space
         * started or ended, sent at once), `pins` and `organizations`.
         */
        val LIST_CHANGES = setOf("roster", "runs", "alert", "pins", "organizations")
    }
}
