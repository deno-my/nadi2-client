package com.nadi2.client.data.chats

import com.nadi2.client.api.app.SpacesListResponse
import com.nadi2.client.data.bots.isLogoAvatarSet
import kotlin.time.Instant

/** One row of the chat list: a bot's chat or a group chat. */
data class ChatRow(
    val id: String,
    val kind: Kind,
    val name: String,
    /** The last message, one line. */
    val preview: String,
    val updatedAt: Instant?,
    /** The bot's stored avatar value: a colour, `#RRGGBB::shape_N`, or a photo; null for groups. */
    val color: String?,
    /** For groups: the members' colours, for the avatar. */
    val memberColors: List<String>,
    /** For groups: the members' bot ids, in the order of [memberColors]; they pick each member's drawn body. */
    val memberIds: List<String> = emptyList(),
    /** For groups: the members' names, in the order of [memberColors]. */
    val memberNames: List<String> = emptyList(),
    val pinned: Boolean,
    val unread: Boolean,
    /** The bot is busy with a reply or about to start one. Always false for groups, which have no status. */
    val working: Boolean = false,
    /** The space the chat is in; a change to the chat names it. Null is the space the session opened. */
    val spaceId: String? = null,
    /** The person put this bot's chat away until then. Once it has passed, the chat is back in the list. */
    val snoozedUntil: Instant? = null,
    /** The bot is in the logo avatar set (see [isLogoAvatarSet]). */
    val logoAvatar: Boolean = false,
    /** For groups: the same for each member, in the order of [memberColors]. */
    val memberLogos: List<Boolean> = emptyList(),
) {
    enum class Kind { BOT, GROUP }

    fun isSnoozed(now: Instant): Boolean = snoozedUntil != null && snoozedUntil > now
}

/** The chats of one space under its name. */
data class ChatSection(val spaceId: String, val title: String, val isCurrent: Boolean, val rows: List<ChatRow>)

/** A bot in the menu's "Bots" list. */
data class BotEntry(val id: String, val name: String, val color: String?, val logoAvatar: Boolean = false)

/** Everything the chat list and its menu show. */
data class ChatList(val sections: List<ChatSection>, val bots: List<BotEntry>) {
    val isEmpty: Boolean get() = sections.all { it.rows.isEmpty() }

    /** This list with one chat changed, in its new place, or without it when [change] answers null. */
    internal fun withRow(kind: ChatRow.Kind, id: String, change: (ChatRow) -> ChatRow?): ChatList = copy(
        sections = sections.map { s ->
            s.copy(rows = s.rows.mapNotNull { if (it.kind == kind && it.id == id) change(it) else it }.sortedWith(ROW_ORDER))
        },
    ).let { list ->
        if (kind == ChatRow.Kind.BOT && list.sections.none { s -> s.rows.any { it.kind == kind && it.id == id } }) list.copy(bots = bots.filterNot { it.id == id }) else list
    }

    companion object {
        val EMPTY = ChatList(emptyList(), emptyList())

        /**
         * Builds the list from `GET /spaces`: one section per space, the current space first. In
         * each space, bots and groups are mixed, pinned chats first, then the most recent. Helper
         * bots another bot started (those with a parent) are left out, as in the other apps.
         */
        fun from(response: SpacesListResponse): ChatList {
            val currentId = response.current.id
            val spaces = response.spaces.sortedBy { if (it.id == currentId) 0 else 1 }
            val sections = spaces.map { space ->
                val bots = space.bots.filter { it.parentBotId == null }.map { bot ->
                    ChatRow(
                        id = bot.id,
                        kind = ChatRow.Kind.BOT,
                        name = bot.name,
                        preview = bot.preview.oneLine(),
                        updatedAt = parseInstant(bot.updatedAt),
                        color = bot.color,
                        memberColors = emptyList(),
                        pinned = bot.pinned,
                        unread = bot.unread,
                        working = bot.status in WORKING_STATUSES,
                        spaceId = space.id,
                        snoozedUntil = bot.snoozedUntil?.let(::parseInstant),
                        logoAvatar = isLogoAvatarSet(bot.avatarSet),
                    )
                }
                val groups = space.groups.map { group ->
                    ChatRow(
                        id = group.id,
                        kind = ChatRow.Kind.GROUP,
                        name = group.name,
                        preview = group.preview.oneLine(),
                        updatedAt = parseInstant(group.updatedAt),
                        color = null,
                        memberColors = group.members.map { it.color },
                        memberIds = group.members.map { it.botId },
                        memberNames = group.members.map { it.name },
                        memberLogos = group.members.map { isLogoAvatarSet(it.avatarSet) },
                        pinned = group.pinned,
                        unread = group.unread,
                        spaceId = space.id,
                    )
                }
                ChatSection(
                    spaceId = space.id,
                    title = space.name,
                    isCurrent = space.id == currentId,
                    rows = (bots + groups).sortedWith(ROW_ORDER),
                )
            }
            val currentBots = spaces.firstOrNull { it.id == currentId }?.bots.orEmpty()
                .filter { it.parentBotId == null }
                .sortedBy { it.name.lowercase() }
                .map { BotEntry(it.id, it.name, it.color, isLogoAvatarSet(it.avatarSet)) }
            return ChatList(sections, currentBots)
        }

        /**
         * The run states that count as working: waiting in line, starting and running. A bot that
         * waits for the person (`waiting_input`, `waiting_takeover`) is not.
         */
        private val WORKING_STATUSES = setOf("queued", "leased", "running")

        private val ROW_ORDER = compareByDescending<ChatRow> { it.pinned }
            .thenByDescending { it.updatedAt ?: Instant.DISTANT_PAST }
            .thenBy { it.name.lowercase() }

        private fun parseInstant(value: String): Instant? = runCatching { Instant.parse(value) }.getOrNull()

        private fun String.oneLine(): String = lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
    }
}
