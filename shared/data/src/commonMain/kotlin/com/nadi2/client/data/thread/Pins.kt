package com.nadi2.client.data.thread

import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsSetPinRequest
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One pinned message: its id, a line of its text, and whether it is a picture. */
data class Pin(val messageId: String, val text: String, val image: Boolean = false)

data class PinsState(
    /** Newest pin first. */
    val pins: List<Pin> = emptyList(),
    /** True once the server has answered. */
    val loaded: Boolean = false,
    /** Why the last pin or unpin did not work, until the next one. */
    val notice: FailedAction? = null,
)

/**
 * A chat's pinned messages (`GET /thread/pins`, `POST /thread/pin`). A chat holds [MAX_PINS]; the
 * server says so when one more is pinned. The list is read when the chat opens and when it is
 * shown, as other people's pins arrive on no live update. [jumps] carries the message to show
 * when a pin is picked, from wherever the list is drawn to the chat.
 */
class PinsStore(private val api: Nadi2AppApi, val target: ChatTarget) {
    private val mutableState = MutableStateFlow(PinsState())
    val state: StateFlow<PinsState> = mutableState.asStateFlow()

    private val mutableJumps = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val jumps: SharedFlow<String> = mutableJumps.asSharedFlow()

    fun isPinned(messageId: String): Boolean = state.value.pins.any { it.messageId == messageId }

    suspend fun load() {
        when (val result = api.threadsPins(botId = target.botId, groupId = target.groupId)) {
            is Nadi2Result.Success -> mutableState.update { it.copy(pins = result.value.map { p -> Pin(p.messageId, p.text, p.image == true) }, loaded = true) }
            // A list that could not be read keeps what it showed.
            is Nadi2Result.Failure -> Unit
        }
    }

    /**
     * Pins [messageId] (with [text], or that it is an [image], to show until the server's list is back) or unpins it. It shows
     * at once and is put back if the server refuses, with its reason. Returns whether it worked.
     */
    suspend fun setPinned(messageId: String, pinned: Boolean, text: String = "", image: Boolean = false): Boolean {
        val before = state.value.pins
        mutableState.update { s ->
            s.copy(
                pins = if (pinned) listOf(Pin(messageId, text, image)) + s.pins.filter { it.messageId != messageId } else s.pins.filter { it.messageId != messageId },
                notice = null,
            )
        }
        return when (val result = api.threadsSetPin(ThreadsSetPinRequest(target.botId, target.groupId, messageId, pinned))) {
            is Nadi2Result.Success -> {
                load()
                true
            }
            is Nadi2Result.Failure -> {
                val error = result.error
                val reason = when {
                    error is Nadi2Error.Http && error.status == 409 -> FailedAction(FailedAction.Kind.PINS_FULL, error)
                    pinned -> FailedAction(FailedAction.Kind.PIN, error)
                    else -> FailedAction(FailedAction.Kind.UNPIN, error)
                }
                mutableState.update { it.copy(pins = before, notice = reason) }
                false
            }
        }
    }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

    /** Shows [messageId] in the chat. */
    fun jump(messageId: String) {
        mutableJumps.tryEmit(messageId)
    }

    companion object {
        const val MAX_PINS = 20
    }
}
