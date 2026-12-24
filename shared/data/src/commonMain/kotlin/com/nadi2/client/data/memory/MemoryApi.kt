package com.nadi2.client.data.memory

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Whose memory it is. */
enum class MemoryOwner(internal val wire: String) {
    /** Every bot of the space reads it. */
    SPACE("user"),
    BOT("bot"),

    /** What a bot with private chats keeps for this person alone. */
    MEMBER("member"),
}

/** One note a bot keeps, in Markdown. */
@Serializable
data class MemoryDocument(
    val id: String,
    val path: String,
    val content: String,
    /** Goes up with each change, so one made meanwhile is not written over. */
    val revision: Long,
    val botId: String? = null,
) {
    /** The note every bot and space has, which cannot be deleted. */
    val isMain: Boolean get() = path == MAIN

    /** Where memories go once their time is over. */
    val isArchive: Boolean get() = path == ARCHIVE

    val fileName: String get() = path.substringAfterLast('/')

    /** Holds nothing: blank, or only the heading with the bot's name it was made with. */
    val isEmpty: Boolean get() = content.isBlank() || isMain && content.startsWith("# ") && content == content.substringBefore('\n') + "\n\n"

    /** Its first line that is not a heading. */
    val preview: String?
        get() = content.take(PREVIEW_READ).lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?.let { if (it.length > PREVIEW) it.take(PREVIEW).trimEnd() + "\u2026" else it }
}

private const val MAIN = "MEMORY.md"
private const val ARCHIVE = "ARCHIVE.md"
private const val PREVIEW = 160
private const val PREVIEW_READ = 4_000

/** How much of a bot's memory it reads. */
@Serializable
data class MemoryBudget(val documents: List<Use> = emptyList(), val omitted: List<Use> = emptyList()) {
    @Serializable
    data class Use(val totalBytes: Long, val includedBytes: Long = 0)

    /** How much no longer reaches the bot, in kilobytes, rounded up. */
    val lostKilobytes: Long get() = (omitted.sumOf { it.totalBytes } + documents.sumOf { it.totalBytes - it.includedBytes } + 1023) / 1024
}

/** Reads and changes what the bots of a space remember. */
interface MemoryApi {
    suspend fun documents(owner: MemoryOwner, botId: String? = null): Nadi2Result<List<MemoryDocument>>

    suspend fun budget(botId: String): Nadi2Result<MemoryBudget>

    /** Writes [content] over the [document] as it was read; a conflict (409) when it changed since. */
    suspend fun save(document: MemoryDocument, content: String): Nadi2Result<MemoryDocument>

    suspend fun remove(documentId: String): Nadi2Result<Unit>
}

/** [MemoryApi] over the App API, on a server with [com.nadi2.client.data.ServerRoute.MEMORY]. */
class AppApiMemory(private val transport: AppApiTransport) : MemoryApi {
    override suspend fun documents(owner: MemoryOwner, botId: String?): Nadi2Result<List<MemoryDocument>> =
        transport.get("/memory", listOf("scope" to owner.wire, "botId" to botId), ListSerializer(MemoryDocument.serializer()))

    override suspend fun budget(botId: String): Nadi2Result<MemoryBudget> = transport.get("/bots/${botId.encodeURLPathPart()}/memory-budget", emptyList(), MemoryBudget.serializer())

    override suspend fun save(document: MemoryDocument, content: String): Nadi2Result<MemoryDocument> = transport.send(
        "POST", "/memory/${document.id.encodeURLPathPart()}", emptyList(),
        JsonObject(mapOf("content" to JsonPrimitive(content), "expectedRevision" to JsonPrimitive(document.revision))), JsonObject.serializer(), MemoryDocument.serializer(),
    )

    override suspend fun remove(documentId: String): Nadi2Result<Unit> =
        transport.send("POST", "/memory/${documentId.encodeURLPathPart()}/remove", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), JsonObject.serializer()).map { }
}
