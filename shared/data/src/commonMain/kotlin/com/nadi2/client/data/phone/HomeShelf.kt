package com.nadi2.client.data.phone

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.offline.SecretMask
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What a bot is doing, as the chat list, a widget, a Live Activity and the share sheet all say it.
 * The one that matters most to the person comes first, and is said when several are true.
 */
@Serializable
enum class BotDoing {
    @SerialName("needsYou")
    NEEDS_YOU,

    @SerialName("working")
    WORKING,

    @SerialName("unread")
    UNREAD,

    @SerialName("quiet")
    QUIET,
}

val ChatRow.doing: BotDoing
    get() = when {
        waiting -> BotDoing.NEEDS_YOU
        working -> BotDoing.WORKING
        unread -> BotDoing.UNREAD
        else -> BotDoing.QUIET
    }

/** One bot as the widgets and the share sheet show it. Times are in seconds since 1970. */
@Serializable
data class ShelfBot(
    val id: String,
    val spaceId: String,
    val spaceName: String,
    val name: String,
    /** The last message, one line, without its secrets. */
    val line: String,
    val doing: BotDoing,
    /** The person put the chat away until then. A widget brings it back by itself, also while the app is closed. */
    val snoozedUntil: Long? = null,
    val updatedAt: Long? = null,
    /** The file of its picture in the shelf's folder; null when it could not be drawn. */
    val picture: String? = null,
)

/**
 * What the app leaves for its widgets and its share sheet, which run while the app is closed and
 * cannot ask the server. It holds nothing but what they show, and is emptied at sign-out.
 */
@Serializable
data class HomeShelf(
    /** The language chosen in the app, which the extensions follow. */
    val language: String,
    val bots: List<ShelfBot>,
) {
    /** The file the extensions read. */
    fun encoded(): ByteArray = Nadi2Json.encodeToString(serializer(), this).encodeToByteArray()

    companion object {
        /**
         * The bots of every space in the order a widget shows them by itself: those that wait for the
         * person, then the pinned ones, then by what they are doing and what is newest.
         */
        fun of(list: ChatList, language: String): HomeShelf = HomeShelf(
            language,
            list.spaces.flatMap { space -> space.rows.filter { it.kind == ChatRow.Kind.BOT }.map { space to it } }
                .sortedWith(
                    compareByDescending<Pair<*, ChatRow>> { (_, row) -> row.waiting }
                        .thenByDescending { (_, row) -> row.pinned }
                        .thenBy { (_, row) -> row.doing }
                        .thenByDescending { (_, row) -> row.updatedAt?.epochSeconds ?: 0 },
                )
                .take(MAX_BOTS)
                .map { (space, row) ->
                    ShelfBot(
                        id = row.id,
                        spaceId = row.spaceId ?: space.spaceId,
                        spaceName = space.title,
                        name = row.name,
                        line = SecretMask.preview(row.preview).take(MAX_LINE),
                        doing = row.doing,
                        snoozedUntil = row.snoozedUntil?.epochSeconds,
                        updatedAt = row.updatedAt?.epochSeconds,
                    )
                },
        )

        /** More than anyone looks through, and small enough for a widget's memory. */
        private const val MAX_BOTS = 200
        private const val MAX_LINE = 120
    }
}
