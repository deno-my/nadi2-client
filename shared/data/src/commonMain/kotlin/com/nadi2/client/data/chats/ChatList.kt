package com.nadi2.client.data.chats

import com.nadi2.client.api.app.SpacesListResponse
import com.nadi2.client.data.bots.BotSettings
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
    /** A bot is busy with a reply here or about to start one. False for a group of a server that does not say. */
    val working: Boolean = false,
    /** The space the chat is in; a change to the chat names it. Null is the space the session opened. */
    val spaceId: String? = null,
    /** The person put this chat away until then. Once it has passed, the chat is back in the list. */
    val snoozedUntil: Instant? = null,
    /** The section of its space the person put the chat in; null when in none. */
    val sectionId: String? = null,
    /** A bot waits for the person here: it asked something, or for a computer to be taken over. */
    val waiting: Boolean = false,
    /** Each person has a chat of their own with this bot, which nobody else reads. */
    val privateChat: Boolean = false,
    /** Only some people of its space can use this bot, so it cannot be in a group. */
    val restricted: Boolean = false,
    /** For bots: what it does, in a few words; empty when nobody wrote it. */
    val about: String = "",
    /** For groups: the person may delete it, and clear its messages. */
    val canDelete: Boolean = false,
) {
    enum class Kind { BOT, GROUP }

    fun isSnoozed(now: Instant): Boolean = snoozedUntil != null && snoozedUntil > now
}

/** A name the person keeps some of a space's chats under. */
data class ChatSection(val id: String, val name: String)

/** The organization a space is in, named only while the unified inbox shows those of several. */
data class SpaceOrganization(val id: String, val name: String)

/** One space: its chats, and its sections in the person's order. */
data class ChatSpace(
    val spaceId: String,
    val title: String,
    /** The space the session opened. */
    val isCurrent: Boolean,
    val rows: List<ChatRow>,
    val sections: List<ChatSection> = emptyList(),
    /** The account's first space. */
    val isDefault: Boolean = false,
    val organization: SpaceOrganization? = null,
    /** People from outside the organization are in it. */
    val hasGuests: Boolean = false,
    /** Others are in it; null when the server does not say. */
    val shared: Boolean? = null,
    /** The person may rename it, or delete it. */
    val canRename: Boolean = false,
    val canDelete: Boolean = false,
    /** How many bots it has, archived ones too. */
    val botCount: Int = 0,
) {
    /** How many chats have something new. A snoozed chat counts once it is back. */
    fun unread(now: Instant): Int = rows.count { it.unread && !it.isSnoozed(now) }
}

/** Every space of the account and its chats. */
data class ChatList(val spaces: List<ChatSpace>) {
    val isEmpty: Boolean get() = spaces.all { it.rows.isEmpty() }

    /**
     * What each space is called among those of other organizations, by its id: "Acme / Design", or
     * just the organization where the two share a name. Two organizations with one name get a number.
     * Empty unless the unified inbox is on and there are several.
     */
    val origins: Map<String, String> by lazy {
        val organizations = spaces.mapNotNull { it.organization }.associate { it.id to it.name }
        if (organizations.size < 2) return@lazy emptyMap()
        val taken = organizations.values.toMutableSet()
        val next = HashMap<String, Int>()
        val labels = organizations.mapValues { (_, name) ->
            if (organizations.values.count { it == name } < 2) return@mapValues name
            var n = next[name] ?: 1
            while ("$name ($n)" in taken) n++
            next[name] = n + 1
            "$name ($n)"
        }
        spaces.associate { space ->
            val label = labels[space.organization?.id]
            space.spaceId to if (label != null && space.organization?.name != space.title) "$label / ${space.title}" else label ?: space.title
        }
    }

    /** How many chats of all spaces have something new. */
    fun unread(now: Instant): Int = spaces.sumOf { it.unread(now) }

