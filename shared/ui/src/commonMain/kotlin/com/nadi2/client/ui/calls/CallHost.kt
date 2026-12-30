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
import com.nadi2.client.data.calls.CallEnd
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.calls.CallState
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.RunErrorFixes
import com.nadi2.client.ui.cards.CardPlace
import com.nadi2.client.ui.key
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What came of asking for a call. */
sealed interface CallStart {
    /** The call is under way. All the screens show of it is in [state]. */
    class Began(val state: StateFlow<CallState>, val hangUp: () -> Unit, val mute: (Boolean) -> Unit) : CallStart {
        constructor(call: CallSession) : this(call.state, call::hangUp, call::mute)
    }

    /** The person has not let the app use the microphone. */
    data object NoMicrophone : CallStart
}

/** Starts a call with [bot][start], whose messages it reads and writes in the chat it is given. */
fun interface CallStarter {
    suspend fun start(bot: ChatRow, chat: ThreadStore): CallStart
}

/** The call the screens show, with [bot], whose [chat] stays open for as long. */
class OpenCall internal constructor(val bot: ChatRow, internal val chat: ThreadStore, private val began: CallStart.Began) {
    val state: StateFlow<CallState> get() = began.state

    fun hangUp() = began.hangUp()

    fun mute(muted: Boolean) = began.mute(muted)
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
) {
    enum class Why { IN_MEETING, NOT_ALLOWED }
}

/** What a call needs of the home around it. */
internal class CallHome(
    val wide: Boolean,
    /** What helps when the bot cannot answer. */
    val fixes: RunErrorFixes,
    /** Null where the server has no voice settings. */
    val onVoiceSettings: (() -> Unit)?,
    val onOpenPlace: (botId: String, CardPlace) -> Unit,
    val contacts: suspend (ChatRow) -> List<VaultItem>,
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

    /** On a phone something without a message box lies over the open chat. */
    internal var chatCovered: Boolean by mutableStateOf(false)

    private var starting: Job? = null

    /** Calls [bot] and shows the call, large if it is to be [full]. One that goes on is left as it is. */
    internal fun start(bot: ChatRow, full: Boolean) {
        val home = home ?: return
        if (starting?.isActive == true || call?.state?.value?.let { it.end == null } == true) return
        problem = null
        if (microphone.user.value == MicrophoneUser.MEETING) {
            problem = CallProblem(CallProblem.Why.IN_MEETING, bot.key)
            return
        }
        close()
        starting = scope.launch {
            val chat = home.openChat(bot)
            var began: CallStart.Began? = null
            try {
                began = starter.start(bot, chat) as? CallStart.Began
            } finally {
                if (began == null) home.leaveChat(chat)
            }
            if (began == null) {
                problem = CallProblem(CallProblem.Why.NOT_ALLOWED, bot.key)
                return@launch
            }
            call = OpenCall(bot, chat, began)
            this@CallHost.full = full
        }
    }

    /** Calls the same bot again, and shows that as this call was shown. */
    internal fun again() {
        call?.let { start(it.bot, full) }
    }

    /** Takes a call that is over off the screen. */
    internal fun close() {
        val closed = call ?: return
        call = null
        full = false
        home?.leaveChat?.invoke(closed.chat)
    }

    /** The home goes, as when the person signs out, and the call with it. */
    internal fun leave() {
        starting?.cancel()
        call?.hangUp()
        close()
        problem = null
        home = null
    }
}

/** The calls of the app. Null while it has none, as in every build so far. */
val LocalCalls = staticCompositionLocalOf<CallHost?> { null }
