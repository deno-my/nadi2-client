package com.nadi2.client.data.artifacts

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.downloadFile
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject

/**
 * One file in the Space, as `GET /artifacts` lists it: its name, size and [version] are the newest
 * version's. [id] names the whole file (its first version) for the versions and for removing it;
 * [latestId] is the newest version, the one to download. [canRemove] false means the server refuses
 * this person's delete: only those who may change the file's bot delete its files.
 */
@Serializable
data class Artifact(
    val id: String,
    val botId: String? = null,
    val groupId: String? = null,
    val name: String,
    val description: String? = null,
    val mimeType: String = "application/octet-stream",
    val size: Long = 0,
    val version: Int = 1,
    val createdAt: String = "",
    val versionCount: Int = 1,
    val latestId: String? = null,
    /** An older server without the field lets every member delete. */
    val canRemove: Boolean = true,
) {
    /** The version to open: the newest. An older server without [latestId] gives the first. */
    val openId: String get() = latestId ?: id
}

/** One version of a file, newest first in `GET /artifacts/{familyId}/versions`. */
@Serializable
data class ArtifactVersion(
    val id: String,
    val botId: String? = null,
    val groupId: String? = null,
    val name: String,
    val description: String? = null,
    val mimeType: String = "application/octet-stream",
    val size: Long = 0,
    val version: Int = 1,
    val createdAt: String = "",
)

@Serializable
data class ArtifactPage(val items: List<Artifact> = emptyList(), val nextCursor: String? = null)

@Serializable
private data class Ok(val ok: Boolean = true)

@Serializable
private data class ArtifactIds(val artifactIds: List<String>)

@Serializable
private data class Kept(val readOnlyIds: List<String> = emptyList())

/** The Space's files on the App API. */
class ArtifactsApi(private val transport: AppApiTransport) {
    /** A page of files, newest first. Send [ArtifactPage.nextCursor] back as [cursor] with the same filters. */
    suspend fun list(botId: String?, madeByBots: Boolean, cursor: String?, limit: Int = PAGE): Nadi2Result<ArtifactPage> =
        transport.get(
            "/artifacts",
            listOf("botId" to botId, "madeByBots" to if (madeByBots) "true" else null, "cursor" to cursor, "limit" to limit.toString()),
            ArtifactPage.serializer(),
        )

    suspend fun versions(familyId: String): Nadi2Result<List<ArtifactVersion>> =
        transport.get("/artifacts/${familyId.encodeURLPathPart()}/versions", emptyList(), ListSerializer(ArtifactVersion.serializer()))

    /** Deletes every version of the file, for good. */
    suspend fun remove(familyId: String): Nadi2Result<Unit> =
        transport.send("POST", "/artifacts/${familyId.encodeURLPathPart()}/remove", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), Ok.serializer()).map { }

    /** Deletes the files [familyIds], at most [MAX_REMOVED] at a time. Answers the ones the person may not delete, which stay. */
    suspend fun removeMany(familyIds: List<String>): Nadi2Result<List<String>> =
        transport.send("POST", "/artifacts/remove", emptyList(), ArtifactIds(familyIds), ArtifactIds.serializer(), Kept.serializer()).map { it.readOnlyIds }

    /** Reads one version's bytes without naming a chat, as the file may have none. */
    suspend fun download(artifactId: String, onChunk: suspend (ByteArray, Int) -> Unit): Nadi2Result<String?> =
        transport.downloadFile(artifactId, botId = null, groupId = null, onChunk = onChunk)

    companion object {
        /** Files per page, the most the server gives. */
        const val PAGE = 60

        /** Files deleted with one request, the most the server takes. */
        const val MAX_REMOVED = 100
    }
}
