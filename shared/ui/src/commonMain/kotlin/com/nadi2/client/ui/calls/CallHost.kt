package com.nadi2.client.ui.calls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.calls.CallEnd
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.calls.CallState
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.RunErrorFixes
import com.nadi2.client.ui.cards.CardPlace
import com.nadi2.client.ui.key
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What came of asking for a call. */
sealed interface CallStart {
    /** The call is under way. All the screens show of it is in [state]. */
    class Began(val state: StateFlow<CallState>, val hangUp: () -> Unit, val mute: (Boolean) -> Unit) : CallStart {
        constructor(call: CallSession) : this(call.state, call::hangUp, call::mute)
    }

    /** The person has not let the app use the microphone. */
    data object NoMicrophone : CallStart

    /** Nothing speaks for this bot, or nothing writes down what the person says. */
    data object NoVoice : CallStart

    /** The server or the person said no, and [error] says why. */
    class Refused(val error: Nadi2Error) : CallStart
}

/** What a call takes from the app around it. */
class CallNeeds(
    /** How fast the bot speaks. */
    val speed: Flow<Float> = emptyFlow(),
    /** The language the person speaks, such as `ms`. */
    val language: () -> String? = { null },
    /** What is said when the bot cannot answer. */
    val tell: (RunFailure) -> String = { "" },
)

/** Starts a call with [bot][start], whose messages it reads and writes in the chat it is given. */
fun interface CallStarter {
    /** Asks for all a call needs, one after the other, and then calls. Cancelling it before that starts none. */
    suspend fun start(bot: ChatRow, chat: ThreadStore, home: CallNeeds): CallStart

    /** A call goes on, or the server is still being told of its end. */
    val busy: Boolean get() = false

    /** Hangs up, and waits a moment for the server to know. */
    suspend fun hangUpFirst() {}

    /** The home of the call is gone. */
    fun leave() {}
}

/** The call the screens show, with [bot], whose [chat] stays open for as long. */
@Stable
class OpenCall internal constructor(val bot: ChatRow, internal val chat: ThreadStore) {
    /** Null while it is asked for all it needs. */
    private var began: CallStart.Began? by mutableStateOf(null)
    private val before = MutableStateFlow(CallState())
    private var given = false

    val state: StateFlow<CallState> get() = began?.state ?: before

    /** False when it was hung up meanwhile. */
    internal fun begin(call: CallStart.Began): Boolean {
        if (before.value.end != null) {
            call.hangUp()
            return false
        }
        if (before.value.muted) call.mute(true)
        began = call
        return true
    }

    fun hangUp() {
        began?.hangUp() ?: before.update { it.copy(end = CallEnd.HungUp) }
    }

    fun mute(muted: Boolean) {
        began?.mute(muted) ?: before.update { it.copy(muted = muted) }
    }

    /** Gives the chat back once, however often it is asked to. */
    internal fun giveBack(leave: (ThreadStore) -> Unit) {
        if (given) return
        given = true
        leave(chat)
    }
}

/** [test] of the call's state. The caller is drawn again only when the answer changes, and not for each word that is said. */
@Composable
internal fun OpenCall.whether(test: (CallState) -> Boolean): Boolean {
    val now = state.collectAsStateWithLifecycle()
    val answer by remember(this) { derivedStateOf { test(now.value) } }
    return answer
}

/** Whether the call is over in a way that needs no word: somebody hung up. */
internal val CallState.leavesQuietly: Boolean get() = end == CallEnd.HungUp || end == CallEnd.ByBot

/** Why the call button started none. */
internal class CallProblem(
    val why: Why,
    /** The key of the chat whose button was pressed. */
    val chat: Any,
    val error: Nadi2Error? = null,
) {
    enum class Why { IN_MEETING, IN_USE, NOT_ALLOWED, NO_VOICE, REFUSED }
}

/** What a call needs of the home around it. */
internal class CallHome(
    val wide: Boolean,
    /** What helps when the bot cannot answer. */
    val fixes: RunErrorFixes,
    /** Opens the settings of the voice that applies in a space. Null where the server has none. */
    val onVoiceSettings: ((spaceId: String?) -> Unit)?,
    val onOpenPlace: (botId: String, CardPlace) -> Unit,
    val contacts: suspend (ChatRow) -> List<VaultItem>,
    val needs: CallNeeds,
    /** The bot's chat, followed until it is given back to [leaveChat]. */
    val openChat: (ChatRow) -> ThreadStore,
    val leaveChat: (ThreadStore) -> Unit,
)