    fun row(kind: ChatRow.Kind, id: String): ChatRow? = spaces.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.kind == kind && it.id == id } }

    /** This list with one chat changed, in its new place, or without it when [change] answers null. */
    internal fun withRow(kind: ChatRow.Kind, id: String, change: (ChatRow) -> ChatRow?): ChatList = copy(
        spaces = spaces.map { s ->
            s.copy(rows = s.rows.mapNotNull { if (it.kind == kind && it.id == id) change(it) else it }.sortedWith(ROW_ORDER))
        },
    )

    /** This list with [row] in its space, in place of the chat it was. */
    internal fun with(row: ChatRow): ChatList = copy(
        spaces = spaces.map { s ->
            if (s.spaceId != row.spaceId) s else s.copy(rows = (s.rows.filterNot { it.kind == row.kind && it.id == row.id } + row).sortedWith(ROW_ORDER))
        },
    )

    companion object {
        val EMPTY = ChatList(emptyList())

        /**
         * Builds the list from `GET /spaces`, the current space first in an organization. In
         * each space, bots and groups are mixed, pinned chats first, then the most recent. Bots
         * another bot created (those with a `parentBotId`) are listed like any other bot, as on the web.
         */
        fun from(response: SpacesListResponse): ChatList {
            val currentId = response.current.id
            // Those of several organizations keep their places, whichever organization is in use.
            val spaces = if (response.spaces.any { it.inboxOrganization != null }) response.spaces else response.spaces.sortedBy { if (it.id == currentId) 0 else 1 }
            return ChatList(spaces.map { space ->
                val bots = space.bots.map { bot ->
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
                        sectionId = bot.sectionId,
                        waiting = bot.status in WAITING_STATUSES,
                        privateChat = bot.conversationMode == BotSettings.PRIVATE,
                        restricted = bot.access == SELECTED_PEOPLE,
                        about = bot.title.oneLine(),
                    )
                }
                ChatSpace(
                    spaceId = space.id,
                    title = space.name,
                    isCurrent = space.id == currentId,
                    rows = (bots + space.groups.map { it.toChatRow().copy(spaceId = space.id) }).sortedWith(ROW_ORDER),
                    sections = space.botSections.sortedBy { it.position }.map { ChatSection(it.id, it.name) },
                    isDefault = space.isDefault,
                    organization = space.inboxOrganization?.let { SpaceOrganization(it.id, it.name) },
                    hasGuests = space.hasGuests == true,
                    shared = space.shared,
                    canRename = space.canRename == true,
                    canDelete = space.canDelete == true,
                    botCount = space.botCount?.toInt() ?: bots.size,
                )
            })
        }

        /**
         * The run states that count as working: waiting in line, starting and running. A bot that
         * waits for the person (`waiting_input`, `waiting_takeover`) is not.
         */
        private val WORKING_STATUSES = setOf("queued", "leased", "running")
        private val WAITING_STATUSES = setOf("waiting_input", "waiting_takeover")

        /** The access of a bot that only some people can use. */
        internal const val SELECTED_PEOPLE = "selected"

        /** A group as the list shows it. Its own status says what goes on in it: a member's is about all of that bot's chats. */
        internal fun SpacesListResponse.SpacesItem.GroupsItem.toChatRow() = ChatRow(
            id = id,
            kind = ChatRow.Kind.GROUP,
            name = name,
            preview = preview.oneLine(),
            updatedAt = parseInstant(updatedAt),
            color = null,
            memberColors = members.map { it.color },
            memberIds = members.map { it.botId },
            memberNames = members.map { it.name },
            pinned = pinned,
            unread = unread,
            working = threadStatus in WORKING_STATUSES,
            spaceId = spaceId,
            snoozedUntil = snoozedUntil?.let(::parseInstant),
            sectionId = sectionId,
            waiting = threadStatus in WAITING_STATUSES,
            canDelete = canDelete == true,
        )

        private val ROW_ORDER = compareByDescending<ChatRow> { it.pinned }
            .thenByDescending { it.updatedAt ?: Instant.DISTANT_PAST }
            .thenBy { it.name.lowercase() }

        private fun parseInstant(value: String): Instant? = runCatching { Instant.parse(value) }.getOrNull()

        internal fun String.oneLine(): String = lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
    }
}
