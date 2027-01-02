package com.nadi2.client.data.watch

import com.nadi2.client.api.LiveUpdate
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsAnswerRequest
import com.nadi2.client.api.app.ThreadsGetResponse
import com.nadi2.client.api.app.ThreadsMarkReadRequest
import com.nadi2.client.api.app.ThreadsSendRequest
import com.nadi2.client.api.app.ThreadsSubscribeEvent
import com.nadi2.client.api.threadUpdates
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.siri.SiriSession
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.data.voice.VoiceRecording
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Answers the Apple Watch with the session the app keeps, as Siri does. The Watch has no sign-in of
 * its own and never gets one: it asks, and this asks the server.
 *
 * Call it from one thread, also while an earlier request still runs.
 *
 * @param language the one the person speaks, such as `ms`; without it a short recording can come back in another.
 */
class WatchRelay(
    private val session: SiriSession,
    private val looks: WatchLooks,
    private val language: () -> String?,
    private val now: () -> Instant = { Clock.System.now() },
) {
    /** Where the last read of each chat left off, so a wait hears only what came after it. */
    private val cursors = HashMap<String, Long>()
    private val markedRead = HashMap<String, Long>()
    private var upload: Upload? = null
    private var waiting: CompletableDeferred<Unit>? = null
    private var lastList: Listed? = null
    private val small = LinkedHashMap<String, ByteArray>()

    /** The recording the Watch is sending in parts. */
    private class Upload(val id: String, val scope: String, val chat: String, val parts: Int) {
        var next = 0
        var audio = ByteArray(0)
    }

    private class Listed(val scope: String, val at: Instant, val list: ChatList)

    /** The answer to [message], both as the Watch writes and reads them. */
    suspend fun handle(message: ByteArray): ByteArray {
        var request: WatchRequest? = null
        val reply = try {
            request = message.takeIf { it.size <= MESSAGE_BYTES }?.let(::decoded) ?: throw WatchRefusal(WatchFailure.REJECTED)
            answer(request)
        } catch (_: CancellationException) {
            // A connection that was closed under this request ends in one too, and the Watch still waits for an answer.
            currentCoroutineContext().ensureActive()
            WatchReply(error = WatchFailure.UNAVAILABLE)
        } catch (e: WatchRefusal) {
            WatchReply(error = if (request?.version == null) e.failure.asBefore(request?.action) else e.failure)
        } catch (_: Exception) {
            WatchReply(error = WatchFailure.UNAVAILABLE)
        }
        return WatchJson.encodeToString(WatchReply.serializer(), reply).encodeToByteArray()
    }

    /** Ends a wait, as when iOS is about to put the app to sleep. The Watch then asks again. */
    fun endWait() {
        waiting?.complete(Unit)
    }

    /** What to leave for the Watch, to read when it can. [roster] is anything that changes with the list of chats. */
    suspend fun context(roster: String, change: String): WatchNotice {
        val scope = try {
            scope().orEmpty()
        } catch (_: WatchRefusal) {
            null
        }
        return WatchNotice(signedIn = scope?.isNotEmpty(), identity = scope, roster = roster, change = change)
    }

    private fun decoded(message: ByteArray): WatchRequest? = try {
        WatchJson.decodeFromString(WatchRequest.serializer(), message.decodeToString())
    } catch (_: IllegalArgumentException) {
        null
    }

    private suspend fun answer(request: WatchRequest): WatchReply {
        // The app before this one asks it once it is open. An empty answer means there are no calls.
        if (request.action == WatchAction.CALL_ACCESS) return WatchReply()
        val scope = scope() ?: throw WatchRefusal(WatchFailure.SIGN_IN)
        if (request.action == WatchAction.CHATS) return chats(request, scope).also { check(scope) }
        if (!request.scope.equals(scope, ignoreCase = true)) throw WatchRefusal(WatchFailure.RELOAD)
        if (request.action == WatchAction.PICTURE) return picture(request, scope).also { check(scope) }
        val chat = placed(request.chat ?: throw WatchRefusal(WatchFailure.REJECTED), scope)
        return when (request.action) {
            WatchAction.THREAD -> chat.thread(reads = request.version != null).also { check(scope) }
            WatchAction.WAIT -> chat.wait()
            WatchAction.TRANSCRIBE -> (receive(request, scope, chat)?.let { WatchReply(text = chat.transcribe(it)) } ?: WatchReply()).also { check(scope) }
            WatchAction.SEND -> chat.send(words(request), nonce(request), scope)
            WatchAction.ANSWER -> chat.answer(words(request), request.messageId, request.prompt, scope)
            else -> throw WatchRefusal(WatchFailure.REJECTED)
        }
    }

    /** Names the sign-in, as a UUID since the Watch takes nothing else. It stays the same when iOS starts the app again. Null when nobody is signed in. */
    private suspend fun scope(): String? = try {
        session.name("watch")?.take(16)?.hex()?.let { "${it.take(8)}-${it.substring(8, 12)}-${it.substring(12, 16)}-${it.substring(16, 20)}-${it.drop(20)}" }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // The Keychain stays closed until the iPhone is unlocked once after it started.
        throw WatchRefusal(WatchFailure.UNLOCK_PHONE)
    }

    /** What was just read is for whoever asked only if they are still signed in. */
    private suspend fun check(scope: String) {
        if (scope() != scope) throw WatchRefusal(WatchFailure.RELOAD)
    }

    private suspend fun api(spaceId: String?): Nadi2AppApi = session.api(spaceId) ?: throw WatchRefusal(WatchFailure.SIGN_IN)

    /** For a change: as whoever asked for it, also when somebody else signed in meanwhile. The token is read first, so it is the one that was checked. */
    private suspend fun api(spaceId: String, scope: String): Nadi2AppApi = api(spaceId).also { check(scope) }

    private fun words(request: WatchRequest): String =
        request.text?.trim()?.takeIf { it.isNotEmpty() && it.encodeToByteArray().size <= WORDS_BYTES } ?: throw WatchRefusal(WatchFailure.REJECTED)

    private fun nonce(request: WatchRequest): String = request.nonce?.takeIf { it.isNotBlank() && it.length <= 64 } ?: throw WatchRefusal(WatchFailure.REJECTED)

    // The list

    private suspend fun list(scope: String): ChatList {
        val shown = session.shownSpace()
        var read = within(READ_TIME) { api(shown).spacesList(avatarFiles = true, inbox = true) }
        // The Space shown last may be one the person has left: the server answers for it as for a session that ended.
        if (shown != null && read is Nadi2Result.Failure && read.error.let { it is Nadi2Error.Unauthorized || (it as? Nadi2Error.Http)?.status in setOf(403, 404) }) {
            read = within(READ_TIME) { api(null).spacesList(avatarFiles = true, inbox = true) }
        }
        return when (read) {
            is Nadi2Result.Success -> ChatList.from(read.value).also { lastList = Listed(scope, now(), it) }
            is Nadi2Result.Failure -> throw WatchRefusal(if (read.error is Nadi2Error.Unauthorized) WatchFailure.SIGN_IN else WatchFailure.UNAVAILABLE)
        }
    }

    private suspend fun recentList(scope: String): ChatList = lastList?.takeIf { it.scope == scope && now() - it.at in Duration.ZERO..LIST_KEPT }?.list ?: list(scope)

    private suspend fun chats(request: WatchRequest, scope: String): WatchReply {
        val list = list(scope)
        val several = list.spaces.size > 1
        fun nameOf(space: ChatSpace?) = space?.let { list.origins[it.spaceId] ?: it.title }.takeIf { several }
        // The chat a complication opened stays listed, so the Watch can open it.
        val opened = request.chat?.let { chat -> list.row(chat.kind.row, chat.id) }
        val shown = session.shownSpace()
        val space = opened?.let { row -> list.spaces.firstOrNull { it.spaceId == row.spaceId } }
            ?: list.spaces.firstOrNull { it.spaceId == request.space }
            ?: list.spaces.firstOrNull { it.spaceId == shown }
            ?: list.spaces.firstOrNull { it.isCurrent }
            ?: list.spaces.firstOrNull()
        val now = now()
        // The app before this one has no way to choose a Space, and shows each one's chats under its name.
        val before = request.version == null
        val open = (if (before) list.spaces.flatMap { it.rows }.sortedByDescending { it.updatedAt } else space?.rows.orEmpty()).filter { it === opened || !it.isSnoozed(now) }
        val order = list.spaces.withIndex().associate { (i, s) -> s.spaceId to i }
        val listed = open.take(ROWS).let { if (opened == null || opened in it) it else it + opened }.let { rows -> if (before) rows.sortedBy { order[it.spaceId] } else rows }
        val known = request.known.orEmpty().toSet()
        val pictures = pictures(listed.filter { it.look !in known })
        val spaceNames = list.spaces.associate { it.spaceId to nameOf(it) }
        var rows = listed.map { row ->
            val colors = looks.colors(row)
            WatchChatRow(
                WatchChat(row.kind.watch, row.id, row.name.cut(NAME_LENGTH), row.spaceId),
                // The last message can be a permission, of which nothing goes to the Watch, and the server does not say when it is.
                preview = "",
                updatedAt = (row.updatedAt ?: Instant.fromEpochSeconds(0)).toString(),
                color = colors.face,
                avatar = pictures[row.look],
                space = spaceNames[row.spaceId],
                doing = if (row.waiting) WatchDoing.NEEDS_YOU else if (row.working) WatchDoing.WORKING else WatchDoing.QUIET,
                unread = row.unread,
                picture = row.look,
                bubble = colors.bubble,
                bubbleText = colors.bubbleText,
            )
        }
        var bots = list.spaces.flatMap { it.rows }.filter { it.kind == ChatRow.Kind.BOT }.sortedByDescending { it.updatedAt }.take(BOTS).mapIndexed { i, row ->
            // The app before this one fetches every picture it hears of, one message each.
            WatchBot(row.id, row.name.cut(NAME_LENGTH), looks.colors(row).face, spaceNames[row.spaceId], row.spaceId, row.look.takeIf { !before || i < PICTURES_BEFORE })
        }
        val spaces = list.spaces.takeIf { several && !before }?.map { WatchSpace(it.spaceId, nameOf(it).orEmpty().cut(NAME_LENGTH), it.unread(now), it.isDefault.takeIf { d -> d }) }
        fun reply() = WatchReply(scope, rows, bots, liveSpace = "".takeIf { before }, space = space?.spaceId.takeIf { !before }, spaces = spaces)
        // Pictures go first, then the bots for the watch face that had no news for longest, then such chats.
        while (bytesOf(WatchReply.serializer(), reply()) > LIST_BYTES) {
            val pictured = rows.indexOfLast { it.avatar != null }
            when {
                pictured >= 0 -> rows = rows.mapIndexed { i, row -> if (i == pictured) row.bare() else row }
                bots.size > PICTURES_BEFORE -> bots = bots.dropLast(1)
                rows.size > 1 -> rows = rows.toMutableList().apply { removeAt(indexOfLast { it.chat.id != opened?.id }) }
                bots.size > 1 -> bots = bots.dropLast(1)
                else -> break
            }
        }
        return reply()
    }

    private fun WatchChatRow.bare() = WatchChatRow(chat, preview, updatedAt, color, null, space, doing, unread, picture, bubble, bubbleText)

    /** The pictures of the first of [rows], as many as fit one message. The Watch asks for the others. */
    private suspend fun pictures(rows: List<ChatRow>): Map<String, ByteArray> {
        val drawn = HashMap<String, ByteArray>()
        var left = PICTURES_BYTES
        // A photo that takes long comes later, and the list does not wait for it.
        withTimeoutOrNull(PICTURES_TIME) {
            for (row in rows) {
                val picture = small(row) ?: continue
                if (picture.size > left) break
                left -= picture.size
                drawn[row.look] = picture
            }
        }
        return drawn
    }

    private suspend fun small(row: ChatRow): ByteArray? {
        val look = row.look
        return small[look] ?: looks.row(row)?.also {
            small[look] = it
            while (small.size > ROWS * 2) small.remove(small.keys.first())
        }
    }

    private suspend fun picture(request: WatchRequest, scope: String): WatchReply {
        val row = recentList(scope).spaces.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.id == request.bot } }
        if (row == null || row.look != request.pictureKey) throw WatchRefusal(WatchFailure.RELOAD)
        val picture = when (request.pictureUse) {
            null, WatchPictureUse.FACE.word -> looks.face(row)
            WatchPictureUse.ROW.word -> small(row)
            WatchPictureUse.MOVING.word -> looks.moving(row, WATCH_FRAMES)
            else -> throw WatchRefusal(WatchFailure.REJECTED)
        }
        return WatchReply(picture = picture?.takeIf { it.size <= PICTURE_BYTES })
    }

    // One chat

    private suspend fun placed(chat: WatchChat, scope: String): Place {
        // Watch apps from before there were Spaces name none.
        val space = chat.spaceId ?: recentList(scope).row(chat.kind.row, chat.id)?.spaceId ?: throw WatchRefusal(WatchFailure.RELOAD)
        return Place(chat, space)
    }

    private inner class Place(chat: WatchChat, val spaceId: String) {
        val key = "${chat.kind}/$spaceId/${chat.id}"
        private val botId = chat.id.takeIf { chat.kind == WatchChatKind.BOT }
        private val groupId = chat.id.takeIf { chat.kind == WatchChatKind.GROUP }

        private suspend fun read(): ThreadsGetResponse = when (val read = within(READ_TIME) { api(spaceId).threadsGet(botId, groupId) }) {
            is Nadi2Result.Success -> read.value
            is Nadi2Result.Failure -> throw refusal(read.error)
        }

        private suspend fun me(): String = when (val me = within(READ_TIME) { api(null).me() }) {
            is Nadi2Result.Success -> me.value.userId
            is Nadi2Result.Failure -> throw WatchRefusal(if (me.error is Nadi2Error.Unauthorized) WatchFailure.SIGN_IN else WatchFailure.UNAVAILABLE)
        }

        suspend fun thread(reads: Boolean): WatchReply {
            val userId = me()
            val thread = read()
            cursors[key] = thread.cursor
            val last = thread.messages.lastOrNull()?.seq
            if (reads && last != null && markedRead[key] != last) {
                // The person has it in front of them. When this fails the chat only stays marked as new.
                if (within(MARK_TIME) { api(spaceId).threadsMarkRead(ThreadsMarkReadRequest(botId = botId, groupId = groupId)) } is Nadi2Result.Success) markedRead[key] = last
            }
            return WatchReply(messages = thread.watchMessages(userId), botWorking = thread.botWorking)
        }

        suspend fun wait(): WatchReply {
            // Without a read to start from, the Watch reads first.
            val cursor = cursors[key] ?: return WatchReply(changed = true)
            // The Watch shows one chat at a time, so a new wait ends the last.
            endWait()
            val stop = CompletableDeferred<Unit>().also { waiting = it }
            val updates = api(spaceId).threadUpdates(cursor, botId, groupId)
            var through = cursor
            var connected = false
            val changed = withTimeoutOrNull(WAIT_TIME) {
                merge<LiveUpdate<ThreadsSubscribeEvent>?>(
                    updates,
                    flow {
                        stop.await()
                        emit(null)
                    },
                ).first { update ->
                    when (update) {
                        null -> true
                        LiveUpdate.Connected -> false.also { connected = true }
                        is LiveUpdate.Event -> (update.value.type in CHANGES).also { if (!it) through = maxOf(through, update.value.seq) }
                        // An archived chat can still be read, but tells nothing any more.
                        is LiveUpdate.Reconnecting -> if (connected && update.error is Nadi2Error.Network) false else throw refusal(update.error)
                        is LiveUpdate.Stopped -> throw refusal(update.error)
                    }
                } != null
            }
            if (waiting === stop) waiting = null
            if (changed != true && cursors[key] == cursor) cursors[key] = through
            return WatchReply(changed = true.takeIf { changed == true })
        }

        suspend fun send(text: String, nonce: String, scope: String): WatchReply =
            when (val sent = within(WRITE_TIME) { api(spaceId, scope).threadsSend(ThreadsSendRequest(botId = botId, groupId = groupId, text = text, clientNonce = nonce)) }) {
                is Nadi2Result.Success -> WatchReply(seq = sent.value.seq)
                is Nadi2Result.Failure -> throw written(sent.error, WatchFailure.SEND_UNCONFIRMED, WatchFailure.SEND_REJECTED)
            }

        /**
         * Reads the request again and answers it only while it is the one the Watch [shown]: one that
         * changed, or that was never one for the Watch, is refused.
         */
        suspend fun answer(text: String, messageId: String?, shown: WatchPrompt?, scope: String): WatchReply {
            val userId = me()
            val thread = read()
            val message = thread.messages.firstOrNull { it.id == messageId } ?: throw WatchRefusal(WatchFailure.REJECTED)
            val runId = message.runId
            val prompt = thread.promptFor(userId, message)
            if (prompt == null && shown != null && message.tookAnswer(text, shown)) return WatchReply()
            if (runId == null || prompt == null || prompt != shown || !prompt.takes(text)) throw WatchRefusal(WatchFailure.REJECTED)
            val answered = within(WRITE_TIME) { api(spaceId, scope).threadsAnswer(ThreadsAnswerRequest(botId = botId, groupId = groupId, runId = runId, messageId = message.id, answer = text)) }
            if (answered is Nadi2Result.Success) return WatchReply()
            val refusal = written((answered as Nadi2Result.Failure).error, WatchFailure.ANSWER_UNCONFIRMED, WatchFailure.REJECTED)
            // The Watch asks again when it waited long, and the try before can have arrived just now.
            if (refusal.failure == WatchFailure.REJECTED && shown != null && read().messages.any { it.id == messageId && it.tookAnswer(text, shown) }) return WatchReply()
            throw refusal
        }

        suspend fun transcribe(audio: ByteArray): String {
            val transport = session.transport(spaceId) ?: throw WatchRefusal(WatchFailure.SIGN_IN)
            val heard = withTimeoutOrNull(VOICE_TIME) { VoiceApi(transport).transcribe(VoiceRecording(audio, "audio/m4a"), language()) } ?: throw WatchRefusal(WatchFailure.VOICE_FAILED)
            val error = when (heard) {
                is Nadi2Result.Success -> return heard.value
                is Nadi2Result.Failure -> heard.error
            }
            if (error is Nadi2Error.Unauthorized) throw refusal(error)
            val http = error as? Nadi2Error.Http ?: throw WatchRefusal(WatchFailure.VOICE_FAILED)
            throw WatchRefusal(
                when {
                    http.code == AiConsent.CODE -> WatchFailure.CONSENT
                    http.code == NO_PLAN -> WatchFailure.CHOOSE_PLAN
                    // A voice service of the person's own, or of the Space's, that turned them down. Trying again does not help.
                    http.status == 402 || http.status == 403 -> WatchFailure.VOICE_ACCOUNT
                    // It has nothing connected, or cannot turn sound into words.
                    http.status == 409 || http.status == 400 -> WatchFailure.NO_VOICE
                    http.status == 429 || http.status == 503 -> WatchFailure.VOICE_BUSY
                    else -> WatchFailure.VOICE_FAILED
                },
            )
        }

        /** What a failed change means. After a lost answer nobody can tell whether it was made. */
        private suspend fun written(error: Nadi2Error, unconfirmed: WatchFailure, rejected: WatchFailure): WatchRefusal {
            val http = error as? Nadi2Error.Http
            return when {
                error is Nadi2Error.Unauthorized -> refusal(error)
                http == null || http.status >= 500 || http.status == 408 -> WatchRefusal(unconfirmed)
                http.code == AiConsent.CODE -> WatchRefusal(WatchFailure.CONSENT)
                http.code == NO_PLAN -> WatchRefusal(WatchFailure.CHOOSE_PLAN)
                else -> WatchRefusal(rejected)
            }
        }

        /** The server refuses a Space the person has left like a session that ended (401), so the account is asked which it was. */
        private suspend fun refusal(error: Nadi2Error): WatchRefusal {
            val http = error as? Nadi2Error.Http
            return when {
                error is Nadi2Error.Unauthorized -> {
                    me()
                    WatchRefusal(WatchFailure.RELOAD)
                }
                http?.code == AiConsent.CODE -> WatchRefusal(WatchFailure.CONSENT)
                http?.code == NO_PLAN -> WatchRefusal(WatchFailure.CHOOSE_PLAN)
                http?.status == 403 || http?.status == 404 -> WatchRefusal(WatchFailure.RELOAD)
                else -> WatchRefusal(WatchFailure.UNAVAILABLE)
            }
        }
    }

    /** Adds one part of a recording, and answers all of it with the last. */
    private fun receive(request: WatchRequest, scope: String, chat: Place): ByteArray? {
        val id = nonce(request)
        val audio = request.audio
        val part = request.part
        val parts = request.parts
        if (audio == null || audio.isEmpty() || part == null || parts == null || parts !in 1..PARTS || part !in 0 until parts) throw WatchRefusal(WatchFailure.REJECTED)
        if (part == 0) upload = Upload(id, scope, chat.key, parts)
        // A late part of a recording that was given up leaves the one after it alone.
        val current = upload?.takeIf { it.id == id } ?: throw WatchRefusal(WatchFailure.REJECTED)
        if (current.scope != scope || current.chat != chat.key || current.parts != parts || current.next != part || current.audio.size + audio.size > RECORDING_BYTES) {
            upload = null
            throw WatchRefusal(WatchFailure.REJECTED)
        }
        current.audio += audio
        current.next++
        if (part < parts - 1) return null
        upload = null
        return current.audio
    }

    private suspend fun <T> within(time: Duration, work: suspend () -> Nadi2Result<T>): Nadi2Result<T> =
        withTimeoutOrNull(time) { work() } ?: Nadi2Result.Failure(Nadi2Error.Network("The server took too long."))

    private companion object {
        /** What one message to or from the Watch carries. */
        const val MESSAGE_BYTES = 65_536
        const val LIST_BYTES = 60_000
        const val PICTURES_BYTES = 28_000

        /** A third larger as Base64. */
        const val PICTURE_BYTES = 44_000
        const val WORDS_BYTES = 8_192
        const val RECORDING_BYTES = 640_000
        const val PARTS = 16
        const val ROWS = 60
        const val BOTS = 100
        const val PICTURES_BEFORE = 16
        const val NAME_LENGTH = 60
        const val NO_PLAN = "SUBSCRIPTION_REQUIRED"

        /** Together under the half minute iOS gives the app in the background. */
        val READ_TIME = 8.seconds
        val WRITE_TIME = 8.seconds
        val MARK_TIME = 3.seconds
        val PICTURES_TIME = 3.seconds
        val WAIT_TIME = 20.seconds
        val VOICE_TIME = 25.seconds
        val LIST_KEPT = 60.seconds

        /** After these the Watch's copy of a chat is out of date. */
        val CHANGES = setOf(
            "thread.message.created", "thread.message.updated", "thread.cleared", "thread.ask", "run.waiting_input", "routine.fired",
            "run.started", "run.completed", "run.failed", "run.cancelled", "computer.takeover.requested",
        )
    }
}

