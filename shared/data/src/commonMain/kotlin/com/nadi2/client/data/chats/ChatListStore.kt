package com.nadi2.client.data.chats

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.LiveUpdate
import com.nadi2.client.api.app.GroupsUpdateRequest
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsMarkReadRequest
import com.nadi2.client.api.app.ThreadsMarkReadResponse
import com.nadi2.client.api.app.ThreadsMarkUnreadRequest
import com.nadi2.client.api.notificationUpdates
import com.nadi2.client.api.snoozeThread
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.data.OfflineNotice
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.answered
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.SectionChange
import com.nadi2.client.data.chats.ChatList.Companion.oneLine
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.offline.KeptList
import com.nadi2.client.data.spaces.AppApiSpaces
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.data.serverRoutes
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.toChatMessage
import com.nadi2.client.data.thread.userVisibleMessages
import io.ktor.http.encodeURLPathPart
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** What the chat list screen shows. */
data class ChatListState(
    val list: ChatList = ChatList.EMPTY,
    /** True until the first answer (or failure) of `GET /spaces`. */
    val loading: Boolean = true,
    /** The device is looking for the list it keeps, which takes a moment not worth a word. */
    val opening: Boolean = false,
    /** True while a refresh the person asked for (pull to refresh) is running. */
    val refreshing: Boolean = false,
    /** The last load failed for a reason other than the connection; shown with Try again. */
    val error: Nadi2Error? = null,
    /** The server could not be reached on the last load; the list shown is the last one loaded. */
    val unreachable: Boolean = false,
    /** False while the live connection is down; the list may be out of date. */
    val live: Boolean = false,
    /** The live connection dropped and has stayed down for a few seconds. */
    val dropped: Boolean = false,
    /** The live connection dropped and is being tried again right now, not waiting for the next try. */
    val reconnecting: Boolean = false,
) {
    /** Loaded at least once, so the list (possibly empty) can be shown. */
    val loaded: Boolean get() = !loading || list.spaces.isNotEmpty()

    /** Offline, by the rule in [OfflineNotice]. A live connection still being opened is not offline. */
    val offline: Boolean get() = unreachable || dropped

    /** Offline, and a try to reach the server is under way. */
    val trying: Boolean get() = refreshing || reconnecting

    /** The account has no chats at all (not just none matching a search). */
    val empty: Boolean get() = !loading && error == null && !unreachable && list.isEmpty
}

/** A chat as a file: its name and its words in Markdown. */
@Serializable
data class ExportedChat(val fileName: String, val markdown: String)

/**
 * Loads the chat list from `GET /spaces` and keeps it current: it listens to the account's
 * notification stream and loads again when the server signals a change, and after every reconnect
 * to catch up on what was missed.
 *
 * Changes to a chat (read, pinned, snoozed, archived) show at once and go to the server one at a
 * time, in the order they were made. Until the server has one, lists loaded meanwhile show it too;
 * when the server refuses it, the chat goes back to what the server last said.
 *
 * A reply in the chat the person has open ([opened]) while the app is in front ([inFront]) is not
 * unread in [state], so no count, row or badge made from it shows one.
 *
 * @param transportIn The App API acting in the space with that id, or in the one the session opened for null.
 * @param onSessionRefused Called when the server refuses the session, so the app can sign out.
 * @param kept The list the device keeps: it shows first, until the server answers.
 */
