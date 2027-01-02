package com.nadi2.client.data.meetings

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.offline.OfflineStore
import com.nadi2.client.data.offline.OfflineStore.Companion.string
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Who can read a bot's chat. */
@Serializable
enum class ChatPrivacy {
    @SerialName("private")
    PRIVATE,

    @SerialName("shared")
    SHARED,
}

/** The chat a meeting is recorded for. */
@Serializable
data class MeetingChat(
    val botId: String,
    val botName: String,
    val botColor: String? = null,
    val spaceId: String? = null,
    /** Null when it could not be read, and then nothing is ever sent. */
    val threadId: String? = null,
    /** Null when it could not be read, and then nothing is ever sent. */
    val privacy: ChatPrivacy? = null,
)

/** What is known of a recording besides its sound and words. */
@Serializable
data class MeetingRecord(
    val id: String,
    val chat: MeetingChat,
    /** In milliseconds since 1970. */
    val startedAt: Long,
    /** False while it records, and after a crash. */
    val ended: Boolean = false,
    /** It ended by itself, as with a phone call. */
    val interrupted: Boolean = false,
    /** The device did not take all of it. */
    val storageFailed: Boolean = false,
    /** It was sent once, whatever came back: an answer can get lost on its way. */
    val tried: Boolean = false,
    /** How much of the transcript the chat has, in characters. */
    val sentUpTo: Int = 0,
    /** All of it was sent. */
    val sent: Boolean = false,
)

/** A recording in the list. */
data class SavedMeeting(val record: MeetingRecord, val millis: Long)

/** A few seconds of sound, the [at]th of its recording. */
internal data class MeetingPiece(val at: Int, val packets: Int, /** Nothing but zeros. */ val silent: Boolean) {
    val millis: Long get() = packets * MeetingAudio.PACKET_MILLIS

    // Its name says all of this, so a list of names tells how long a recording is.
    val name: String get() = "${number(at)}-$packets${if (silent) "s" else ""}.aac"

    companion object {
        private val NAME = Regex("(\\d+)-(\\d+)(s?)\\.aac")

        fun of(name: String): MeetingPiece? = NAME.matchEntire(name)?.destructured?.let { (at, packets, silent) -> MeetingPiece(at.toInt(), packets.toInt(), silent.isNotEmpty()) }

        fun number(value: Int) = value.toString().padStart(6, '0')
    }
}

/** The words of [count] pieces from the piece [at] on. */
internal data class MeetingWords(val at: Int, val count: Int, val text: String)

/** One recording's own folder. */
internal class MeetingFolder(private val disk: OfflineDisk, private val path: String) {
    fun record(): MeetingRecord? = disk.read("$path/$RECORD")?.let {
        try {
            Nadi2Json.decodeFromString(MeetingRecord.serializer(), it.decodeToString())
        } catch (e: SerializationException) {
            null
        }
    }

    fun save(record: MeetingRecord): Boolean = disk.write("$path/$RECORD", Nadi2Json.encodeToString(MeetingRecord.serializer(), record).encodeToByteArray())

    /** The pieces from the first one on, up to one that is missing. */
    fun pieces(): List<MeetingPiece> = disk.list(path).mapNotNull { MeetingPiece.of(it.name) }.sortedBy { it.at }.let { all -> all.filterIndexed { i, piece -> piece.at == i } }

    fun save(piece: MeetingPiece, bytes: ByteArray): Boolean = disk.write("$path/${piece.name}", bytes)

    fun read(piece: MeetingPiece): ByteArray? = disk.read("$path/${piece.name}")

    /** The words kept so far, up to the first piece without any. Null when some cannot be read now. */
    fun words(): List<MeetingWords>? {
        val names = disk.list(path).mapNotNull { entry -> WORDS.matchEntire(entry.name)?.destructured?.let { (at, count) -> at.toInt() to (count.toInt() to entry.name) } }.toMap()
        val all = mutableListOf<MeetingWords>()
        var next = 0
        while (true) {
            val (count, name) = names[next] ?: return all
            all += MeetingWords(next, count, disk.read("$path/$name")?.decodeToString() ?: return null)
            next += count
        }
    }

    fun save(words: MeetingWords): Boolean = disk.write("$path/${MeetingPiece.number(words.at)}-${words.count}.txt", words.text.encodeToByteArray())