/**
 * What the iPhone leaves for the Watch. [signedIn] is null while the iPhone cannot tell, as before
 * its first unlock. [identity] changes with the sign-in, and is empty when nobody is signed in.
 */
class WatchNotice internal constructor(val signedIn: Boolean?, val identity: String?, val roster: String, val change: String)

/** Whether this message's request already has [answer], from a try whose reply was lost. */
private fun ThreadsGetResponse.MessagesItem.tookAnswer(answer: String, shown: WatchPrompt): Boolean = blocks.filterIsInstance<kotlinx.serialization.json.JsonObject>().any { block ->
    fun text(name: String) = (block[name] as? JsonPrimitive)?.contentOrNull
    text("kind") == "ask" && text("status") == "answered" && text("approvalEffectId") == shown.approvalEffectId &&
        text("text").orEmpty() == shown.title && text("answer")?.trim() == answer && shown.takes(answer)
}

/** A failure in a word that the Watch app before this one knows. */
private fun WatchFailure.asBefore(action: String?): WatchFailure = when (this) {
    WatchFailure.VOICE_BUSY -> WatchFailure.VOICE_FAILED
    WatchFailure.CHOOSE_PLAN -> when (action) {
        WatchAction.TRANSCRIBE -> WatchFailure.VOICE_ACCOUNT
        WatchAction.SEND -> WatchFailure.SEND_REJECTED
        else -> WatchFailure.REJECTED
    }
    else -> this
}

private val WatchChatKind.row get() = if (this == WatchChatKind.BOT) ChatRow.Kind.BOT else ChatRow.Kind.GROUP
private val ChatRow.Kind.watch get() = if (this == ChatRow.Kind.BOT) WatchChatKind.BOT else WatchChatKind.GROUP
