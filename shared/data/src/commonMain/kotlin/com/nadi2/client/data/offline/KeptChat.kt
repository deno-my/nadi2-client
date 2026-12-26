package com.nadi2.client.data.offline

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.api.app.ThreadsGetResponse
import com.nadi2.client.api.app.ThreadsMessagesResponse
import com.nadi2.client.api.app.ThreadsSubscribeEvent
import com.nadi2.client.data.offline.OfflineStore.Companion.string
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveHelper
import com.nadi2.client.data.thread.LiveRow
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.toChatMessage
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.Deferred
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.longOrNull

/** What a chat shows besides its messages, kept so that it does not change shape once the server answers. */
@Serializable
data class KeptLook(
    val members: List<Member> = emptyList(),
    /** The replies that stand still until a card is answered. */
    val waiting: List<Run> = emptyList(),
    val failures: List<Failure> = emptyList(),
    /** What started each run, by run id. */
    val triggers: Map<String, String> = emptyMap(),
) {
    @Serializable
    data class Member(val botId: String, val name: String, val color: String, val logo: Boolean = false)

    @Serializable
    data class Run(val runId: String, val botId: String? = null, val userId: String? = null, val routineName: String? = null)

    @Serializable
    data class Failure(val runId: String, val botId: String? = null, val message: String, val retryable: Boolean = false)
}

/** Messages of a chat from the device, oldest first. */
class KeptPage(
    val messages: List<ChatMessage>,
    /** There are older ones, on the device or the server. */
    val older: Boolean,
    val look: KeptLook = KeptLook(),
    /** Who is signed in. */
    val userId: String? = null,
)

/**
 * What the device keeps of one chat. The messages it has are always the newest without one missing
 * between them; where that cannot be, the older ones are dropped and read from the server again.
 */
class KeptChat internal constructor(private val store: OfflineStore, key: String) {
    private val id = idOf(key)

    /** Used only while the store works. */
    private val mask = SecretMask()

    /** The last write failed, so what comes next would leave a gap. */
    private var broken = false

    /** [AccountFolder.dropped] when the newest page came: days that went since may have left a gap for older pages. */
    private var droppedBefore = 0

    private suspend fun <T> read(block: AccountFolder.(ChatFolder) -> T): T? = store.read { block(chat(id)) }

    private fun <T> write(block: AccountFolder.(ChatFolder) -> T): Deferred<T?> = store.write { block(chat(id)) }

    /** The newest messages; null when the device has none. */
    suspend fun open(): KeptPage? = read { chat ->
        val card = chat.card()
        chat.page(before = Long.MAX_VALUE, PAGE, card)?.let { KeptPage(it.messages, it.older, card.look, user) }
    }

    /** The messages before [before]; null when the device has none of those. */
    suspend fun older(before: Long): KeptPage? = read { chat -> chat.page(before, PAGE, chat.card()) }

    /** The server's newest page. Answers whether older ones have to be read to make sure of those kept. */
    fun loaded(thread: ThreadsGetResponse): Deferred<Boolean?> = write { chat ->
        val card = chat.card()
        val rows = thread.messages.filter { !LiveHelper.isLive(it.id) && !LiveRow.isLive(it.id) }
        broken = false
        droppedBefore = dropped
        if (rows.isEmpty()) {
            // A cleared chat.
            if (thread.olderCursor == null) chat.replace(Long.MIN_VALUE, Long.MAX_VALUE, emptyList())
            chat.put(card.copy(cursor = thread.cursor, startsAt = null, from = null, checkedAt = now().toString(), look = lookOf(thread)))
            return@write false
        }
        // The page goes further back than its first message when the server left out some it does not show.
        val from = minOf(rows.first().seq, thread.olderCursor ?: Long.MAX_VALUE)
        val newest = chat.newest()
        val joins = newest != null && newest >= from - 1
        if (thread.olderCursor == null || !joins) chat.dropBefore(from, gone = thread.olderCursor == null)
        broken = !chat.replace(from, Long.MAX_VALUE, clean(rows, chat, from))
        val checked = card.checkedAt?.let { Instant.parseOrNull(it) }
        val sure = joins && card.cursor == thread.cursor && checked != null && now() - checked < CHECK_AGAIN
        val more = !broken && thread.olderCursor != null && !sure && chat.isRecent(rows.first().createdAt)
        chat.put(
            card.copy(
                cursor = thread.cursor,
                startsAt = if (thread.olderCursor == null) rows.first().seq else card.startsAt.takeIf { joins },
                from = if (joins && thread.olderCursor != null) minOf(from, card.from ?: from) else from,
                checkedAt = if (sure) card.checkedAt else now().toString().takeIf { !more },
                look = lookOf(thread),
            ),
        )
        more
    }