/**
 * The call of the app as its screens share it, so that it goes on wherever the person goes. [starter]
 * makes the calls. Without a host in [LocalCalls] the app shows nothing of calls and starts none.
 */
@Stable
class CallHost(private val scope: CoroutineScope, private val starter: CallStarter, private val microphone: MicrophoneTurn = MicrophoneTurn.device) {
    var call: OpenCall? by mutableStateOf(null)
        private set

    /** The call is shown large, and not as a bar. */
    var full: Boolean by mutableStateOf(false)
        internal set

    internal var problem: CallProblem? by mutableStateOf(null)
    internal val microphoneUser: StateFlow<MicrophoneUser?> get() = microphone.user
    internal var home: CallHome? by mutableStateOf(null)

    /** Whether the server of who is signed in has calls. */
    internal var offered: Boolean by mutableStateOf(false)

    /** On a phone something without a message box lies over the open chat. */
    internal var chatCovered: Boolean by mutableStateOf(false)

    private var starting: Job? = null

    /** A call goes on, or is about to. */
    val goesOn: Boolean get() = call?.state?.value?.let { it.end == null } == true

    /** Calls [bot] and shows the call, large if it is to be [full]. One with another bot ends first, and one with this bot is left as it is. */
    internal fun start(bot: ChatRow, full: Boolean) {
        val home = home ?: return
        if (goesOn && call?.bot?.key == bot.key) return
        problem = null
        val why = when (microphone.user.value) {
            null, MicrophoneUser.CALL -> null
            MicrophoneUser.MEETING -> CallProblem.Why.IN_MEETING
            MicrophoneUser.DICTATION, MicrophoneUser.VOICE_MESSAGE -> CallProblem.Why.IN_USE
        }
        if (why != null) {
            problem = CallProblem(why, bot.key)
            return
        }
        if (goesOn) call?.hangUp()
        close()
        val open = OpenCall(bot, home.openChat(bot))
        call = open
        this.full = full
        starting = scope.launch {
            val start = starter.start(bot, open.chat, home.needs)
            if (start is CallStart.Began) {
                open.begin(start)
                return@launch
            }
            // Hung up meanwhile, nobody waits for the reason.
            if (call !== open || open.state.value.end != null) return@launch
            close()
            when (start) {
                CallStart.NoMicrophone -> problem = CallProblem(CallProblem.Why.NOT_ALLOWED, bot.key)
                CallStart.NoVoice -> home.onVoiceSettings?.invoke(bot.spaceId) ?: run { problem = CallProblem(CallProblem.Why.NO_VOICE, bot.key) }
                is CallStart.Refused -> problem = CallProblem(CallProblem.Why.REFUSED, bot.key, start.error)
                is CallStart.Began -> Unit
            }
        }
    }

    /** Calls the same bot again, and shows that as this call was shown. */
    internal fun again() {
        call?.let { start(it.bot, full) }
    }

    /** Takes a call that is over, or that never began, off the screen. */
    internal fun close() {
        starting?.cancel()
        val closed = call ?: return
        call = null
        full = false
        home?.leaveChat?.let(closed::giveBack)
    }

    /** Before the person signs out: the call ends while the server can still be told. */
    internal suspend fun signingOut() {
        starting?.cancel()
        call?.hangUp()
        starter.hangUpFirst()
    }

    /** Before the app quits: ends a call that goes on, and then does [quit]. False when there is none, and nothing was done. */
    fun endsBefore(quit: () -> Unit): Boolean {
        if (!goesOn && !starter.busy) return false
        scope.launch {
            signingOut()
            quit()
        }
        return true
    }

    /** The home goes, as when the person is signed out or opens another organization, and the call with it. */
    internal fun leave() {
        starter.leave()
        close()
        problem = null
        offered = false
        home = null
    }
}

/** The calls of the app. Null where it has none, as in every release (see [CALLS]). */
val LocalCalls = staticCompositionLocalOf<CallHost?> { null }
