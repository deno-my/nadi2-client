package com.nadi2.client.ui.phone

import com.nadi2.client.data.phone.HomeShelf
import com.nadi2.client.data.phone.SharedFolder
import com.nadi2.client.data.phone.ShelfBot
import com.nadi2.client.ui.BotFace

/**
 * Keeps the [HomeShelf] and the bots' pictures in the folder shared with the widgets and the share
 * sheet, and tells the widgets when it changed. Call it from one thread.
 *
 * @param png draws a bot as the chat list does.
 * @param reload asks the system to draw the widgets again.
 */
class BotShelf(private val folder: SharedFolder, private val png: suspend (BotFace) -> ByteArray?, private val reload: () -> Unit) {
    /** Goes up as the shelf is emptied, so that one still being filled for who just signed out is not written. */
    private var turn = 0
    private var shown: HomeShelf? = null

    /** Shows [shelf] in place of what was there, with each bot's picture as [faceOf] has it. */
    suspend fun show(shelf: HomeShelf, faceOf: suspend (botId: String) -> BotFace?) {
        val turn = turn
        val there = folder.names(PICTURES).toMutableSet()
        val bots = mutableListOf<ShelfBot>()
        for (bot in shelf.bots) {
            val face = faceOf(bot.id)
            val name = face?.let(::pictureName)
            if (name != null && name !in there) {
                val drawn = png(face)
                if (turn != this.turn) return
                if (drawn != null && folder.write("$PICTURES/$name", drawn)) there += name
            }
            bots += bot.copy(picture = name?.takeIf { it in there })
        }
        if (turn != this.turn) return
        val filled = shelf.copy(bots = bots)
        if (filled == shown || !folder.write(FILE, filled.encoded())) return
        shown = filled
        val used = bots.mapNotNullTo(mutableSetOf()) { it.picture }
        for (old in there - used) folder.delete("$PICTURES/$old")
        reload()
    }

    /** Nobody is signed in: nothing of theirs stays on the Home Screen, nor what an older version of the app left there. */
    fun clear() {
        turn++
        shown = null
        for (path in listOf(FILE, PICTURES) + LEFT_BEHIND) folder.delete(path)
        reload()
    }

    /** Another look is another file, so a widget never shows an old picture. So is another way to draw them ([DRAWN]). */
    private fun pictureName(face: BotFace): String {
        val look = "$DRAWN|${face.color}|${face.logo}|${face.photo != null}".hashCode().toUInt().toString(16)
        return face.id.filter { it.isLetterOrDigit() || it == '-' || it == '_' } + "-$look.png"
    }

    companion object {
        const val FILE = "home-bots.json"
        const val PICTURES = "home-bot-avatars"

        /** Raise it when bots are drawn in another way, or widgets keep the pictures of before. */
        private const val DRAWN = 2

        /** The pages the app before this one kept for its widget, each with a key to read it. */
        private val LEFT_BEHIND = listOf("page-widgets.json")
    }
}