class ChatListStore(
    private val transportIn: (String?) -> AppApiTransport,
    private val scope: CoroutineScope,
    private val onSessionRefused: suspend () -> Unit = {},
    private val refreshDebounceMillis: Long = 300,
    private val kept: KeptList? = null,
) {
    private val mutableState = MutableStateFlow(ChatListState(opening = kept != null))
    private val mutableAlerts = MutableSharedFlow<ChatAlert>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val loadLock = Mutex()
    private val sendLock = Mutex()
    private val transports = HashMap<String?, AppApiTransport>()
    private val api = Nadi2AppApi(transports.getOrPut(null) { transportIn(null) })
    /** The list as the server last gave it, and the changes on top of it. */
    private var serverList = ChatList.EMPTY
    private val edits = MutableStateFlow<List<Edit>>(emptyList())
    private var open: OpenChat? = null
    private var front = true
    private var watchJob: Job? = null
    /** Previews read from bots' chats, by bot id, with the [ChatRow.updatedAt] they were read at. */
    private val questions = HashMap<String, Pair<Instant?, String>>()
    private val questionLock = Mutex()
    /** What [readBots] read, by bot id. */
    private var details = emptyMap<String, BotDetail>()
    /** Ends the live connection's wait between tries. */
    private val wake = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val notice = OfflineNotice(scope) { failed, dropped ->
        mutableState.update { it.copy(unreachable = failed, dropped = dropped, loading = it.loading && !failed) }
    }
    private var again: Job? = null

    val state: StateFlow<ChatListState> = mutableState.asStateFlow()

    private val mutableRoutes = MutableStateFlow<Set<ServerRoute>>(emptySet())
    private var routesKnown = false

    /** What this server can do beyond the usual; empty until it has said so. */
    val routes: StateFlow<Set<ServerRoute>> = mutableRoutes.asStateFlow()

    private suspend fun loadRoutes() {
        if (routesKnown) return
        serverRoutes(transport(null))?.let {
            mutableRoutes.value = it
            routesKnown = true
            kept?.routes(it.map { route -> route.name })
        }
    }

    /** Shows the list the device keeps, before the server is asked. */
    private suspend fun showKept() {
        val last = kept?.open()
        if (last != null && state.value.loading) {
            serverList = ChatList.from(last.list)
            last.questions.forEach { (botId, read) -> questions[botId] = read.first?.let { Instant.parseOrNull(it) } to read.second }
            if (!routesKnown) mutableRoutes.value = last.routes.mapNotNullTo(HashSet()) { name -> ServerRoute.entries.firstOrNull { it.name == name } }
            showList()
        }
        mutableState.update { it.copy(opening = false) }
    }

    /** The server's chat alerts (a bot replied, failed or needs help) as they arrive, for system notifications. */
    val alerts: SharedFlow<ChatAlert> = mutableAlerts.asSharedFlow()

    private val mutableRoutineChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** A routine was made, changed or deleted, or a run started or ended: an open routine list reads again. */
    val routineChanges: SharedFlow<Unit> = mutableRoutineChanges.asSharedFlow()

    private val mutableBoardChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** A board, an item or a pin was changed by a bot or on another device, or may have been while the connection was down. */
    val boardChanges: SharedFlow<Unit> = mutableBoardChanges.asSharedFlow()

    private val mutableCardChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** A card may have begun or stopped to wait for the person, here or elsewhere, also while the connection was down. */
    val cardChanges: SharedFlow<Unit> = mutableCardChanges.asSharedFlow()

    private val mutableDeviceRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** A bot asked something of a device of this account, such as its calendar. */
    val deviceRequests: SharedFlow<Unit> = mutableDeviceRequests.asSharedFlow()

    /** Marks a chat read or unread (`POST /thread/read` or `/thread/unread`). The open chat marked unread stays so until it is opened again or marked read. */
    suspend fun setUnread(row: ChatRow, unread: Boolean): Nadi2Result<Unit> {
        val open = open?.takeIf { it.isOf(row) }
        val before = open?.keptUnread == true
        open?.keptUnread = unread
        return change(row, { it.copy(unread = unread) }) { transport ->
            val api = Nadi2AppApi(transport)
            val result = if (unread) {
                api.threadsMarkUnread(ThreadsMarkUnreadRequest(botId = row.botId, groupId = row.groupId)).map { }
            } else {
                api.threadsMarkRead(ThreadsMarkReadRequest(botId = row.botId, groupId = row.groupId)).map { }
            }
            if (result is Nadi2Result.Failure) open?.keptUnread = before
            result
        }
    }

    /** The chat the person has open. */
    private class OpenChat(private val kind: ChatRow.Kind, private val id: String) {
        /** It was read since it was opened, so what is unread in it came after that. */
        var caughtUp = false

        /** The person marked it unread while it was open. */
        var keptUnread = false

        fun isOf(row: ChatRow) = row.kind == kind && row.id == id
        fun inList(list: ChatList) = list.row(kind, id)
        fun readIn(list: ChatList) = if (inList(list)?.unread == true) list.withRow(kind, id) { it.copy(unread = false) } else list
    }

    /** The chat [row] is on screen until [closed], and is marked read as its messages come in ([read]). */
    fun opened(row: ChatRow) {
        open = OpenChat(row.kind, row.id)
        showList()
    }

    fun closed(row: ChatRow) {
        if (open?.isOf(row) != true) return
        open = null
        showList()
    }

    /** The person chose the chat [row] in the list. When it is open already and they had marked it unread, that reads it. */
    fun chosen(row: ChatRow) {
        if (open?.let { it.isOf(row) && it.keptUnread } == true) scope.launch { setUnread(row, false) }
    }

    /** Whether the person has the app in front of them: what comes in while they do not is unread, also in the open chat. */
    fun inFront(active: Boolean) {
        front = active
        showList()
    }

    /**
     * Marks the open chat read, as its messages were shown, and answers what the server says. It is
     * read here at once, and closing the chat does not stop the request. Null when the server did not
     * take it, or when the person keeps the chat unread.
     */
    fun read(row: ChatRow): Deferred<ThreadsMarkReadResponse?> {
        val answer = CompletableDeferred<ThreadsMarkReadResponse?>()
        if (open?.let { it.isOf(row) && it.keptUnread } == true) return answer.apply { complete(null) }
        changing(row, { it.copy(unread = false) }) { transport ->
            Nadi2AppApi(transport).threadsMarkRead(ThreadsMarkReadRequest(botId = row.botId, groupId = row.groupId))
                .also { answer.complete(it.getOrNull()) }.map { }
        }.invokeOnCompletion { answer.complete(null) }
        return answer
    }

    /** Puts a chat among the pinned ones, or takes it out (`POST /bots/{botId}` or `/groups/{groupId}`). */
    suspend fun setPinned(row: ChatRow, pinned: Boolean): Nadi2Result<Unit> = change(row, { it.copy(pinned = pinned) }) { transport ->
        when (row.kind) {
            ChatRow.Kind.BOT -> AppApiBotRepository(transport).update(row.id, BotChanges(pinned = pinned)).map { }
            ChatRow.Kind.GROUP -> GroupsApi(transport).update(row.id, GroupsUpdateRequest(pinned = pinned)).map { }
        }
    }

    /** Puts a chat away until [until], or brings it back now with null (`POST /thread/snooze`). */
    suspend fun snooze(row: ChatRow, until: Instant?): Nadi2Result<Unit> = change(row, { it.copy(snoozedUntil = until) }) { transport ->
        transport.snoozeThread(row.botId, row.groupId, until?.toString())
    }

    /** Takes a bot out of the list; its chat and memories are kept (`POST /bots/{botId}/archive`). */
    suspend fun archive(row: ChatRow): Nadi2Result<Unit> = row.ifBot {
        change(row, { null }) { transport -> AppApiBotRepository(transport).archive(row.id) }
    }

    /** Puts a chat in a section of its space, or in none with null (`POST /bots/{botId}`, or a section's `/members` for a group). */
    suspend fun moveTo(row: ChatRow, sectionId: String?): Nadi2Result<Unit> = change(row, { it.copy(sectionId = sectionId) }) { transport ->
        when (row.kind) {
            ChatRow.Kind.BOT -> AppApiBotRepository(transport).update(row.id, BotChanges(section = SectionChange(sectionId))).map { }
            // Older servers have these too, unlike the group's own route.
            ChatRow.Kind.GROUP -> {
                val from = row.sectionId
                if (sectionId != null) transport.post("/bot-sections/${sectionId.encodeURLPathPart()}/members", row.named()).map { }
                else if (from != null) transport.post("/bot-sections/${from.encodeURLPathPart()}/members/remove", row.named()).map { }
                else Nadi2Result.Success(Unit)
            }
        }
    }

    /** Deletes a chat's messages; the bot or the group, and what is remembered, stay (`POST /thread/clear`). */
    suspend fun clear(row: ChatRow): Nadi2Result<Unit> = change(row, { it.copy(preview = "", unread = false) }) { transport ->
        transport.post("/thread/clear", row.named()).map { }
    }

    /** Makes a second bot like this one, with an empty chat. Answers its id (`POST /bots/{botId}/duplicate`). */
    suspend fun duplicate(row: ChatRow): Nadi2Result<String> = row.ifBot {
        create(row.spaceId) { it.post("/bots/${row.id.encodeURLPathPart()}/duplicate", JsonObject(emptyMap())) }
    }

    /**
     * Makes a group of the bots [botIds] in a space (`POST /groups`), which is in the list when this
     * returns. When the server refuses the bots, the list is read again: one may be restricted or gone by now.
     */
    suspend fun createGroup(spaceId: String?, name: String, botIds: List<String>): Nadi2Result<ChatRow> = scope.async {
        val result = sendLock.withLock { GroupsApi(transport(spaceId)).create(name.trim(), botIds) }
        when (result) {
            is Nadi2Result.Success -> {
                showGroup(result.value)
                // What the list needs besides, such as the order of all the others.
                scope.launch { refresh() }
            }
            is Nadi2Result.Failure -> {
                if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
                if (result.error.refusesBots) {
                    refresh()
                    readBots(spaceId)
                }
            }
        }
        result
    }.await()

    /** What the list leaves out of a bot: whether only some people can use it, and what it does. */
    @Serializable
    private class BotDetail(val id: String, val access: String? = null, val title: String = "")

    /**
     * Reads from a space's own bots (`GET /bots`) what a group's forms need of them and the list may
     * leave out: [ChatRow.restricted] and [ChatRow.about]. Without an answer the list stays as it is.
     */
    suspend fun readBots(spaceId: String?) {
        val bots = transport(spaceId).get("/bots", emptyList(), ListSerializer(BotDetail.serializer())).getOrNull() ?: return
        loadLock.withLock {
            details = details + bots.associateBy { it.id }
            showList()
        }
    }

    suspend fun renameGroup(row: ChatRow, name: String): GroupOutcome = changeGroup(row, GroupsUpdateRequest(name = name.trim()))

    /**
     * Makes [botIds] the bots of a group. [shown] are those the person saw: the server changes
     * nothing when they are no longer the group's. It takes the list as all there are, so it goes
     * with no other change: archived bots of the group, which no app sees, would be lost.
     */
    suspend fun setGroupBots(row: ChatRow, botIds: List<String>, shown: List<String> = row.memberIds): GroupOutcome =
        changeGroup(row, GroupsUpdateRequest(botIds = botIds, expectedBotIds = shown))

    private suspend fun changeGroup(row: ChatRow, change: GroupsUpdateRequest): GroupOutcome = scope.async {
        val api = GroupsApi(transport(row.spaceId))
        when (val result = sendLock.withLock { api.update(row.id, change) }) {
            is Nadi2Result.Success -> {
                showGroup(result.value)
                GroupOutcome.Done(result.value)
            }
            is Nadi2Result.Failure -> {
                val error = result.error
                if (error is Nadi2Error.Unauthorized) onSessionRefused()
                val now = if (error.isNotFound) readGroup(row) else null
                if (change.botIds != null && error.refusesBots) {
                    refresh()
                    readBots(row.spaceId)
                }
                when {
                    now is GroupOutcome.Gone -> now
                    now is GroupOutcome.Done && change.botIds != null -> GroupOutcome.BotsChanged
                    else -> GroupOutcome.Failed(error)
                }
            }
        }
    }.await()

    /**
     * Deletes a group for everyone (`POST /groups/{groupId}/remove`); its bots stay. It leaves the
     * list once the server has deleted it, not before.
     */
    suspend fun removeGroup(row: ChatRow): Nadi2Result<Unit> = scope.async {
        val result = sendLock.withLock { GroupsApi(transport(row.spaceId)).remove(row.id) }
        when (result) {
            is Nadi2Result.Success -> dropGroup(row)
            is Nadi2Result.Failure -> if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
        }
        result
    }.await()

    /**
     * Reads a group after the server answered 404 to a change of it, which it does both when the group is gone
     * and when only something in it is. The list then has it as it is, or no longer.
     */
    private suspend fun readGroup(row: ChatRow): GroupOutcome = when (val now = GroupsApi(transport(row.spaceId)).get(row.id)) {
        is Nadi2Result.Success -> {
            showGroup(now.value)
            GroupOutcome.Done(now.value)
        }
        is Nadi2Result.Failure -> if (now.error.isNotFound) {
            dropGroup(row)
            GroupOutcome.Gone
        } else GroupOutcome.Failed(now.error)
    }

    private suspend fun showGroup(group: ChatRow) = loadLock.withLock {
        serverList = serverList.with(group)
        showList()
    }

    private suspend fun dropGroup(row: ChatRow) = loadLock.withLock {
        serverList = serverList.withRow(ChatRow.Kind.GROUP, row.id) { null }
        showList()
    }

    /** The server does not take a bot of a list: it is restricted (409), or not there (404). */
    private val Nadi2Error.refusesBots get() = (this as? Nadi2Error.Http)?.status.let { it == 404 || it == 409 }

    /** Does what only a bot has a route for. A group's id must never reach one. */
    private inline fun <T> ChatRow.ifBot(send: () -> Nadi2Result<T>): Nadi2Result<T> =
        if (kind == ChatRow.Kind.BOT) send() else Nadi2Result.Failure(Nadi2Error.Unexpected("A group is not a bot."))

    /** Makes a section in a space, with [row] in it when given. Answers its id (`POST /bot-sections`). */
    suspend fun createSection(spaceId: String?, name: String, row: ChatRow? = null): Nadi2Result<String> = create(spaceId) {
        it.post("/bot-sections", JsonObject(buildJsonObject { put("name", name.trim()) } + row?.named().orEmpty()))
    }

    suspend fun renameSection(spaceId: String?, sectionId: String, name: String): Nadi2Result<Unit> = create(spaceId) {
        it.post("/bot-sections/${sectionId.encodeURLPathPart()}", buildJsonObject { put("name", name.trim()) })
    }.map { }

    /** Deletes a section. Its chats stay, in no section. */
    suspend fun removeSection(spaceId: String?, sectionId: String): Nadi2Result<Unit> = create(spaceId) {
        it.post("/bot-sections/${sectionId.encodeURLPathPart()}/remove", JsonObject(emptyMap()))
    }.map { }

    /** What there is to manage of a space besides its place in the list. */
    val spaces: SpacesApi = AppApiSpaces(::transport)

    /** Makes a space in the organization of the space [beside]. Answers its id (`POST /spaces`). */
    suspend fun createSpace(name: String, beside: String? = null): Nadi2Result<String> = create(beside) { it.post("/spaces", buildJsonObject { put("name", name.trim()) }) }

    suspend fun renameSpace(spaceId: String, name: String): Nadi2Result<Unit> = listed { spaces.rename(spaceId, name) }

    /** Deletes a space with its bots, and answers the space to open next. */
    suspend fun removeSpace(spaceId: String): Nadi2Result<String> = listed { spaces.remove(spaceId) }

    /** A chat as a Markdown file to keep (`GET /thread/export`). */
    suspend fun export(row: ChatRow): Nadi2Result<ExportedChat> = scope.async {
        transport(row.spaceId).get("/thread/export", listOf("botId" to row.botId, "groupId" to row.groupId), ExportedChat.serializer())
    }.await()

    /** Sends something the list can only show once the server has made it, then loads the list. */
    private suspend fun create(spaceId: String?, send: suspend (AppApiTransport) -> Nadi2Result<JsonObject>): Nadi2Result<String> =
        listed { send(transport(spaceId)) }.map { (it["id"] as? JsonPrimitive)?.contentOrNull.orEmpty() }

    private suspend fun <T> listed(send: suspend () -> Nadi2Result<T>): Nadi2Result<T> = scope.async {
        val result = sendLock.withLock { send() }
        when (result) {
            is Nadi2Result.Success -> refresh()
            is Nadi2Result.Failure -> if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
        }
        result
    }.await()

    private fun transport(spaceId: String?) = transports.getOrPut(spaceId) { transportIn(spaceId) }

    private suspend fun AppApiTransport.post(path: String, body: JsonObject): Nadi2Result<JsonObject> =
        send("POST", path, emptyList(), body, JsonObject.serializer(), JsonObject.serializer())

    /** The chat as the App API names it in a body. */
    private fun ChatRow.named(): JsonObject = buildJsonObject {
        botId?.let { put("botId", it) }
        groupId?.let { put("groupId", it) }
    }
    /**
     * Deletes a bot for good, archived or not (`POST /bots/{botId}/remove`), and answers the ids of
     * the groups deleted with it. They leave the list once the server has deleted them, not before.
     */
    suspend fun remove(row: ChatRow, deleteMemories: Boolean): Nadi2Result<Set<String>> = row.ifBot { removeBot(row, deleteMemories) }

    private suspend fun removeBot(row: ChatRow, deleteMemories: Boolean): Nadi2Result<Set<String>> = scope.async {
        val result = sendLock.withLock { AppApiBotRepository(transport(row.spaceId)).remove(row.id, deleteMemories) }
        when (result) {
            is Nadi2Result.Success -> loadLock.withLock {
                serverList = result.value.fold(serverList.withRow(ChatRow.Kind.BOT, row.id) { null }) { list, group ->
                    list.withRow(ChatRow.Kind.GROUP, group) { null }
                }
                showList()
            }
            is Nadi2Result.Failure -> if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
        }
        result
    }.await()

    private val ChatRow.botId get() = id.takeIf { kind == ChatRow.Kind.BOT }
    private val ChatRow.groupId get() = id.takeIf { kind == ChatRow.Kind.GROUP }

    /** A change shown before the server has it. */
    private class Edit(val apply: (ChatList) -> ChatList)

    /** Runs in the store's scope, so leaving the list does not cut a change short. */
    private suspend fun change(row: ChatRow, edit: (ChatRow) -> ChatRow?, send: suspend (AppApiTransport) -> Nadi2Result<Unit>): Nadi2Result<Unit> =
        changing(row, edit, send).await().also {
            if (row.kind == ChatRow.Kind.GROUP && it is Nadi2Result.Failure && it.error.isNotFound) scope.async { readGroup(row) }.await()
        }

    /** [change], shown by the time this returns. */
    private fun changing(row: ChatRow, edit: (ChatRow) -> ChatRow?, send: suspend (AppApiTransport) -> Nadi2Result<Unit>): Deferred<Nadi2Result<Unit>> {
        val shown = Edit { it.withRow(row.kind, row.id, edit) }
        edits.update { it + shown }
        showList()
        return scope.async {
            val result = sendLock.withLock { send(transport(row.spaceId)) }
            when (result) {
                // A load that started before the server had the change finishes with the old list, so wait for it.
                is Nadi2Result.Success -> loadLock.withLock {
                    serverList = shown.apply(serverList)
                    edits.update { it - shown }
                    showList()
                }
                is Nadi2Result.Failure -> {
                    edits.update { it - shown }
                    showList()
                    if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
                }
            }
            result
        }
    }

    /**
     * Shows the server's list, with the questions it leaves out, and the changes it does not have yet.
     * What came into the open chat in front of the person is not unread, though the server says so until it is marked read.
     * It is made inside the update, which starts over when a list was shown meanwhile, so an older one never takes its place.
     */
    private fun showList() = mutableState.update { it.copy(list = listToShow()) }

    private fun listToShow(): ChatList {
        val open = open
        if (open?.inList(serverList)?.unread == false) {
            open.caughtUp = true
            // Read on another device, once no change of this one is on its way.
            if (edits.value.isEmpty()) open.keptUnread = false
        }
        val list = edits.value.fold(serverList.withQuestions().withDetails()) { list, edit -> edit.apply(list) }
        val inSight = open?.takeIf { front && it.caughtUp && !it.keptUnread }
        return inSight?.readIn(list) ?: list
    }

    private fun ChatList.withQuestions(): ChatList = if (questions.isEmpty()) this else copy(
        spaces = spaces.map { space ->
            space.copy(rows = space.rows.map { row ->
                val read = questions[row.id]?.takeIf { row.kind == ChatRow.Kind.BOT && row.preview.isBlank() && it.first == row.updatedAt }
                if (read == null) row else row.copy(preview = read.second)
            })
        },
    )

    private fun ChatList.withDetails(): ChatList = if (details.isEmpty()) this else copy(
        spaces = spaces.map { space ->
            space.copy(rows = space.rows.map { row ->
                val read = details[row.id].takeIf { row.kind == ChatRow.Kind.BOT }
                if (read == null) row else row.copy(restricted = read.access == ChatList.SELECTED_PEOPLE, about = read.title.oneLine())
            })
        },
    )

    /**
     * The server previews a chat by its newest text, so a chat that only asks a question, such as
     * the first bot's "What do you want me on first?", comes with none. Those chats are read once
     * each time they change, and show their question.
     */
    private suspend fun readQuestions() = questionLock.withLock {
        val blank = serverList.spaces.flatMap { it.rows }.filter {
            it.kind == ChatRow.Kind.BOT && it.preview.isBlank() && questions[it.id]?.first != it.updatedAt
        }
        if (blank.isEmpty()) return@withLock
        for (row in blank) {
            val thread = Nadi2AppApi(transport(row.spaceId)).threadsGet(botId = row.id).getOrNull() ?: continue
            questions[row.id] = row.updatedAt to questionOf(thread.messages.map { it.toChatMessage() })
        }
        loadLock.withLock { showList() }
        val shown = serverList.spaces.flatMapTo(HashSet()) { space -> space.rows.map { it.id } }
        kept?.questions(questions.filterKeys { it in shown })
    }

    /**
     * Loads the list once. [userInitiated] marks a refresh the person asked for (pull to refresh,
     * Try now), so the screen shows its pull-to-refresh spinner and a live connection that dropped
     * tries again at once instead of after its wait. When the server cannot be reached the last
     * list stays and the state says [ChatListState.unreachable].
     */
    suspend fun refresh(userInitiated: Boolean = false) = loadLock.withLock {
        if (userInitiated) {
            mutableState.update { it.copy(refreshing = true) }
            wake.tryEmit(Unit)
        }
        when (val result = answered { api.spacesList(inbox = true) }) {
            is Nadi2Result.Success -> {
                serverList = ChatList.from(result.value)
                showList()
                mutableState.update { it.copy(loading = false, refreshing = false, error = null) }
                notice.requestAnswered()
                kept?.loaded(result.value, serverList.spaces.flatMap { it.rows })
                scope.launch { readQuestions() }
            }
            is Nadi2Result.Failure -> {
                val error = result.error
                if (error is Nadi2Error.Network) {
                    mutableState.update { it.copy(refreshing = false) }
                    notice.requestFailed()
                    // With the live connection up nothing else would ask again.
                    if (state.value.live) refreshSoon()
                } else {
                    mutableState.update { it.copy(loading = false, refreshing = false, error = error) }
                    notice.requestAnswered()
                }
                if (error is Nadi2Error.Unauthorized) onSessionRefused()
            }
        }
    }

    private fun refreshSoon() {
        if (again?.isActive == true) return
        again = scope.launch {
            delay(RETRY_MILLIS)
            again = null
            refresh()
        }
    }

    /** Tries the server again at once when it is not reached, as when the person comes back to the app. */
    suspend fun reconnect() {
        if (!notice.down) return
        wake.tryEmit(Unit)
        refresh()
    }

    /** The app went to the background, where the system closes its connections. */
    fun left() = notice.left()

    /** The app is in sight again. */
    fun returned() = notice.returned()

    /** Starts loading and listening. Calling it again does nothing while it runs. */
    fun start() {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            if (state.value.opening) showKept()
            launch { refresh() }
            launch { loadRoutes() }
            var connectedBefore = false
            var pending: Job? = null
            var trying: Job? = null
            api.notificationUpdates(wake = wake).collect { update ->
                if (update is LiveUpdate.Event && update.value.type in ROUTINE_CHANGES) mutableRoutineChanges.tryEmit(Unit)
                if (update is LiveUpdate.Event && update.value.type in BOARD_CHANGES || update is LiveUpdate.Connected && connectedBefore) mutableBoardChanges.tryEmit(Unit)
                if (update is LiveUpdate.Event && update.value.type in CARD_CHANGES || update is LiveUpdate.Connected && connectedBefore) mutableCardChanges.tryEmit(Unit)
                if (update is LiveUpdate.Event && update.value.type == DEVICE_REQUEST) mutableDeviceRequests.tryEmit(Unit)
                trying?.cancel()
                when (update) {
                    LiveUpdate.Connected -> {
                        mutableState.update { it.copy(live = true, reconnecting = false) }
                        notice.connected()
                        // Back online: catch up on what was missed, or load for the first time.
                        if (connectedBefore || notice.failed) {
                            launch { refresh() }
                            launch { loadRoutes() }
                        }
                        connectedBefore = true
                    }
                    is LiveUpdate.Event -> if (update.value.type in LIST_CHANGES) {
                        update.value.alert?.let { alert ->
                            ChatAlert.kindOf(alert.kind)?.let { kind ->
                                mutableAlerts.tryEmit(ChatAlert(kind, alert.title, alert.body, alert.botId, alert.groupId, alert.spaceId, alert.threadId, elsewhere = alert.externalConversationId != null))
                            }
                        }
                        // Bursts of signals become one load.
                        pending?.cancel()
                        pending = launch {
                            delay(refreshDebounceMillis)
                            refresh()
                        }
                    }
                    is LiveUpdate.Reconnecting -> {
                        mutableState.update { it.copy(live = false, reconnecting = false) }
                        notice.connectionDropped()
                        trying = launch {
                            delay(update.delayMillis)
                            mutableState.update { it.copy(reconnecting = true) }
                        }
                    }
                    is LiveUpdate.Stopped -> {
                        mutableState.update { it.copy(live = false, reconnecting = false, error = update.error) }
                        onSessionRefused()
                    }
                }
            }
        }
    }

    fun stop() {
        watchJob?.cancel()
        watchJob = null
        again?.cancel()
    }

    private companion object {
        /** The pause before the list is asked for again when only that request failed. */
        const val RETRY_MILLIS = 3_000L

        /** The newest question a chat asks the person, one line; empty when it asks none. */
        fun questionOf(messages: List<ChatMessage>): String = userVisibleMessages(messages).asReversed().firstNotNullOfOrNull { message ->
            message.parts.firstNotNullOfOrNull { part ->
                when (part) {
                    is MessagePart.Choice -> part.question
                    is MessagePart.Ask if !part.approval -> part.text
                    else -> null
                }
            }
        }?.oneLine().orEmpty()

        /**
         * Notification types that can change names, order, previews, unread or working marks:
         * `roster` (bots, groups, spaces; a chat read, unread or snoozed; any event in a chat of
         * any space, at most every 10 seconds), `runs` and `alert` (a turn of the current space
         * started or ended, sent at once), `pins` and `organizations`.
         */
        val LIST_CHANGES = setOf("roster", "runs", "alert", "pins", "organizations")

        /** Notification types after which a bot's routines may read differently. */
        val ROUTINE_CHANGES = setOf("routines", "runs")

        /** Notification types after which the boards or their items may read differently. */
        val BOARD_CHANGES = setOf("collections", "pins")

        /** Notification types after which other cards may wait for the person. */
        val CARD_CHANGES = setOf("runs", "alert")

        /** The notification type of [deviceRequests]. */
        const val DEVICE_REQUEST = "nativeCalendar"
    }
}