    /** A page the server gave for the messages before [before]. Answers whether the next one is wanted too. */
    fun loadedOlder(before: Long, page: ThreadsMessagesResponse): Deferred<Boolean?> = write { chat ->
        val card = chat.card()
        // Not next to what is kept.
        if (broken || droppedBefore != dropped || before < (card.from ?: return@write false)) return@write false
        val rows = page.messages.filter { !LiveHelper.isLive(it.id) && !LiveRow.isLive(it.id) }
        val first = rows.firstOrNull()?.seq
        val from = minOf(first ?: before, page.olderCursor ?: Long.MAX_VALUE)
        broken = !chat.replace(from, before, clean(rows.map { Nadi2Json.encodeToJsonElement(it) as JsonObject }))
        if (page.olderCursor == null) chat.dropBefore(from, gone = true)
        val more = !broken && page.olderCursor != null && (rows.isEmpty() || chat.isRecent(rows.first().createdAt))
        chat.put(
            card.copy(
                startsAt = if (page.olderCursor == null) first ?: chat.oldest() else card.startsAt,
                from = if (broken) card.from else minOf(from, card.from),
                checkedAt = if (more) card.checkedAt else now().toString(),
            ),
        )
        more
    }

    /** A live change to the messages. [seq] and [createdAt] are the place and the time the chat gave a new one. */
    fun happened(event: ThreadsSubscribeEvent, seq: Long?, createdAt: Instant? = null) {
        write { chat ->
            if (broken || !chat.exists) return@write
            val payload = event.payload
            val messageId = payload.string("messageId")
            when (event.type) {
                "thread.message.created" -> {
                    val message = JsonObject(
                        buildMap {
                            put("id", JsonPrimitive(messageId ?: event.id))
                            put("threadId", JsonPrimitive(event.threadId))
                            put("seq", JsonPrimitive(seq ?: return@write))
                            put("role", JsonPrimitive(payload.string("role") ?: "system"))
                            put("blocks", JsonArray(ChatMessage.blocksOf(payload)))
                            put("createdAt", JsonPrimitive(createdAt?.toString() ?: event.createdAt))
                            if (payload.string("role") == "bot") put("botId", JsonPrimitive(event.botId))
                            event.runId?.let { put("runId", JsonPrimitive(it)) }
                            for (field in AS_SENT) payload[field]?.let { put(field, it) }
                        },
                    )
                    broken = !chat.put(clean(message, chat))
                }
                "thread.message.updated" -> chat.change(messageId ?: return@write) { was ->
                    JsonObject(was + ("blocks" to mask.clean(JsonArray(ChatMessage.blocksOf(payload)))))
                }
                "thread.message.reaction" -> if (payload["removed"] == JsonPrimitive(true)) chat.change(messageId ?: return@write) { null }
                "thread.cleared" -> {
                    chat.replace(Long.MIN_VALUE, Long.MAX_VALUE, emptyList())
                    chat.put(chat.card().copy(startsAt = null))
                }
            }
        }
    }

    /** What the chat shows besides its messages has changed. */
    fun looks(look: KeptLook) {
        write { chat -> if (chat.exists) chat.put(chat.card().copy(look = clean(look))) }
    }

    /** The chat was followed up to the event [cursor], so nothing until there was missed. */
    fun left(cursor: Long) {
        write { chat -> if (chat.exists && !broken) chat.put(chat.card().copy(cursor = cursor)) }
    }

    /** Whether the chat was filled while the list said [stamp] of it. */
    internal suspend fun isFilled(stamp: String): Boolean = read { chat -> chat.card().filled == stamp } == true

    internal fun filled(stamp: String) {
        write { chat -> if (!broken) chat.put(chat.card().copy(filled = stamp)) }
    }

    private fun lookOf(thread: ThreadsGetResponse) = clean(ThreadStore.lookOf(thread))

