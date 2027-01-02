package com.nadi2.client.data.offline

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Sha256
import com.nadi2.client.data.prefs.LocalPreferences
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** Reads and writes of every [OfflineStore] go here one after the other, also those of a session that is ending. */
private val OfflineWork: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)

/**
 * What the device keeps of one signed-in account to read without a connection: the chat list, the
 * last [MAX_AGE] of each chat and the files the person opened, at most [maxBytes] with every other
 * account's. The oldest goes first. It is a copy: whatever is damaged or missing is dropped and
 * read from the server again.
 *
 * Each server and account has a folder of its own, found at start by the session's token, whose
 * fingerprint it holds, or by the account's id once the server has said it. Nothing is read from
 * a folder that matches neither.
 *
 * Secrets are taken out before anything is written, see [SecretMask].
 *
 * @param readUser Asks the server who is signed in; null when it does not answer.
 */
class OfflineStore(
    private val disk: OfflineDisk,
    private val preferences: LocalPreferences,
    server: String,
    token: String,
    private val scope: CoroutineScope,
    private val readUser: suspend () -> String?,
    internal val now: () -> Instant = Clock.System::now,
    private val maxBytes: Long = MAX_BYTES,
    private val work: CoroutineDispatcher = OfflineWork,
) {
    private val serverFolder = folderName(server.trimEnd('/').lowercase())
    private val fingerprint = folderName(token)

    private val mutableOn = MutableStateFlow(preferences.boolean(ON_KEY) != false)

    /** Whether the person lets the device keep anything. */
    val on: StateFlow<Boolean> = mutableOn.asStateFlow()

    private val mutableUsed = MutableStateFlow<Long?>(null)

    /** How many bytes are kept of this account; null until [measure] has counted them. */
    val used: StateFlow<Long?> = mutableUsed.asStateFlow()

    /** This account's folder, once it is known. */
    @Volatile
    private var folder: AccountFolder? = null

    /** The session is over: what is still on its way is not written any more. */
    @Volatile
    private var closed = false

    /** The device was looked through for this session's folder. */
    private val opened = CompletableDeferred<Unit>()

    /** The folder is known, or cannot be made. */
    private val known = CompletableDeferred<Unit>()
    private var identifying: Job? = null

    /** The device could be looked through: it was not locked. */
    private var looked = false

    /** About how much all accounts keep. */
    private var size = 0L

    /** Finds what the device has of this account. Call it once. */
    fun start() {
        scope.launch(work) {
            if (on.value) guarded { open() } else guarded { wipe() }
            opened.complete(Unit)
            if (on.value) identify()
        }
    }

    private fun open() {
        val stamp = disk.read(STAMP)
        // Written but not readable: the phone is locked. What is there stays.
        if (stamp == null && disk.has(STAMP)) return
        val version = stamp?.let { parse(it) }?.let { it["v"] as? JsonPrimitive }?.intOrNull
        if (version != VERSION) {
            // From another version of the app, or damaged: the server has it all.
            wipe()
            // Full, or locked: tried again later.
            if (!disk.write(STAMP, """{"v":$VERSION}""".encodeToByteArray())) return
        }
        // No session of the former address comes back to read or delete these.
        for (former in Nadi2Config.FORMER_BASE_URLS) disk.delete(folderName(former))
        for (account in disk.list(serverFolder)) {
            val at = "$serverFolder/${account.name}"
            val bytes = disk.read("$at/$ACCOUNT")
            if (bytes == null && disk.has("$at/$ACCOUNT")) continue
            val card = bytes?.let { parse(it) }
            // Nobody can say whose it is.
            if (card == null) disk.delete(at) else if (card.string("token") == fingerprint) take(at, card.string("user").orEmpty())
        }
        size = weigh("")
        trim()
        looked = true
    }

    private suspend fun identify() {
        if (folder != null) {
            known.complete(Unit)
            return
        }
        if (identifying?.isActive == true) return
        identifying = scope.launch(work) {
            var user: String? = null
            var pause = FIRST_PAUSE_MILLIS
            while (!closed && on.value) {
                if (!looked) guarded { open() }
                if (folder != null) break
                if (user == null) user = readUser()
                val id = user
                if (id != null) {
                    guarded { adopt(id) }
                    known.complete(Unit)
                }
                if (folder != null) break
                delay(pause)
                pause = minOf(pause * 2, LAST_PAUSE_MILLIS)
            }
            known.complete(Unit)
        }
    }

    /** The server said who is signed in. */
    private fun adopt(user: String) {
        if (closed || !on.value || !looked) return
        val at = "$serverFolder/${folderName(user)}"
        val card = JsonObject(mapOf("v" to JsonPrimitive(VERSION), "user" to JsonPrimitive(user), "token" to JsonPrimitive(fingerprint)))
        if (disk.write("$at/$ACCOUNT", encode(card))) take(at, user)
    }

    /** Goes on with the folder [at]. A device holds one session of a server, so another account's folder there is left over. */
    private fun take(at: String, user: String) {
        folder = AccountFolder(at, user, disk, now, ::grew)
        for (other in disk.list(serverFolder)) if ("$serverFolder/${other.name}" != at) disk.delete("$serverFolder/${other.name}")
    }

    /** Runs [block] on this account's folder, or answers null when there is none or it cannot be read. */
    internal suspend fun <T> read(block: AccountFolder.() -> T): T? {
        opened.await()
        return withContext(work) { folder?.takeIf { !closed && on.value }?.let { at -> guarded { at.block() } } }
    }

    /** The same for a change, in the order they are made and also after the screen that made it is gone. */
    internal fun <T> write(block: AccountFolder.() -> T): Deferred<T?> {
        if (closed || !on.value) return CompletableDeferred(value = null)
        return scope.async(work) {
            known.await()
            folder?.takeIf { !closed && on.value }?.let { at -> guarded { at.block() } }
        }
    }

    /** The bytes kept as [name], without waiting for what is being written. For a file that is read on any thread. */
    internal fun file(name: String): OpenedFile? {
        val at = folder?.takeIf { !closed && on.value } ?: return null
        val path = "${at.files}/$name"
        return if (disk.has(path)) OpenedFile(disk, path) else null
    }

    /** The account the device keeps things of for this session, also without a connection; null when it has nothing of it yet. */
    suspend fun user(): String? {
        opened.await()
        return folder?.user?.ifEmpty { null }
    }

    /** What is kept as [name], such as the chat list as the server last gave it. */
    suspend fun value(name: String): JsonElement? = read { value(name) }

    fun keep(name: String, value: JsonElement) {
        write { keep(name, value) }
    }

    /** The bytes at the server's [path], which never change there: from the device, or from [load] and then kept. */
    suspend fun <R> bytes(path: String, found: (ByteArray) -> R, load: suspend () -> Pair<R, ByteArray?>): R {
        val name = "photo-" + folderName(path)
        read { file(name) }?.let { return found(it) }
        val (answer, bytes) = load()
        if (bytes != null) write { keepFile(name, bytes) }
        return answer
    }

    /** What the device keeps of the chat [key]. */
    fun chat(key: String): KeptChat = KeptChat(this, key)

    /** Lets the device keep things or not. Not also deletes what it kept, of every account. */
    fun setOn(value: Boolean) {
        if (value == on.value) return
        preferences.setBoolean(ON_KEY, value)
        preferences.setString(CLEARED_KEY, "")
        mutableOn.value = value
        scope.launch(work) {
            if (on.value) {
                guarded { open() }
                identify()
            } else {
                folder = null
                looked = false
                guarded { wipe() }
                mutableUsed.value = 0
            }
        }
    }

    /** Deletes what is kept of this account. From here on only what is new is kept, and what is opened. */
    fun clear() {
        preferences.setString(CLEARED_KEY, now().toString())
        scope.launch(work) {
            folder?.let { at -> guarded { at.empty() } }
            guarded { size = weigh("") }
            mutableUsed.value = folder?.let { at -> guarded { weigh(at.path) } } ?: 0
        }
    }

    /** When the person last emptied it. */
    internal val clearedAt: Instant? get() = preferences.string(CLEARED_KEY)?.let { Instant.parseOrNull(it) }

    /** Counts what is kept, for [used]. */
    fun measure() {
        scope.launch(work) {
            opened.await()
            mutableUsed.value = folder?.let { at -> guarded { weigh(at.path) } } ?: 0
        }
    }

    /** Signed out: everything of this account goes, before the session is forgotten. */
    suspend fun forget() {
        closed = true
        withContext(NonCancellable + work) {
            folder = null
            guarded { disk.delete(serverFolder) }
            preferences.setString(CLEARED_KEY, "")
        }
    }

    /** This session's screens are gone. What is kept stays. */
    fun close() {
        closed = true
    }

    private fun wipe() {
        for (entry in disk.list("")) disk.delete(entry.name)
        size = 0
    }

    private fun weigh(path: String): Long = disk.list(path).sumOf { if (it.folder) weigh(if (path.isEmpty()) it.name else "$path/${it.name}") else it.size }

    private fun grew(bytes: Long) {
        size += bytes
        if (size > maxBytes) trim()
    }

    private class Old(val path: String, val size: Long, val at: Long)

    /** Drops the oldest days of chats, and the files not opened for longest, of any account, until there is room again. */
    private fun trim() {
        if (size <= maxBytes) return
        size = weigh("")
        if (size <= maxBytes) return
        val all = ArrayList<Old>()
        for (server in disk.list("").filter { it.folder }) for (user in disk.list(server.name)) {
            val at = "${server.name}/${user.name}"
            for (file in disk.list("$at/$FILES")) all += Old("$at/$FILES/${file.name}", file.size, file.usedAt)
            for (chat in disk.list("$at/$CHATS")) for (day in disk.list("$at/$CHATS/${chat.name}")) {
                dayEnd(day.name)?.let { all += Old("$at/$CHATS/${chat.name}/${day.name}", day.size, it.toEpochMilliseconds()) }
            }
        }
        // A little more than needed, so that the next message does not count it all again.
        val aim = maxBytes - maxBytes / 20
        folder?.let { it.dropped++ }
        for (old in all.sortedBy { it.at }) {
            if (size <= aim) break
            disk.delete(old.path)
            size -= old.size
        }
    }

    companion object {
        /** How much every account on the device may keep together. */
        const val MAX_BYTES: Long = 500L * 1024 * 1024

        /** How far back a chat is kept. */
        val MAX_AGE = 30.days

        /** The form everything is written in. A store of another one is dropped. */
        internal const val VERSION = 1
        internal const val STAMP = "store.json"
        internal const val ACCOUNT = "account.json"
        internal const val FILES = "files"
        internal const val CHATS = "chats"

        /** The switch in Settings, and when Clear was last pressed. */
        internal const val ON_KEY = "offline.keep"
        internal const val CLEARED_KEY = "offline.cleared"
        private const val FIRST_PAUSE_MILLIS = 3_000L
        private const val LAST_PAUSE_MILLIS = 60_000L

        /** A name that tells nothing of [of], in characters every file system takes. */
        internal fun folderName(of: String): String =
            Sha256.digest(of.encodeToByteArray()).take(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

        internal fun parse(bytes: ByteArray): JsonObject? = try {
            Nadi2Json.parseToJsonElement(bytes.decodeToString()) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null
        }

        internal fun encode(value: JsonObject): ByteArray = Nadi2Json.encodeToString(JsonObject.serializer(), value).encodeToByteArray()

        internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        /** Keeping is an extra: when the device fails at it, the app goes on without. */
        internal inline fun <T> guarded(block: () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}

/** A file kept on the device. */
internal class OpenedFile(private val disk: OfflineDisk, private val path: String) {
    val at: String get() = disk.locate(path)

    fun touch() = disk.touch(path)

    fun read(): ByteArray? = disk.read(path)

    fun readHead(count: Int): ByteArray? = disk.readHead(path, count)
}

/** One account's folder: `account.json`, `values`, `chats` with a folder each, and `files`. */
internal class AccountFolder(val path: String, val user: String, val disk: OfflineDisk, val now: () -> Instant, private val grew: (Long) -> Unit) {
    /** Goes up when days of chats were dropped to make room, or as damaged. */
    var dropped = 0

    val files = "$path/${OfflineStore.FILES}"
    private val values = "$path/values"
    private val chats = "$path/${OfflineStore.CHATS}"

    fun put(at: String, value: JsonObject): Boolean {
        val bytes = OfflineStore.encode(value)
        if (!disk.write(at, bytes)) return false
        grew(bytes.size.toLong())
        return true
    }

    /** The object at [at]; null when there is none. A damaged one is deleted. */
    fun get(at: String): JsonObject? {
        val bytes = disk.read(at)
        if (bytes == null) {
            if (disk.has(at)) throw NotReadable()
            return null
        }
        return OfflineStore.parse(bytes) ?: null.also { disk.delete(at) }
    }

    fun value(name: String): JsonElement? = get("$values/${OfflineStore.folderName(name)}.json")?.get("value")

    fun keep(name: String, value: JsonElement) {
        val clean = SecretMask().clean(value)
        if (guardedValue(name) != clean) put("$values/${OfflineStore.folderName(name)}.json", JsonObject(mapOf("value" to clean)))
    }

    private fun guardedValue(name: String) = OfflineStore.guarded { value(name) }

    fun dropValue(name: String) = disk.delete("$values/${OfflineStore.folderName(name)}.json")

    fun file(name: String): ByteArray? = disk.read("$files/$name")?.also { disk.touch("$files/$name") }

    fun keepFile(name: String, bytes: ByteArray) {
        if (disk.write("$files/$name", bytes)) grew(bytes.size.toLong())
    }

    /** Keeps a copy of the file at [from]. */
    fun copyFile(name: String, from: String) {
        if (!disk.copyIn(from, "$files/$name")) return
        grew(disk.list(files).firstOrNull { it.name == name }?.size ?: 0)
    }

    fun chat(id: String) = ChatFolder("$chats/$id", this)

    /** Deletes the chats among [before] that are not in [after], as the server no longer lists them. */
    fun dropChats(before: Collection<String>, after: Set<String>) {
        for (id in before) if (id !in after) {
            chat(id).drop()
        }
    }

    /** Deletes everything but whose folder it is. */
    fun empty() {
        disk.delete(values)
        disk.delete(chats)
        disk.delete(files)
    }
}

/** What is there cannot be read now, as on a locked phone. It is left as it is. */
internal class NotReadable : Exception("Not readable now")

/** The ids of the files the message or messages in [element] show. */
internal fun artifactsIn(element: JsonElement, into: MutableSet<String> = HashSet()): Set<String> {
    when (element) {
        is JsonObject -> for ((key, value) in element) {
            if (key == "artifactId" && value is JsonPrimitive) value.contentOrNull?.let { into += it } else artifactsIn(value, into)
        }
        is JsonArray -> element.forEach { artifactsIn(it, into) }
        else -> Unit
    }
    return into
}
