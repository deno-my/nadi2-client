package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.role
import com.nadi2.client.data.settings.ChatChoices
import com.nadi2.client.data.thread.BotAtWork
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.LiveCalls
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ToolStep
import com.nadi2.client.data.thread.copyText
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.WorkingRow
import com.nadi2.client.ui.components.workingRowHeight
import com.nadi2.client.ui.components.workingWords
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_bot_fallback_name
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

/** The lines of the [bots] at work: in a group each with the bot's name, which the chat's own does not say. */
@Composable
internal fun WorkingRows(bots: List<BotAtWork>, header: ChatHeader, members: Map<String, ChatMember>) {
    Column(verticalArrangement = Arrangement.spacedBy(WorkingGap)) {
        for (bot in bots) key(bot.runs.first().let { it.botId ?: it.runId }) {
            val runs = if (header.group) bot.runs.take(1) else bot.runs
            val name = if (header.group) runs.first().botId?.let { members[it] }?.name?.ifBlank { null } ?: stringResource(Res.string.chat_bot_fallback_name) else null
            WorkingRow(workingBots(runs, header, members), workingWords(bot.line), Modifier.heightIn(min = workingRowHeight()), name)
        }
    }
}

/** The bots of [runs], for the one working row they share: one each, also where a helper runs under the same bot. */
private fun workingBots(runs: List<LiveRun>, header: ChatHeader, members: Map<String, ChatMember>): List<AvatarMember> = runs.map { run ->
    val member = run.botId?.let { members[it] }
    // In a bot's own chat the header knows its look; a group's bots are its members.
    AvatarMember(
        run.botId ?: run.runId,
        member?.color ?: header.botColor,
    )
}

/** The reply without what is turned off in Settings. The bot still shows as working. */
internal fun LiveRun.shown(choices: ChatChoices): LiveRun =
    copy(text = if (choices.streamReplies) text else "", calls = if (choices.toolActivity) calls else LiveCalls())

/** Whether the reply has something to show over the working row yet. */
internal val LiveRun.isWritten: Boolean get() = text.isNotBlank() || steps.isNotEmpty()

/** A reply being written: its steps, and the reply so far. The bot at work is in the [WorkingRow] under it. */
@Composable
internal fun LiveReply(run: LiveRun, header: ChatHeader, members: Map<String, ChatMember>, steps: List<ToolStep> = run.steps, showAuthor: Boolean = true) {
    BotColumn(header.group, showAuthor, run.botId?.let { members[it] }, run.botId.orEmpty(), authorName = null) { indent ->
        BotSteps(steps, durationMillis = null, running = true, messageId = null, runId = run.runId, indent)
        if (run.text.isNotBlank()) Box(indent) { BotBubble(copyText = run.text) { MarkdownContent(run.text) } }
    }
}

/** Whether [live] is the first of its bot's replies in a row, which has the bot's name over it in a group. */
internal fun startsRun(rows: List<ChatRowItem>, live: ChatRowItem.Live): Boolean = when (val before = rows.getOrNull(rows.indexOf(live) - 1)) {
    is ChatRowItem.Live -> before.run.botId != live.run.botId
    is ChatRowItem.Item -> (before.item as? ChatItem.Message)?.message?.let { it.role != MessageRole.BOT || it.botId != live.run.botId } != false
    else -> true
}
