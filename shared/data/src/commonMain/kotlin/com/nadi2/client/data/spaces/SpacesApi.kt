package com.nadi2.client.data.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Something the person added themselves, which each of their spaces may use or not. */
@Serializable
data class SpaceItem(
    /** [SKILL], [PLUGIN] or [MCP_SERVER]. */
    val kind: String,
    val id: String,
    val name: String,
    val availability: Availability = Availability(),
) {
    @Serializable
    data class Availability(val allSpaces: Boolean = false, val spaceIds: List<String> = emptyList())

    companion object {
        const val SKILL = "skill"
        const val PLUGIN = "install"
        const val MCP_SERVER = "mcpServer"
    }
}

/** Managing spaces. */
interface SpacesApi {
    /** Only a space whose `canRename` is true. */
    suspend fun rename(spaceId: String, name: String): Nadi2Result<Unit>

    /** Deletes a space with its bots, and answers the space to open next. */
    suspend fun remove(spaceId: String): Nadi2Result<String>

    /** The person's own skills, plugins and MCP servers, in all their spaces. */
    suspend fun items(spaceId: String): Nadi2Result<List<SpaceItem>>

    /** Makes exactly [items] usable in a space. */
    suspend fun allow(spaceId: String, items: List<SpaceItem>): Nadi2Result<Unit>

    /** Which of the person's settings the space has of its own, such as [OWN_VAULT]; it follows the account in the rest. */
    suspend fun ownSettings(spaceId: String): Nadi2Result<List<String>>

    /** Gives the space a [setting] of its own or, with [own] off, deletes that. Answers as [ownSettings]. */
    suspend fun setOwn(spaceId: String, setting: String, own: Boolean): Nadi2Result<List<String>>

    suspend fun members(spaceId: String): Nadi2Result<SpaceMembers>

    /** Adds someone of the space's organization, one of [SpaceMembers.addable]. */
    suspend fun addMember(spaceId: String, userId: String): Nadi2Result<Unit>

    /** Makes a link for one person to join the space with, mailed to [email] when the server can send mail. */
    suspend fun invite(spaceId: String, email: String? = null): Nadi2Result<SpaceInvite>

    /** Ends every link nobody has used yet. */
    suspend fun cancelInvites(spaceId: String): Nadi2Result<Unit>

    companion object {
        const val OWN_VAULT = "credentials"
    }
}

/** [SpacesApi] over the App API, on a server with [com.nadi2.client.data.ServerRoute.RENAME_SPACE]. [transportIn] acts in one space. */
class AppApiSpaces(private val transportIn: (spaceId: String?) -> AppApiTransport) : SpacesApi {
    override suspend fun rename(spaceId: String, name: String) = post(spaceId, "", buildJsonObject { put("name", name.trim()) })

    // Asked from the space itself, so that it is one of the organization it is in.
    override suspend fun remove(spaceId: String) = post(spaceId, "/remove", JsonObject(emptyMap()), Removed.serializer()).map { it.activeSpaceId }

    override suspend fun items(spaceId: String) = transportIn(spaceId).get("/space-items", emptyList(), ListSerializer(SpaceItem.serializer()))

    override suspend fun allow(spaceId: String, items: List<SpaceItem>): Nadi2Result<Unit> {
        val chosen = buildJsonArray {
            for (item in items) addJsonObject {
                put("kind", item.kind)
                put("id", item.id)
            }
        }
        val body = buildJsonObject {
            put("spaceId", spaceId)
            put("items", chosen)
        }
        return transportIn(spaceId).send("POST", "/space-items", emptyList(), body, JsonObject.serializer(), JsonElement.serializer()).map { }
    }

    override suspend fun ownSettings(spaceId: String) = transportIn(spaceId).get("/space-settings", emptyList(), ListSerializer(String.serializer()))

    override suspend fun setOwn(spaceId: String, setting: String, own: Boolean): Nadi2Result<List<String>> {
        val body = buildJsonObject {
            put("setting", setting)
            put("enabled", own)
        }
        return transportIn(spaceId).send("POST", "/space-settings", emptyList(), body, JsonObject.serializer(), ListSerializer(String.serializer()))
    }

    override suspend fun members(spaceId: String) =
        transportIn(spaceId).get("/spaces/${spaceId.encodeURLPathPart()}/members", emptyList(), SpaceMembers.serializer())

    override suspend fun addMember(spaceId: String, userId: String) = post(spaceId, "/members", buildJsonObject { put("userId", userId) })

    override suspend fun invite(spaceId: String, email: String?) =
        post(spaceId, "/invites", buildJsonObject { if (email != null) put("email", email.trim()) }, SpaceInvite.serializer())

    override suspend fun cancelInvites(spaceId: String) = post(spaceId, "/invites/cancel", JsonObject(emptyMap()))

    private suspend fun post(spaceId: String, path: String, body: JsonObject): Nadi2Result<Unit> = post(spaceId, path, body, JsonElement.serializer()).map { }

    private suspend fun <T> post(spaceId: String, path: String, body: JsonObject, answer: KSerializer<T>): Nadi2Result<T> =
        transportIn(spaceId).send("POST", "/spaces/${spaceId.encodeURLPathPart()}$path", emptyList(), body, JsonObject.serializer(), answer)

    @Serializable
    private class Removed(val activeSpaceId: String)
}
