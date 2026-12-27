package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.nadi2.client.data.thread.BotTag
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.MenuQuery
import com.nadi2.client.data.thread.after
import com.nadi2.client.data.thread.mentionName
import com.nadi2.client.data.thread.picking

/** The bots picked with `@` in the message box's [text], which can change in any way: typed in, pasted over or dictated to. */
@Stable
internal class BotTags(private val text: TextFieldState) {
    /** The tags of the text as it was last [follow]ed. */
    private var kept by mutableStateOf("" to emptyList<BotTag>())

    /** The tags of the text as it is now. */
    val tags: List<BotTag>
        get() {
            val (before, tags) = kept
            return tags.after(before, text.text, text.selection.takeIf { it.collapsed }?.start)
        }

    /** Keeps up with the text, so that each edit is looked at by itself. */
    suspend fun follow() = snapshotFlow { text.text.toString() }.collect {
        val now = text.text.toString()
        if (kept.first != now) kept = now to tags
    }

    /** Puts the name of [bot] in place of what was [typed] of it. */
    fun pick(bot: ChatMember, typed: MenuQuery) {
        val before = text.text.toString()
        val tags = tags
        text.name(typed, bot.mentionName)
        val now = text.text.toString()
        kept = now to tags.picking(bot, typed.start, typed.end, before, now)
    }

    fun clear() {
        kept = "" to emptyList()
    }
}
