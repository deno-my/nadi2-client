package com.nadi2.client.data.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

    /** Whether it works in the space [spaceId]. */
    fun worksIn(spaceId: String): Boolean = availability.allSpaces || spaceId in availability.spaceIds

    /** Whether [other] is the same thing, whatever its name and its spaces are now. */
    fun same(other: SpaceItem): Boolean = kind == other.kind && id == other.id

    companion object {
        const val SKILL = "skill"
        const val PLUGIN = "install"
        const val MCP_SERVER = "mcpServer"
    }
}

/** These with [item] in exactly [spaceIds]. */
private fun List<SpaceItem>.with(spaceIds: List<String>, item: SpaceItem) = map { if (it.same(item)) it.copy(availability = SpaceItem.Availability(allSpaces = false, spaceIds)) else it }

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

    /**
     * Makes [item] usable in a space too, and answers the choices there are now. Everything the space
     * already has is sent along, as [allow] replaces the whole choice, so nothing is sent when that
     * cannot be read. With [alone], on a server with [com.nadi2.client.data.ServerRoute.PLACE_PLUGIN],
     * only [item] is sent, so that what someone changes elsewhere at that moment stays.
     */
    suspend fun addTo(spaceId: String, item: SpaceItem, alone: Boolean = false): Nadi2Result<List<SpaceItem>> {
        val all = when (val read = items(spaceId)) {
            is Nadi2Result.Success -> read.value
            is Nadi2Result.Failure -> return read
        }
        val now = all.firstOrNull { it.same(item) } ?: return Nadi2Result.Failure(Nadi2Error.Http(404, AppMessages.PLUGIN_GONE))
        if (now.worksIn(spaceId)) return Nadi2Result.Success(all)
        if (alone) {
            val where = SpaceItem.Availability(allSpaces = false, now.availability.spaceIds + spaceId)
            // The server finds it only from a space it is in.
            val from = now.availability.spaceIds.firstOrNull() ?: spaceId
            return place(from, now, where).map { said -> all.map { if (it.same(item)) it.copy(availability = said) else it } }
        }
        return allow(spaceId, all.filter { it.worksIn(spaceId) } + now).map { all.with(now.availability.spaceIds + spaceId, now) }
    }

    /**
     * Makes [item] work in [where], and answers where it works now. [spaceId] is a space it already
     * works in. Even for all spaces the server wants one of them named. Only on a server with
     * [com.nadi2.client.data.ServerRoute.PLACE_PLUGIN].
     */
    suspend fun place(spaceId: String, item: SpaceItem, where: SpaceItem.Availability): Nadi2Result<SpaceItem.Availability>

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

    /** Takes someone out of the space. Their bots, chats and routines in it stay. */
    suspend fun removeMember(spaceId: String, userId: String): Nadi2Result<Unit>

    /** Leaves a space of someone else's, and answers the space to open next. */
    suspend fun leave(spaceId: String): Nadi2Result<String>

    /** Whether everyone who joins the organization joins this space too. [name] is what the person was asked about. */
    suspend fun setEnrollment(spaceId: String, name: String, on: Boolean): Nadi2Result<Unit>

    /** The rules every bot in the space follows. */
    suspend fun policy(spaceId: String): Nadi2Result<SpacePolicy>

    /** Saves all of the rules, as [policy] has them. */
    suspend fun savePolicy(spaceId: String, policy: SpacePolicy): Nadi2Result<SpacePolicy>

    /** The size the space's computers start at. */
    suspend fun computerSize(spaceId: String): Nadi2Result<SpaceComputerSize>

    /** Null follows the account again. */
    suspend fun setComputerSize(spaceId: String, size: String?): Nadi2Result<Unit>

    companion object {
        const val OWN_VAULT = "credentials"
        const val OWN_MODELS = "models"
        const val OWN_APPROVALS = "confirmations"
        const val OWN_VOICE = "voice"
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

    override suspend fun place(spaceId: String, item: SpaceItem, where: SpaceItem.Availability): Nadi2Result<SpaceItem.Availability> {
        val body = buildJsonObject {
            put("kind", item.kind)
            put("id", item.id)
            put("allSpaces", where.allSpaces)
            put("spaceIds", JsonArray(where.spaceIds.map(::JsonPrimitive)))
        }
        return transportIn(spaceId).send("POST", "/space-items/set", emptyList(), body, JsonObject.serializer(), SpaceItem.Availability.serializer())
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

    override suspend fun removeMember(spaceId: String, userId: String) = post(spaceId, "/members/${userId.encodeURLPathPart()}/remove", JsonObject(emptyMap()))

    override suspend fun leave(spaceId: String) = post(spaceId, "/leave", JsonObject(emptyMap()), Removed.serializer()).map { it.activeSpaceId }

    override suspend fun setEnrollment(spaceId: String, name: String, on: Boolean) = post(
        spaceId, "/enrollment",
        buildJsonObject {
            put("spaceName", name)
            put("enabled", on)
        },
    )

    override suspend fun policy(spaceId: String) = transportIn(spaceId).get("/space-policy", emptyList(), SpacePolicy.serializer())

    override suspend fun savePolicy(spaceId: String, policy: SpacePolicy) =
        transportIn(spaceId).send("POST", "/space-policy", emptyList(), policy.toSave(), JsonObject.serializer(), SpacePolicy.serializer())

    override suspend fun computerSize(spaceId: String) = transportIn(spaceId).get("/computer-size", listOf("scope" to "space"), SpaceComputerSize.serializer())

    override suspend fun setComputerSize(spaceId: String, size: String?): Nadi2Result<Unit> {
        val body = buildJsonObject {
            put("scope", "space")
            put("size", size)
        }
        return transportIn(spaceId).send("POST", "/computer-size", emptyList(), body, JsonObject.serializer(), JsonElement.serializer()).map { }
    }

    private suspend fun post(spaceId: String, path: String, body: JsonObject): Nadi2Result<Unit> = post(spaceId, path, body, JsonElement.serializer()).map { }

    private suspend fun <T> post(spaceId: String, path: String, body: JsonObject, answer: KSerializer<T>): Nadi2Result<T> =
        transportIn(spaceId).send("POST", "/spaces/${spaceId.encodeURLPathPart()}$path", emptyList(), body, JsonObject.serializer(), answer)

    @Serializable
    private class Removed(val activeSpaceId: String)
}
