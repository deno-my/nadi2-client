package com.nadi2.client.data.watch

import com.nadi2.client.core.Sha256
import com.nadi2.client.data.chats.ChatRow

/** A chat's colours, each `#RRGGBB`. */
class WatchColors(
    /** The bot's own, for its first letter in place of a picture; null for a photo or a group. */
    val face: String?,
    /** The person's own bubbles, and the words on them. */
    val bubble: String,
    val bubbleText: String,
)

/** Draws chats for the Watch with the app's own code, so a bot looks the same on both. */
interface WatchLooks {
    fun colors(row: ChatRow): WatchColors

    /** The chat's picture for its row in the list; null when it cannot be drawn. */
    suspend fun row(row: ChatRow): ByteArray?

    /** A large one for the watch face, with nothing behind the bot. */
    suspend fun face(row: ChatRow): ByteArray?

    /** The bot at work, as [frames] pictures side by side; null for what does not move. */
    suspend fun moving(row: ChatRow, frames: Int): ByteArray?
}

/** Raise it when bots are drawn in another way, or Watches keep the pictures of before. */
private const val DRAWN = 1

/** Names how the chat looks: another look has another name. */
internal val ChatRow.look: String
    get() = Sha256.digest((listOf(DRAWN, id, color) + memberIds + memberColors).joinToString("\n").encodeToByteArray()).take(8).hex()

internal fun List<Byte>.hex() = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
