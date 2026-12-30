package com.nadi2.client.data.chats

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.GroupsCreateRequest
import com.nadi2.client.api.app.GroupsUpdateRequest
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.SpacesListResponse.SpacesItem.GroupsItem
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.chats.ChatList.Companion.toChatRow
import io.ktor.http.encodeURLPathPart

/** What the server takes for a group. */
object GroupLimits {
    const val MIN_BOTS: Int = 2
    const val MAX_BOTS: Int = 10
    const val MAX_NAME: Int = 80

    /** What a group is called that was given no name: its bots, in the order they were picked, as in the other Nadi Bot apps. */
    fun nameOf(bots: List<String>): String {
        val name = bots.joinToString(", ") { it.trim() }.trim().take(MAX_NAME)
        return (if (name.lastOrNull()?.isHighSurrogate() == true) name.dropLast(1) else name).trim()
    }
}

/** How a change to a group went. */
sealed interface GroupOutcome {
    data class Done(val group: ChatRow) : GroupOutcome

    /** Its bots were changed elsewhere meanwhile, so these were not. The list has them as they are now. */
    data object BotsChanged : GroupOutcome

    /** It was deleted, or has too few bots left to be opened. It left the list. */
    data object Gone : GroupOutcome

    data class Failed(val error: Nadi2Error) : GroupOutcome
}

/** Why an open group is no longer in the list. */
enum class GroupEnd { DELETED, TOO_FEW_BOTS }

/**
 * Why [group] is not in this list; null while it is, and while its space is not, which says nothing
 * of the group. The server leaves out a group with fewer than two bots, as after one was archived.
 */
fun ChatList.endOf(group: ChatRow): GroupEnd? {
    val space = spaces.firstOrNull { it.spaceId == group.spaceId } ?: return null
    if (space.rows.any { it.kind == ChatRow.Kind.GROUP && it.id == group.id }) return null
    val left = space.rows.count { it.kind == ChatRow.Kind.BOT && it.id in group.memberIds }
    return if (left < GroupLimits.MIN_BOTS) GroupEnd.TOO_FEW_BOTS else GroupEnd.DELETED
}

/** The App API's routes for group chats, in one space. */
internal class GroupsApi(private val transport: AppApiTransport) {
    suspend fun create(name: String, botIds: List<String>): Nadi2Result<ChatRow> =
        transport.send("POST", "/groups", emptyList(), GroupsCreateRequest(name, botIds), GroupsCreateRequest.serializer(), GroupsItem.serializer()).map { it.toChatRow() }

    suspend fun get(groupId: String): Nadi2Result<ChatRow> = transport.get(path(groupId), emptyList(), GroupsItem.serializer()).map { it.toChatRow() }

    /** Changes what [change] names and leaves the rest. */
    suspend fun update(groupId: String, change: GroupsUpdateRequest): Nadi2Result<ChatRow> =
        transport.send("POST", path(groupId), emptyList(), change, GroupsUpdateRequest.serializer(), GroupsItem.serializer()).map { it.toChatRow() }

    /** Deletes it for everyone. One that is gone already counts as deleted. */
    suspend fun remove(groupId: String): Nadi2Result<Unit> = Nadi2AppApi(transport).groupsRemove(groupId).map { }
        .let { if (it is Nadi2Result.Failure && it.error.isNotFound) Nadi2Result.Success(Unit) else it }

    private fun path(groupId: String) = "/groups/${groupId.encodeURLPathPart()}"
}

internal val Nadi2Error.isNotFound: Boolean get() = (this as? Nadi2Error.Http)?.status == 404
