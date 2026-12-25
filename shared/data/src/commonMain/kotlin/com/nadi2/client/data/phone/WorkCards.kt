package com.nadi2.client.data.phone

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One bot on the live card. */
@Serializable
data class WorkRow(
    val status: Status,
    /** The bot's name, or the group's. */
    val title: String,
    /** What it is doing, or what it asks. */
    val line: String,
    val spaceId: String,
    val botId: String? = null,
    val groupId: String? = null,
) {
    @Serializable
    enum class Status {
        @SerialName("working")
        WORKING,

        @SerialName("waiting")
        WAITING,
    }
}

/**
 * The live card of the bots at work, on the Lock Screen and in the Dynamic Island. The server's
 * pushes write the same state, so its names are the server's.
 */
@Serializable
data class WorkCard(
    /** How many are at work or wait for the person, which can be more than [rows]. */
    val count: Int,
    val waiting: Int,
    val rows: List<WorkRow>,
) {
    /** The state as the server's pushes write it. */
    fun encoded(): String = Nadi2Json.encodeToString(serializer(), this)

    companion object {
        /** The bots of [list] at work, those that wait for the person first; null when there are none. */
        fun of(list: ChatList): WorkCard? {
            val busy = list.spaces.flatMap { space -> space.rows.filter { it.kind == ChatRow.Kind.BOT && (it.waiting || it.working) }.map { space.spaceId to it } }
                .sortedWith(compareByDescending<Pair<String, ChatRow>> { (_, row) -> row.waiting }.thenByDescending { (_, row) -> row.updatedAt?.epochSeconds ?: 0 })
            if (busy.isEmpty()) return null
            return WorkCard(
                busy.size, busy.count { (_, row) -> row.waiting },
                busy.take(MAX_ROWS).map { (space, row) ->
                    // A question is the bot's newest words. What a working bot is doing only the server knows.
                    WorkRow(if (row.waiting) WorkRow.Status.WAITING else WorkRow.Status.WORKING, row.name, if (row.waiting) row.preview.take(MAX_LINE) else "", row.spaceId ?: space, botId = row.id)
                },
            )
        }

        private const val MAX_ROWS = 4
        private const val MAX_LINE = 120
    }
}

/** What iOS does with the live card. Each call may come on any thread. */
interface LiveCards {
    /** Shows [card], unless one shows already. */
    fun start(card: WorkCard)

    /** Hands the showing card's token over again, and the one for starting cards. */
    fun refresh()

    fun end()

    /** Ends the card, unless it was asked about again after [request]. */
    fun endUnfollowed(request: Int)
}

/**
 * Keeps the live card of the bots at work in step with the server, which updates and ends it, and
 * starts one when work begins on another device. The app only starts a card of its own while it is
 * in front, the one time iOS allows it.
 *
 * @param transport requests as who is signed in, also when iOS woke the app in the background; null when nobody is.
 */
class WorkCards(private val phone: LiveCards, private val preferences: LocalPreferences, private val scope: CoroutineScope, private val transport: suspend () -> AppApiTransport?) {
    private val mutableOn = MutableStateFlow(preferences.boolean(KEY) ?: true)

    /** Whether the person wants the card. */
    val on: StateFlow<Boolean> = mutableOn.asStateFlow()

    private val mutableAvailable = MutableStateFlow(false)

    /** Whether the server can follow the card, so that the choice is worth showing. */
    val available: StateFlow<Boolean> = mutableAvailable.asStateFlow()

    fun setOn(on: Boolean) {
        if (on == mutableOn.value) return
        preferences.setBoolean(KEY, on)
        mutableOn.value = on
        if (!on) phone.end()
    }

    /** Follows the bots of [chats] while someone is signed in, until cancelled. Does nothing on a server that cannot follow the card. */
    suspend fun follow(routes: Set<ServerRoute>, chats: Flow<ChatList>, inFront: Flow<Boolean>): Unit = coroutineScope {
        mutableAvailable.value = ServerRoute.FOLLOW_WORK in routes
        if (!available.value) return@coroutineScope
        launch {
            // The server may have ended the work while the app was away. While off, it forgets this phone again each time, as an earlier request may have failed.
            combine(inFront, on) { front, on -> front to on }.distinctUntilChanged().collect { (front, on) ->
                if (!front) return@collect
                if (on) phone.refresh() else if (ServerRoute.START_WORK_CARDS in routes) launch { post(STOP_STARTS, JsonObject(emptyMap()), Done.serializer()) }
            }
        }
        var atWork: Set<String>? = null
        combine(chats, inFront) { list, front -> list to front }.collect { (list, front) ->
            val now = list.spaces.flatMap { it.rows }.filter { it.working && it.kind == ChatRow.Kind.BOT }.mapTo(mutableSetOf()) { it.id }
            val before = atWork
            atWork = now
            // What was going on before the app opened has its card already, or the person closed it.
            if (before == null || !front || !on.value || (now - before).isEmpty()) return@collect
            // Asked first: a card's token comes only after it shows, and one nothing updates would stay for hours.
            if (ask(null) != true || !on.value) return@collect
            WorkCard.of(list)?.let(phone::start)
        }
    }

    /** iOS gave the showing card its [token], or another one. [request] numbers the question, as a later answer decides. */
    fun cardToken(token: String, request: Int) {
        // The server can still start a card after the person turned them off.
        if (!on.value) return phone.end()
        scope.launch { if (ask(token) == false) phone.endUnfollowed(request) }
    }

    /** iOS gave this phone the [token] a card is started with, or another one. */
    fun startToken(token: String) {
        if (!on.value) return
        scope.launch { post(ServerRoute.START_WORK_CARDS.path, JsonObject(mapOf("token" to JsonPrimitive(token))), Done.serializer()) }
    }

    /** Whether the server keeps the card with [token] up to date, or with null whether it could keep one; null when it did not answer. */
    private suspend fun ask(token: String?): Boolean? {
        val body = JsonObject(listOfNotNull(token?.let { "token" to JsonPrimitive(it) }).toMap())
        return when (val answer = post(ServerRoute.FOLLOW_WORK.path, body, Following.serializer())) {
            is Nadi2Result.Success -> answer.value.following
            // A server without the route follows nothing. Any other failure proves nothing; the next time the app opens asks again.
            is Nadi2Result.Failure -> if ((answer.error as? Nadi2Error.Http)?.status == 404) false else null
            null -> false
        }
    }

    private suspend fun <T> post(path: String, body: JsonObject, answer: KSerializer<T>): Nadi2Result<T>? =
        transport()?.send("POST", path, emptyList(), body, JsonObject.serializer(), answer)

    @Serializable
    private class Following(val following: Boolean)

    @Serializable
    private class Done(val ok: Boolean = true)

    companion object {
        /** Where the choice is kept. */
        const val KEY = "nadi2.workActivity"

        /** Beside [ServerRoute.START_WORK_CARDS]: the server starts no more cards on this phone. */
        const val STOP_STARTS = "/notifications/work-activity/starts/remove"
    }
}
