package com.nadi2.client.ui.phone

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.phone.Arrival
import com.nadi2.client.data.phone.Arrivals
import com.nadi2.client.data.phone.CalendarQuestion
import com.nadi2.client.data.phone.DeviceCalendar
import com.nadi2.client.data.phone.HomeShelf
import com.nadi2.client.data.phone.WorkCards
import com.nadi2.client.ui.ChatDrafts
import com.nadi2.client.ui.LocalAppLanguage
import com.nadi2.client.ui.LocalAppShell
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What an iPhone shows and takes outside the app: widgets, the share sheet, Siri, the live card of
 * the bots at work, and the phone's own Calendar and Reminders. A part that is null is not there.
 */
class PhoneSystem(
    val shelf: BotShelf? = null,
    val arrivals: Arrivals = Arrivals(),
    val work: WorkCards? = null,
    val calendar: DeviceCalendar? = null,
    /** Called with the [Arrival.key] of what is now in its chat's message box, or has no chat any more. */
    val onWordsKept: (key: String) -> Unit = {},
    /** Called when the chats or the Space shown change, for an Apple Watch that shows them too. */
    val onChats: () -> Unit = {},
)

/** The phone the home runs on; null on a computer, on Android and in the browser. */
val LocalPhoneSystem = staticCompositionLocalOf<PhoneSystem?> { null }

/**
 * Keeps the phone's own places in step with the home while someone is signed in.
 *
 * @param shownSpace the Space the home shows.
 * @param openBot the bot whose chat the person has in front of them; null when none.
 * @param onShow opens a chat over whatever is open.
 * @param onElsewhere goes to the organization a chat is in when that is not the one in use; false when the person is in none that has it.
 */
@Composable
internal fun PhoneSystemLinks(
    session: SessionManager,
    store: ChatListStore,
    list: ChatList,
    routes: Set<ServerRoute>,
    drafts: ChatDrafts,
    inFront: StateFlow<Boolean>,
    shownSpace: String?,
    openBot: ChatRow?,
    onShow: (ChatRow) -> Unit,
    onElsewhere: suspend (spaceId: String?, botId: String) -> Boolean,
) {
    val phone = LocalPhoneSystem.current ?: return
    phone.shelf?.let { shelf ->
        val shell = LocalAppShell.current
        val language = LocalAppLanguage.current
        LaunchedEffect(shelf, list, language) { if (store.state.value.loaded && !store.state.value.loading) shelf.show(withContext(Dispatchers.Default) { HomeShelf.of(list, language) }, shell.faceOf) }
    }
    LaunchedEffect(phone, list, shownSpace) { if (store.state.value.loaded && !store.state.value.loading) phone.onChats() }
    phone.work?.let { work -> LaunchedEffect(work, store, routes) { work.follow(routes, store.state.filter { !it.loading }.map { it.list }.distinctUntilChanged(), inFront) } }
    val show by rememberUpdatedState(onShow)
    val elsewhere by rememberUpdatedState(onElsewhere)
    LaunchedEffect(phone, store, drafts) {
        phone.arrivals.waiting.collect { waiting ->
            for (arrival in waiting) {
                if (!arrival.opens) inFront.first { it }
                // The server's own list: the one the device keeps may lack the chat, and what was shared would be dropped.
                store.state.first { !it.loading && !it.unreachable }
                fun row() = store.state.value.list.spaces.flatMap { it.rows }.firstOrNull { it.kind == ChatRow.Kind.BOT && it.id == arrival.botId }
                if (row() == null) store.refresh()
                val row = row()
                // In another organization the home starts over, and finds it still waiting.
                if (row == null && phone.arrivals.seekElsewhere(arrival) && elsewhere(arrival.spaceId, arrival.botId)) return@collect
                if (!phone.arrivals.take(arrival)) continue
                if (row == null) arrival.files.forEach { it.discard() } else drafts.of(row).let { draft ->
                    draft.text.addBelow(arrival.text)
                    if (arrival.files.isNotEmpty()) draft.files?.add(arrival.files)
                }
                // Not before, as it stays on the device only until then.
                arrival.key?.let(phone.onWordsKept)
                if (row == null) continue
                if (arrival.opens) show(row)
            }
        }
    }
    phone.calendar?.let { CalendarRequests(it, session, store, routes, inFront, openBot) }
}

/** Puts [words] under what is typed already, with the cursor after them. */
private fun TextFieldState.addBelow(words: String) {
    if (words.isBlank()) return
    edit {
        if (length > 0) append(if (toString().endsWith('\n')) "" else "\n")
        append(words.trim())
        placeCursorAtEnd()
    }
}

/** Answers what the bot of the open chat asks of the phone's Calendar and Reminders, one question at a time. */
@Composable
private fun CalendarRequests(calendar: DeviceCalendar, session: SessionManager, store: ChatListStore, routes: Set<ServerRoute>, inFront: StateFlow<Boolean>, openBot: ChatRow?) {
    val served = ServerRoute.DEVICE_REQUESTS in routes
    DisposableEffect(session, served) {
        session.deviceKey = calendar.deviceKey.takeIf { served }
        onDispose { session.deviceKey = null }
    }
    if (!served || openBot == null) return
    var asked by remember { mutableStateOf<Pair<CalendarQuestion, CompletableDeferred<Boolean>>?>(null) }
    val front by inFront.collectAsStateWithLifecycle()
    LaunchedEffect(calendar, openBot.id, openBot.spaceId, front) {
        if (!front) return@LaunchedEffect
        // A signal that comes while a question is open is answered after it.
        val again = Channel<Unit>(Channel.CONFLATED).apply { trySend(Unit) }
        launch { store.deviceRequests.collect { again.trySend(Unit) } }
        val transport = session.appTransport { openBot.spaceId }
        for (signal in again) calendar.serve(transport, openBot.id, { inFront.value }) { question ->
            val answer = CompletableDeferred<Boolean>()
            asked = question to answer
            try {
                answer.await()
            } finally {
                asked = null
            }
        }
    }
    asked?.let { (question, answer) -> CalendarQuestionDialog(question, onAnswer = { answer.complete(it) }) }
}