    /** Makes one sound file of all the pieces, called [name], and answers its whole path; null when the device cannot. */
    fun export(name: String): String? {
        val file = "$path/$EXPORT/$name"
        val pieces = pieces()
        val sizes = pieces.flatMap { MeetingAudio.sizes(read(it) ?: return null) }
        if (sizes.isEmpty()) return null
        val done = disk.write(file, MeetingAudio.m4aHead(sizes)) && pieces.all { piece -> read(piece)?.let { disk.append(file, MeetingAudio.body(it)) } == true }
        if (done) return disk.locate(file)
        dropExport()
        return null
    }

    fun dropExport() = disk.delete("$path/$EXPORT")

    fun delete() = disk.delete(path)

    private companion object {
        const val RECORD = "meeting.json"

        /** A folder in the recording's own, so that what was made for another app goes when the recording does. */
        const val EXPORT = "export"
        val WORDS = Regex("(\\d+)-(\\d+)\\.txt")
    }
}

/**
 * The recordings of one account of one server, in a folder of their own on [disk]. They stay when the
 * person signs out, as there is no other copy; only the same account finds them again. Those it made
 * while the server had its former address are still in [former], and are read and deleted there.
 */
internal class MeetingStore private constructor(private val disk: OfflineDisk, private val path: String, val user: String, private val former: List<String>) {
    fun folder(id: String) = MeetingFolder(disk, "${former.firstOrNull { disk.list("$it/$id").isNotEmpty() } ?: path}/$id")

    private fun folders() = (former + path).flatMap(disk::list).filter { it.folder }

    /** The newest first. One in [live] is still recording; another that never ended was cut off by a crash. */
    fun list(live: Set<String>): List<SavedMeeting> = folders().mapNotNull { entry ->
        val folder = folder(entry.name)
        var record = folder.record()?.takeIf { it.id == entry.name } ?: return@mapNotNull null
        val pieces = folder.pieces()
        if (record.id !in live) {
            if (pieces.isEmpty()) {
                folder.delete()
                return@mapNotNull null
            }
            if (!record.ended) record = record.copy(ended = true, interrupted = true).also(folder::save)
        }
        SavedMeeting(record, pieces.sumOf { it.millis })
    }.sortedByDescending { it.record.startedAt }

    /** Sound files made for another app the last time. */
    fun dropExports() = folders().forEach { folder(it.name).dropExport() }

    fun deleteAll() = (former + path).forEach(disk::delete)

    companion object {
        private const val ACCOUNT = "account.json"

        /** The folder of the account that [token] signed in to [server] before, without asking anyone. */
        fun known(disk: OfflineDisk, server: String, token: String): MeetingStore? {
            val at = serverFolder(server)
            val fingerprint = OfflineStore.folderName(token)
            return disk.list(at).filter { it.folder }.firstNotNullOfOrNull { entry ->
                val card = disk.read("$at/${entry.name}/$ACCOUNT")?.let(OfflineStore::parse)
                val user = card?.string("user")?.takeIf { card.string("token") == fingerprint && OfflineStore.folderName(it) == entry.name }
                user?.let { MeetingStore(disk, "$at/${entry.name}", it, former(server, it)) }
            }
        }

        /** The folder of [user], who is signed in to [server] with [token]. Null when the device takes nothing. */
        fun of(disk: OfflineDisk, server: String, token: String, user: String): MeetingStore? {
            val at = "${serverFolder(server)}/${OfflineStore.folderName(user)}"
            val card = JsonObject(mapOf("user" to JsonPrimitive(user), "token" to JsonPrimitive(OfflineStore.folderName(token))))
            return if (disk.write("$at/$ACCOUNT", OfflineStore.encode(card))) MeetingStore(disk, at, user, former(server, user)) else null
        }

        /** Where [user] kept recordings before [server] had the address it has now. */
        private fun former(server: String, user: String): List<String> =
            if (server.trimEnd('/').equals(Nadi2Config.DEFAULT_BASE_URL, ignoreCase = true)) Nadi2Config.FORMER_BASE_URLS.map { "${serverFolder(it)}/${OfflineStore.folderName(user)}" } else emptyList()

        private fun serverFolder(server: String) = OfflineStore.folderName(server.trimEnd('/').lowercase())
    }
}
