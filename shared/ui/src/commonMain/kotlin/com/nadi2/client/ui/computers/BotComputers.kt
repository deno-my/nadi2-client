package com.nadi2.client.ui.computers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewModelScope
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.computers.BotComputerStore
import com.nadi2.client.data.computers.ComputersApi
import com.nadi2.client.data.computers.ComputerState
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.photo.decodePhoto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The bots' computers in this window: the one that is open, and how each stands. */
@Stable
internal class BotComputers(
    /** The app can show a live screen here. */
    val live: Boolean,
    private val preferences: LocalPreferences,
    private val apiIn: (spaceId: String?) -> ComputersApi,
) : ViewModel() {
    val scope: CoroutineScope get() = viewModelScope

    /** What the server can do. */
    var routes: Set<ServerRoute> by mutableStateOf(emptySet())

    /** The bot whose computer is open; null while none is. */
    var open: ChatRow? by mutableStateOf(null)
        private set

    /** On a computer: over the whole window, not beside the chat. */
    var full: Boolean by mutableStateOf(false)
        private set

    /** How wide the app's window is, for what fits in it. */
    var windowWidth: Dp by mutableStateOf(0.dp)

    private var chatChosen: Boolean by mutableStateOf(preferences.boolean(KEY_CHAT) ?: false)

    /** The full window can show the chat beside the computer: the bot's own chat is the open one, and there is room. */
    val chatFits: Boolean get() = full && open?.let { chatOf(it) } != null && chatFitsFullWindow(windowWidth)

    /** The full window shows the open chat beside the computer. The chat stays where it is, and the rest of the window makes way for the two. */
    val chatShown: Boolean get() = chatFits && chatChosen

    /** The person shows or hides the chat in the full window. The app keeps the choice. */
    fun toggleChat() {
        chatChosen = !chatChosen
        preferences.setBoolean(KEY_CHAT, chatChosen)
    }

    /** What to go back to from the full window that Take control in the chat opened; null when the person chose the full window. */
    private var before: Before? by mutableStateOf(null)

    /** The computer that has the place beside the chat. One the chat opened over the window leaves the chat under it as it was. */
    val beside: ChatRow? get() = open.takeUnless { before == Before.CHAT }

    private enum class Before { CHAT, PANEL }

    /** On a computer: how a change or a save went, for a moment. It stays through a change to or from the full window. */
    var notice: String? by mutableStateOf(null)

    /** The open chat, for what its bot is doing and to ask something of it. */
    var chat: Pair<String, ThreadStore>? by mutableStateOf(null)

    /** The last picture of each bot's screen, where the live screen does not show. */
    val pictures = mutableStateMapOf<String, ImageBitmap>()

    private class Watched(val store: BotComputerStore) {
        var screens = 0
        var glances = 0
        var pictures: Job? = null
    }

    private val watched = HashMap<String, Watched>()

    /** The server shows computers. */
    val available: Boolean get() = servedBy(routes)

    fun servedBy(routes: Set<ServerRoute>): Boolean = ServerRoute.COMPUTER_STATUS in routes && ServerRoute.COMPUTER_SCREEN in routes

    val canControl: Boolean get() = ServerRoute.COMPUTER_CONTROL in routes

    fun of(bot: ChatRow): BotComputerStore = watchedOf(bot).store

    private fun watchedOf(bot: ChatRow) = watched.getOrPut(bot.id) { Watched(BotComputerStore(apiIn(bot.spaceId), bot.id, viewModelScope)) }

    /** The chat of [bot] while it is the open one. */
    fun chatOf(bot: ChatRow): ThreadStore? = chat?.takeIf { it.first == bot.id }?.second

    /**
     * Opens the computer of [bot], and with [control] takes control of it. [overWindow] shows it over the
     * whole window at once; closing it there or answering the bot then goes [back].
     */
    fun show(bot: ChatRow, control: Boolean = false, overWindow: Boolean = false) {
        if (open?.id != bot.id) close()
        if (overWindow && !full) {
            before = if (open == null) Before.CHAT else Before.PANEL
            full = true
        }
        open = bot
        if (control && !of(bot).state.value.controls) of(bot).takeControl()
    }

    /** The chat of [bot] closed: what showed its computer beside it closes too, unless it is a page of its own. */
    fun chatLeft(bot: ChatRow, store: ThreadStore, wide: Boolean) {
        if (chat?.second === store) chat = null
        if (wide && open?.id == bot.id) close()
    }

    /** The person changes between the full window and the place beside the chat. */
    fun resize() {
        full = !full
        before = null
    }

    /** The person closes it, which hands back control. The panel that Take control in the chat covered shows again. */
    fun leave() {
        if (before == Before.PANEL) open?.let { of(it).close() }
        if (!back()) close()
    }

    /** From a full window that Take control in the chat opened, back to what was there before. False when it is not one. */
    fun back(): Boolean {
        when (before ?: return false) {
            Before.CHAT -> close()
            Before.PANEL -> resize()
        }
        return true
    }

    /** Closes it, which hands back control. */
    fun close() {
        val bot = open ?: return
        open = null
        full = false
        before = null
        notice = null
        of(bot).close()
    }

    /** Someone looks at the computer of [bot], at its live [screen] or at how it stands. What it returns ends that. */
    fun look(bot: ChatRow, screen: Boolean): () -> Unit {
        val seen = watchedOf(bot)
        if (screen) seen.screens++ else seen.glances++
        seen.settle(bot.id)
        return {
            if (screen) seen.screens-- else seen.glances--
            seen.settle(bot.id)
        }
    }

    private fun Watched.settle(botId: String) {
        val live = screens > 0 && live
        if (screens + glances > 0) store.look(live) else store.lookAway()
        val still = screens + glances > 0 && !live
        if (!still) {
            pictures?.cancel()
            pictures = null
        } else if (pictures?.isActive != true) {
            pictures = viewModelScope.launch {
                while (true) {
                    if (store.state.value.status?.state == ComputerState.RUNNING) {
                        store.picture().getOrNull()?.let { decodePhoto(it.bytes) }?.let { this@BotComputers.pictures[botId] = it }
                        delay(PICTURE_MS)
                    } else {
                        delay(WAIT_MS)
                    }
                }
            }
        }
    }

    companion object {
        const val KEY_CHAT: String = "computer.chatInFullWindow"
        private const val PICTURE_MS = 5_000L
        private const val WAIT_MS = 500L
    }
}

/** Follows the computer of [bot] while this is on screen and the app is in sight. */
@Composable
internal fun WatchComputer(computers: BotComputers, bot: ChatRow, screen: Boolean) {
    LifecycleStartEffect(computers, bot.id, screen) {
        val stop = computers.look(bot, screen)
        onStopOrDispose { stop() }
    }
}
