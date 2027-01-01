package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.ui.speech.VoiceTyping
import kotlin.concurrent.Volatile
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How a bot looks, for the shell to draw it outside the window (see `BotAvatar`). */
@Immutable
data class BotFace(val id: String, val color: String?, /** Its photo, where it has one that could be read. */ val photo: ImageBitmap? = null)

/** A bot the shell offers to open from outside the window. */
@Immutable
data class RecentBot(val id: String, val name: String, val spaceId: String?, val unread: Boolean)

/** The bots of [rows] the shell offers: the [RECENT_BOTS] with the newest news. */
internal fun recentBots(rows: List<ChatRow>, now: Instant): List<RecentBot> = rows
    .filter { it.kind == ChatRow.Kind.BOT && !it.isSnoozed(now) }
    .sortedByDescending { it.updatedAt }
    .take(RECENT_BOTS)
    .map { RecentBot(it.id, it.name, it.spaceId, it.unread) }

private const val RECENT_BOTS = 5

/** What the signed-in home tells the platform shell, for what the shell shows outside the window. Empty while nobody is signed in. */
class AppShell {
    /** Reads how a bot of the chat list looks; null for one that is not in it. */
    @Volatile
    var faceOf: suspend (botId: String) -> BotFace? = NoFace
        internal set

    /** Whether a reply is being written in the open chat, which a restart would cut off. */
    @Volatile
    var busy: Boolean = false
        internal set

    /** Whether something in the window asks the person: a card, or a question over the rest. Such a window makes no way for a bot. For the drawing thread. */
    val asking: Boolean get() = asked > 0
    internal var asked = 0

    /** The bots with the newest news in any Space, newest first, without the snoozed ones; null while nobody is signed in. */
    val recentBots: StateFlow<List<RecentBot>?> get() = mutableRecentBots
    internal val mutableRecentBots = MutableStateFlow<List<RecentBot>?>(null)

    /** The bots Point and Ask can ask, the one to begin with first; null while nobody is signed in. */
    val pointBots: StateFlow<List<PointBot>?> get() = mutablePointBots
    internal val mutablePointBots = MutableStateFlow<List<PointBot>?>(null)

    /** Holds the chat of a bot for Point and Ask; null for a bot that is gone. It is null itself while nobody is signed in and on a server that takes no such question. */
    @Volatile
    var pointChat: ((PointBot) -> PointChat?)? = null
        internal set

    /** Voice typing in the chat of a bot for Point and Ask, for as long as the scope lives; null where that chat has none. It is null itself while nobody is signed in. */
    @Volatile
    var pointVoice: ((PointBot, CoroutineScope) -> VoiceTyping?)? = null
        internal set

    /** What messages need to be drawn as in the app, around them where the shell draws some outside the window. */
    var aroundMessages: @Composable (@Composable () -> Unit) -> Unit by mutableStateOf(Bare)
        internal set

    internal fun clear() {
        faceOf = NoFace
        busy = false
        mutableRecentBots.value = null
        mutablePointBots.value = null
        pointChat = null
        pointVoice = null
        aroundMessages = Bare
    }

    private companion object {
        val NoFace: suspend (String) -> BotFace? = { null }
        val Bare: @Composable (@Composable () -> Unit) -> Unit = { it() }
    }
}

/** The shell the home reports to. */
val LocalAppShell = staticCompositionLocalOf { AppShell() }

/** Has the shell know that the person is asked something while this is drawn and [asks]. */
@Composable
internal fun AsksPerson(asks: Boolean = true) {
    val shell = LocalAppShell.current
    if (asks) DisposableEffect(shell) {
        shell.asked++
        onDispose { shell.asked-- }
    }
}
