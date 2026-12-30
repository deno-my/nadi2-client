package com.nadi2.client.ui.calls

import com.nadi2.client.data.calls.CallEnd
import com.nadi2.client.data.calls.CallLine
import com.nadi2.client.data.calls.CallPhase
import com.nadi2.client.data.calls.CallState
import com.nadi2.client.data.voice.MicrophoneTurn
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Invented calls: a test says what each one does, and reads what was asked of it. */
internal class FakeCalls(val microphone: MicrophoneTurn = MicrophoneTurn(), first: CallState = LISTENING) {
    /** The state of the newest call. */
    var state = MutableStateFlow(first)
        private set

    /** What was done, as lines such as `call a` and `mute true`. */
    val done = mutableListOf<String>()
    var allowed = true
    var next = first

    val host = CallHost(CoroutineScope(Dispatchers.Unconfined), { bot, _, _ ->
        done += "call ${bot.id}"
        if (!allowed) CallStart.NoMicrophone else {
            val made = MutableStateFlow(next).also { state = it }
            CallStart.Began(
                made,
                hangUp = {
                    done += "hang up"
                    made.update { it.copy(end = CallEnd.HungUp, seconds = 42) }
                },
                mute = { muted ->
                    done += "mute $muted"
                    made.update { it.copy(muted = muted) }
                },
            )
        }
    }, microphone)

    fun show(change: CallState.() -> CallState) = state.update(change)

    companion object {
        /** A call that has gone on for 42 seconds, and stays there. */
        val LISTENING = TestTimeSource().let { clock ->
            val began = clock.markNow()
            clock += 42.seconds
            CallState(phase = CallPhase.LISTENING, hearing = true, began = began, lines = listOf(CallLine(mine = true, "Is the plan done?"), CallLine(mine = false, "It is **done**.")))
        }
    }
}
