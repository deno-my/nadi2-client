package com.nadi2.client.data.storage

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.Serializable

/** What the bots of an organization keep on the server. */
@Serializable
data class StorageUsage(
    val files: Part = Part(),
    val computers: Part = Part(),
    val bots: List<OfBot> = emptyList(),
    val computerList: List<Computer> = emptyList(),
    val largestFiles: List<LargeFile> = emptyList(),
) {
    @Serializable
    data class Part(val bytes: Long = 0, val count: Int = 0)

    @Serializable
    data class Named(val id: String, val name: String)

    /** What one bot keeps, or all the people's own files or those of deleted bots in a space. */
    @Serializable
    data class OfBot(
        val bot: Named? = null,
        /** [BOT], [PEOPLE] or [DELETED_BOTS]. */
        val owner: String = BOT,
        val space: Named,
        val fileBytes: Long = 0,
        val computer: OnComputer = OnComputer(),
        val totalBytes: Long = 0,
    )

    @Serializable
    data class OnComputer(
        /** [NONE], [SHARED] with other bots, or [OWN]. */
        val kind: String = NONE,
        /** Null until its files are saved. */
        val bytes: Long? = null,
    )

    @Serializable
    data class Computer(
        val id: String,
        /** `team`, `dedicated` to a bot, or a `member`'s. */
        val scope: String,
        val botName: String? = null,
        val personName: String? = null,
        val spaceName: String = "",
        val bytes: Long? = null,
        val savedAt: String? = null,
    )

    @Serializable
    data class LargeFile(
        val id: String,
        /** [ARTIFACT] or [PAGE_IMAGE]. */
        val kind: String = ARTIFACT,
        /** Null for a file of someone else's that is private. */
        val name: String? = null,
        val botName: String? = null,
        val spaceName: String = "",
        val bytes: Long = 0,
    )

    val totalBytes: Long get() = files.bytes + computers.bytes

    /** More than one space keeps something, so each is named. */
    val severalSpaces: Boolean get() = (bots.map { it.space.name } + computerList.map { it.spaceName } + largestFiles.map { it.spaceName }).filter { it.isNotEmpty() }.distinct().size > 1

    companion object {
        const val BOT = "bot"
        const val PEOPLE = "people"
        const val DELETED_BOTS = "deleted-bots"
        const val NONE = "none"
        const val SHARED = "shared"
        const val OWN = "own"
        const val ARTIFACT = "artifact"
        const val PAGE_IMAGE = "page-image"
    }
}

/** On a server with [com.nadi2.client.data.ServerRoute.STORAGE_USAGE], for an owner or admin of the organization. */
suspend fun AppApiTransport.storageUsage(organizationId: String): Nadi2Result<StorageUsage> =
    get("/storage-usage", listOf("organizationId" to organizationId), StorageUsage.serializer())
