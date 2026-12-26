package com.nadi2.client.data.bots

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** What someone may do with a bot. */
enum class BotRole(val wire: String) {
    USE("user"),
    EDIT("editor"),
    ;

    companion object {
        /** A role this version does not know may do no more than use the bot. */
        fun of(wire: String): BotRole = if (wire == EDIT.wire) EDIT else USE
    }
}

/** Someone who can use a bot, or could be given it. */
@Serializable
data class BotPerson(
    val userId: String,
    val name: String = "",
    val email: String = "",
    val image: String? = null,
    /** `editor` or `user`; empty for someone who has not been given the bot. */
    val role: String = "",
) {
    val label: String get() = name.trim().ifEmpty { email }
}

/** Why a bot cannot be kept to a few people. */
enum class RestrictReason { TEAM_COMPUTER, IN_GROUP_CHAT, OTHER }

/** Who can use or edit a bot, as `GET /bots/{botId}/access` says it. */
@Serializable
data class BotAccess(
    val botId: String = "",
    /** `space` for everyone in it, `selected` for [members] alone. */
    val access: String = SPACE,
    /** What everyone in the space may do while [access] is `space`. */
    val spaceRole: String = BotRole.USE.wire,
    val members: List<BotPerson> = emptyList(),
    /** Who has the bot whatever is chosen: its owner and the space's. */
    val owners: List<BotPerson> = emptyList(),
    /** Everyone in the space, to choose from. */
    val spaceMembers: List<BotPerson> = emptyList(),
    val canRestrictReason: String? = null,
    /** When it last changed, so that a save does not undo another's. */
    val updatedAt: String? = null,
) {
    val selected: Boolean get() = access == SELECTED

    val cannotRestrict: RestrictReason?
        get() = when (canRestrictReason) {
            null -> null
            "team_computer" -> RestrictReason.TEAM_COMPUTER
            "in_group_chat" -> RestrictReason.IN_GROUP_CHAT
            else -> RestrictReason.OTHER
        }

    /** How many people have the bot while it is kept to a few. */
    val people: Int get() = (owners + members).distinctBy { it.userId }.size

    companion object {
        const val SPACE = "space"
        const val SELECTED = "selected"
    }
}

/** [BotAccess] while it is being changed. Nothing is saved until the person says so. */
data class BotAccessChange(val saved: BotAccess, val selected: Boolean = saved.selected, val spaceRole: BotRole = BotRole.of(saved.spaceRole), val roles: Map<String, BotRole> = saved.members.associate { it.userId to BotRole.of(it.role) }) {
    private val ownerIds = saved.owners.mapTo(HashSet()) { it.userId }

    /** The chosen people with what they may do, in the order the server lists them, then as they were added. */
    val members: List<Pair<BotPerson, BotRole>>
        get() {
            val known = (saved.members + saved.spaceMembers).associateBy { it.userId }
            return roles.mapNotNull { (id, role) -> known[id]?.takeIf { id !in ownerIds }?.let { it to role } }
        }

    /** Who is in the space and has not been given the bot. */
    val addable: List<BotPerson> get() = saved.spaceMembers.filter { it.userId !in ownerIds && it.userId !in roles }

    fun with(userId: String, role: BotRole) = copy(roles = roles + (userId to role))

    fun without(userId: String) = copy(roles = roles - userId)

    val changed: Boolean
        get() {
            val before = BotAccessChange(saved)
            return selected != before.selected || if (selected) roles != before.roles else spaceRole != before.spaceRole
        }

    internal fun toSave(): JsonObject = buildJsonObject {
        put("access", if (selected) BotAccess.SELECTED else BotAccess.SPACE)
        if (selected) putJsonArray("members") {
            for ((person, role) in members) addJsonObject {
                put("userId", person.userId)
                put("role", role.wire)
            }
        } else put("spaceRole", spaceRole.wire)
        saved.updatedAt?.let { put("expectedUpdatedAt", it) }
    }
}

/** Who can use the bots of one space, on a server with [com.nadi2.client.data.ServerRoute.BOT_ACCESS]. */
class BotAccessApi(private val transport: AppApiTransport) {
    suspend fun read(botId: String): Nadi2Result<BotAccess> = transport.get(path(botId), emptyList(), BotAccess.serializer())

    /** Fails with status 409 when someone else has changed it since it was read. */
    suspend fun save(botId: String, change: BotAccessChange): Nadi2Result<BotAccess> =
        transport.send("POST", path(botId), emptyList(), change.toSave(), JsonObject.serializer(), BotAccess.serializer())

    private fun path(botId: String) = "/bots/${botId.encodeURLPathPart()}/access"
}
