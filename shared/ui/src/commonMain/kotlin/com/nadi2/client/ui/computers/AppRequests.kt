package com.nadi2.client.ui.computers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.computer.AppQuestion
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.ComputerApps
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * What the bot of the open chat asks of this computer's own apps, answered one at a time while that chat is
 * open and bots may use this computer. Only then does a message say that this computer is here to be asked.
 */
internal class AppRequests(
    private val computer: BotComputer,
    private val apps: ComputerApps,
    private val session: SessionManager,
    /** A bot asked something of one of the person's devices. */
    private val signals: Flow<Unit>,
    private val inFront: StateFlow<Boolean>,
) : ViewModel() {
    private data class Place(val botId: String, val spaceId: String?, val accessServed: Boolean)

    /** A question that waits, and whose answer it wants. */
    class Asked(val question: AppQuestion, private val answer: CompletableDeferred<Boolean>) {
        fun answer(allowed: Boolean) {
            answer.complete(allowed)
        }
    }

    private val place = MutableStateFlow<Place?>(null)

    var asked: Asked? by mutableStateOf(null)
        private set

    init {
        viewModelScope.launch {
            combine(place, computer.state.map { it.on == true }) { place, on -> place.takeIf { on } }.distinctUntilChanged().collectLatest(::follow)
        }
    }

    /** The bot whose chat is open; null while none is, or while the server has no such requests. */
    fun show(bot: ChatRow?, routes: Set<ServerRoute>) {
        place.value = bot?.takeIf { ServerRoute.DEVICE_REQUESTS in routes }?.let { Place(it.id, it.spaceId, ServerRoute.DEVICE_BOT_ACCESS in routes) }
    }

    private suspend fun follow(place: Place?) {
        session.deviceKey = null
        if (place == null) return
        try {
            answer(place)
        } finally {
            session.deviceKey = null
        }
    }

    private suspend fun answer(place: Place) = coroutineScope {
        // What the person chose for this bot is read again as the computer reaches the server and as the app comes back.
        launch {
            combine(computer.state.map { it.connected }, inFront) { connected, front -> connected to front }.distinctUntilChanged().collectLatest {
                session.deviceKey = apps.deviceKey.takeIf { apps.open(place.botId, place.accessServed) }
            }
        }
        // One that comes while a question is open is answered after it.
        val again = Channel<Unit>(Channel.CONFLATED).apply { trySend(Unit) }
        launch { signals.collect { again.trySend(Unit) } }
        launch { inFront.collect { if (it) again.trySend(Unit) } }
        val transport = session.appTransport { place.spaceId }
        for (signal in again) {
            inFront.first { it }
            apps.serve(transport, place.botId, place.accessServed, current = { this@AppRequests.place.value == place }, ask = ::ask)
        }
    }

    /**
     * Once the app is in front, as macOS's own question about an app takes the person out of it. The question
     * stays while they look something up elsewhere, and goes away with the time the server gives it.
     */
    private suspend fun ask(question: AppQuestion): Boolean {
        inFront.first { it }
        val answer = CompletableDeferred<Boolean>()
        asked = Asked(question, answer)
        try {
            return answer.await()
        } finally {
            asked = null
        }
    }

    override fun onCleared() {
        session.deviceKey = null
    }
}

/** Answers the bot [openBot], whose chat the person has open, about this computer's own apps, where it has any for bots. */
@Composable
internal fun ComputerAppRequests(session: SessionManager, store: ChatListStore, routes: Set<ServerRoute>, inFront: StateFlow<Boolean>, openBot: ChatRow?) {
    val computer = LocalBotComputer.current ?: return
    val apps = computer.apps ?: return
    val requests = viewModel(key = "app-requests") { AppRequests(computer, apps, session, store.deviceRequests, inFront) }
    LaunchedEffect(requests, openBot?.id, openBot?.spaceId, routes) { requests.show(openBot, routes) }
    val asked = requests.asked ?: return
    key(asked) { AppQuestionDialog(asked.question, openBot?.let { ComputerAsker(it.id, it.name, it.color) } ?: ComputerAsker(), asked::answer) }
}
