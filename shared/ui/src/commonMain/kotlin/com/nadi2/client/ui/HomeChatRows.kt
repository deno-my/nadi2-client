package com.nadi2.client.ui

import androidx.compose.foundation.layout.only
import com.nadi2.client.core.map
import com.nadi2.client.data.bots.ArchivedBot
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.TemplateBot
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.thread.ChatMember
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** The list's row for a bot's chat, if the list has it yet. */
internal fun ChatList.botRow(botId: String): ChatRow? = row(ChatRow.Kind.BOT, botId)

internal fun ChatList.foundRow(found: SearchTarget): ChatRow? = found.groupId?.let { row(ChatRow.Kind.GROUP, it) } ?: botRow(found.botId).takeIf { found.groupId == null }

/** Whether this is the chat [alert] is about. */
internal fun ChatRow.isOf(alert: ChatAlert): Boolean = !alert.elsewhere && if (alert.groupId != null) kind == ChatRow.Kind.GROUP && id == alert.groupId else kind == ChatRow.Kind.BOT && id == alert.botId

/** How the bots of a space look, for a chat that another of them works in. */
internal fun ChatList.botsOf(spaceId: String?): List<ChatMember> = spaces.firstOrNull { it.spaceId == spaceId }?.rows.orEmpty()
    .filter { it.kind == ChatRow.Kind.BOT }.map { ChatMember(it.id, it.name, it.color.orEmpty(), it.logoAvatar) }

/** An archived bot as a chat row, for its read-only chat. */
internal fun ArchivedBot.toChatRow() = ChatRow(
    id = id,
    kind = ChatRow.Kind.BOT,
    name = name,
    preview = preview,
    updatedAt = null,
    color = color,
    memberColors = emptyList(),
    pinned = false,
    unread = false,
    spaceId = spaceId,
    logoAvatar = logoAvatar,
)

/** A chat row for a bot a template just made, which the list may not have yet. */
internal fun TemplateBot.toChatRow() = ChatRow(
    id = id,
    kind = ChatRow.Kind.BOT,
    name = name,
    preview = "",
    updatedAt = null,
    color = color,
    memberColors = emptyList(),
    pinned = false,
    unread = false,
    spaceId = spaceId,
    logoAvatar = logoAvatar,
)

/** A chat row for a bot the list may not have yet, such as one just created. */
internal fun BotProfile.toChatRow() = ChatRow(
    id = id,
    kind = ChatRow.Kind.BOT,
    name = name,
    preview = "",
    updatedAt = null,
    color = color,
    memberColors = emptyList(),
    pinned = false,
    unread = false,
    logoAvatar = logoAvatar,
)