    private fun clean(look: KeptLook): KeptLook = Nadi2Json.decodeFromJsonElement(mask.clean(Nadi2Json.encodeToJsonElement(look)))

    private fun clean(rows: List<ThreadsGetResponse.MessagesItem>, chat: ChatFolder, first: Long) =
        mask.messages(rows.map { Nadi2Json.encodeToJsonElement(it) as JsonObject }, before = chat.before(first))

    private fun clean(rows: List<JsonObject>) = mask.messages(rows)

    private fun clean(message: JsonObject, chat: ChatFolder): JsonObject = mask.message(message, before = chat.before(message.seq))

    companion object {
        /** As many as the server's first page has. */
        internal const val PAGE = 40

        /** How long a chat is trusted while the server says that nothing happened in it. Old messages are deleted there without a word. */
        private val CHECK_AGAIN = 1.days

        /** Fields of a new message that its event has in the same form. */
        private val AS_SENT = listOf("author", "replyToMessageId", "replyQuote", "replyQuotes", "replyPreview", "callId")

        internal fun idOf(key: String) = OfflineStore.folderName(key)
    }
}

internal val JsonObject.seq: Long get() = (this["seq"] as? JsonPrimitive)?.longOrNull ?: 0

/** When the day a file is named for is over; null for another file. */
internal fun dayEnd(name: String): Instant? =
    if (name.length == 15 && name[4] == '-' && name.endsWith(".json")) runCatching { LocalDate.parse(name.removeSuffix(".json")).atStartOfDayIn(TimeZone.UTC) + 1.days }.getOrNull() else null

/** `chat.json`. */
@Serializable
internal data class ChatCard(
    /** The newest event the messages show. */
    val cursor: Long? = null,
    /** The first message there is, when that is known. */
    val startsAt: Long? = null,
    /** The place from which on the server has given every message. */
    val from: Long? = null,
    /** When every message kept was last compared with the server's; null while that is not done. */
    val checkedAt: String? = null,
    val filled: String? = null,
    val look: KeptLook = KeptLook(),
)

/** One chat's folder: `chat.json`, and the messages in a file for each day (UTC), so that the oldest can go without rewriting the rest. */
internal class ChatFolder(private val path: String, private val account: AccountFolder) {
    private val disk get() = account.disk
    private val cardPath = "$path/chat.json"

    val exists: Boolean get() = disk.has(cardPath)

    fun card(): ChatCard = account.get(cardPath)?.let { card -> OfflineStore.guarded { Nadi2Json.decodeFromJsonElement<ChatCard>(card) } } ?: ChatCard()

    fun put(card: ChatCard): Boolean = account.put(cardPath, Nadi2Json.encodeToJsonElement(card) as JsonObject)

    private val oldestAllowed: Instant get() = account.now() - OfflineStore.MAX_AGE

    fun isRecent(createdAt: String): Boolean = (Instant.parseOrNull(createdAt) ?: return true) >= oldestAllowed

    /** The names of the days, newest first. Those past the limit are deleted. */
    private fun days(): List<String> {
        val limit = oldestAllowed
        val (kept, old) = disk.list(path).mapNotNull { entry -> dayEnd(entry.name)?.let { entry.name to it } }.partition { it.second >= limit }
        old.forEach { disk.delete("$path/${it.first}") }
        return kept.map { it.first }.sortedDescending()
    }

    /** The messages of a day by their place. A damaged day goes with those before it, so that none is missing in between. */
    private fun day(name: String): List<JsonObject> {
        val messages = (account.get("$path/$name")?.get("messages") as? JsonArray)?.map { it as? JsonObject }
        if (messages == null || null in messages) {
            disk.list(path).filter { dayEnd(it.name) != null && it.name <= name }.forEach { disk.delete("$path/${it.name}") }
            account.dropped++
            return emptyList()
        }
        return messages.filterNotNull().filter { isRecent(it.string("createdAt").orEmpty()) }.sortedBy { it.seq }
    }

    private fun put(name: String, messages: List<JsonObject>): Boolean {
        if (messages.isEmpty()) {
            disk.delete("$path/$name")
            return true
        }
        return account.put("$path/$name", JsonObject(mapOf("messages" to JsonArray(messages))))
    }

    private fun dayOf(message: JsonObject): String =
        (Instant.parseOrNull(message.string("createdAt").orEmpty()) ?: account.now()).toLocalDateTime(TimeZone.UTC).date.toString() + ".json"

    fun newest(): Long? = days().firstNotNullOfOrNull { day(it).lastOrNull() }?.seq

    fun oldest(): Long? = days().asReversed().firstNotNullOfOrNull { day(it).firstOrNull() }?.seq

    /** The message before the place [seq]. */
    fun before(seq: Long): JsonObject? = days().firstNotNullOfOrNull { name -> day(name).lastOrNull { it.seq < seq } }

    fun page(before: Long, count: Int, card: ChatCard): KeptPage? {
        val found = ArrayList<JsonObject>()
        for (name in days()) {
            found.addAll(0, day(name).filter { it.seq < before })
            if (found.size > count) break
        }
        if (found.isEmpty()) return null
        val shown = found.takeLast(count)
        val messages = OfflineStore.guarded { shown.map { Nadi2Json.decodeFromJsonElement<ThreadsMessagesResponse.MessagesItem>(it).toChatMessage() } }
        if (messages == null) {
            // Not messages this app can read.
            drop()
            return null
        }
        return KeptPage(messages, older = found.size > shown.size || card.startsAt == null || shown.first().seq > card.startsAt)
    }

    /**
     * Puts [messages] in the place of all from [from] and before [until]. Answers false when the
     * device did not take them; what is kept then ends before them.
     */
    fun replace(from: Long, until: Long, messages: List<JsonObject>): Boolean {
        val was = HashMap<String, List<JsonObject>>()
        for (name in days()) {
            val day = day(name)
            if (day.isEmpty()) continue
            was[name] = day
            if (day.first().seq < from) break
        }
        val next = was.mapValuesTo(HashMap()) { (_, day) -> day.filterTo(ArrayList()) { it.seq < from || it.seq >= until } }
        val ids = messages.mapTo(HashSet()) { it.string("id") }
        next.values.forEach { day -> day.removeAll { it.string("id") in ids } }
        for (message in messages) if (isRecent(message.string("createdAt").orEmpty())) {
            val name = dayOf(message)
            next.getOrPut(name) { was[name]?.toCollection(ArrayList()) ?: if (disk.has("$path/$name")) day(name).toCollection(ArrayList()) else ArrayList() } += message
        }
        // Oldest first, so that what is kept has no gap wherever it stops.
        for (name in next.keys.sorted()) {
            val day = next.getValue(name).sortedBy { it.seq }
            if (day != was[name] && !put(name, day)) return false
        }
        // The files of what the server deleted.
        val gone = was.values.flatten().filter { it.seq in from..<until && it.string("id") !in ids }
        dropFiles(gone, kept = messages)
        return true
    }

    /** Drops every message before [seq]; [gone] when the server has deleted them. */
    fun dropBefore(seq: Long, gone: Boolean) {
        for (name in days()) {
            val day = day(name)
            val (old, kept) = day.partition { it.seq < seq }
            if (old.isEmpty()) continue
            // One that cannot be written again goes whole.
            if (!put(name, kept)) disk.delete("$path/$name")
            if (gone) dropFiles(old, kept)
        }
    }

    fun put(message: JsonObject): Boolean = replace(message.seq, message.seq + 1, listOf(message))

    /** Changes the message [id], or drops it when [change] answers null. */
    fun change(id: String, change: (JsonObject) -> JsonObject?) {
        for (name in days()) {
            val day = day(name)
            val at = day.indexOfFirst { it.string("id") == id }
            if (at < 0) continue
            val next = change(day[at])
            put(name, if (next == null) day - day[at] else day.toMutableList().also { it[at] = next })
            if (next == null) dropFiles(listOf(day[at]), emptyList())
            return
        }
    }

    private fun dropFiles(gone: List<JsonObject>, kept: List<JsonElement>) {
        val files = artifactsIn(JsonArray(gone))
        if (files.isEmpty()) return
        val still = artifactsIn(JsonArray(kept))
        for (file in files) if (file !in still) disk.delete("${account.files}/$file")
    }

    /** The chat is gone from the server. */
    fun drop() {
        OfflineStore.guarded { dropBefore(Long.MAX_VALUE, gone = true) }
        disk.delete(path)
    }
}
