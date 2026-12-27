package com.nadi2.client.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.HelperStatus
import com.nadi2.client.data.thread.LiveHelper
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.LocalChatChoices
import com.nadi2.client.ui.MarkdownContent
import com.nadi2.client.ui.ToolSteps
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.LocalMessageActions
import com.nadi2.client.ui.components.LocalMessageHover
import com.nadi2.client.ui.components.LocalMessageTime
import com.nadi2.client.ui.components.LocalOnQuote
import com.nadi2.client.ui.components.MessageActions
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_helper_close
import com.nadi2.client.ui.resources.card_helper_completed
import com.nadi2.client.ui.resources.card_helper_failed
import com.nadi2.client.ui.resources.card_helper_files
import com.nadi2.client.ui.resources.card_helper_hide
import com.nadi2.client.ui.resources.card_helper_open
import com.nadi2.client.ui.resources.card_helper_reply
import com.nadi2.client.ui.resources.card_helper_running
import com.nadi2.client.ui.resources.card_helper_stop
import com.nadi2.client.ui.resources.card_helper_stopped
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors
import org.jetbrains.compose.resources.stringResource

/** Whose work is open beside a chat: the helper [agentId] of the message [messageId]. */
data class OpenHelper(val messageId: String, val agentId: String)

/** What can be done from a helper's work. Null for what the chat does not offer. */
class HelperActions(
    val onReply: (() -> Unit)? = null,
    val onStop: (() -> Unit)? = null,
    /** Shows the message that has the files the helper made. */
    val onShowFiles: ((messageId: String) -> Unit)? = null,
)

/**
 * A helper the bot sent off: its name, what it was asked and how it stands. A press opens its work
 * beside the chat, or, in a side chat, which has no room beside it, under the card.
 */
@Composable
internal fun HelperCard(helper: MessagePart.Helper, messageId: String, modifier: Modifier = Modifier) {
    val host = LocalRichCardHost.current
    // The server knows a helper that is part of a reply only once its card is saved. Stop in the message box ends it with the reply.
    val live = LiveHelper.isLive(messageId)
    val stop = host.onStopHelper.takeUnless { live }
    var stopping by remember(helper.status) { mutableStateOf(false) }
    var open by rememberSaveable(helper.agentId) { mutableStateOf(false) }
    val beside = host.onOpenHelper
    val detail = listOf(helper.task, helper.body).filter { it.isNotBlank() }.distinct().joinToString("\n")
    val canStop = helper.status == HelperStatus.RUNNING && stop != null
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        InfoCard(
            Nadi2Icons.Bot, helper.name, detail.takeUnless { open },
            detailLines = 3,
            onClick = { if (beside != null) beside(OpenHelper(messageId, helper.agentId)) else open = !open },
            clickLabel = stringResource(if (open) Res.string.card_helper_hide else Res.string.card_helper_open),
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                HelperState(helper.status)
                if (canStop && !open) {
                    Nadi2Button(
                        stringResource(Res.string.card_helper_stop), { stopping = true; stop!!(messageId) },
                        variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = !stopping,
                    )
                }
            }
        }
        if (open) {
            HelperWork(
                helper, messageId,
                HelperActions(host.onReply?.takeUnless { live }?.let { { it(messageId) } }, if (canStop) ({ stop!!(messageId) }) else null, host.onShowInChat),
                Modifier.padding(start = Nadi2Spacing.md),
            )
        }
    }
}

@Composable
private fun HelperState(status: HelperStatus) {
    val colors = Nadi2Theme.colors
    when (status) {
        HelperStatus.RUNNING -> StatusLine(stringResource(Res.string.card_helper_running), colors.mutedForeground, spinning = true)
        HelperStatus.COMPLETED -> StatusLine(stringResource(Res.string.card_helper_completed), colors.success, Nadi2Icons.CircleCheck)
        HelperStatus.FAILED -> StatusLine(stringResource(Res.string.card_helper_failed), colors.destructive, Nadi2Icons.CircleAlert)
        HelperStatus.STOPPED -> StatusLine(stringResource(Res.string.card_helper_stopped), colors.mutedForeground)
    }
}

/** What a helper was asked, the tools it used and what it says, as the messages of a chat. */
@Composable
private fun HelperWork(helper: MessagePart.Helper, messageId: String, actions: HelperActions, modifier: Modifier = Modifier) {
    var stopping by remember(helper.status) { mutableStateOf(false) }
    // The chat's own menu acts on the message the helper stands in, not on these.
    CompositionLocalProvider(LocalOnQuote provides null, LocalMessageActions provides MessageActions(), LocalMessageTime provides null, LocalMessageHover provides null) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap)) {
            // The bot wrote the task, so it has the neutral grey and not the person's colour.
            if (helper.task.isNotBlank()) UserBubble(helper.task, userBubbleColors(Nadi2Theme.colors, null, group = true), copyText = helper.task)
            if (LocalChatChoices.current.toolActivity) ToolSteps(helper.steps, null, running = false, messageId = "helper-$messageId-${helper.agentId}", runId = null)
            if (helper.body.isNotBlank()) BotBubble(copyText = helper.body) { MarkdownContent(helper.body) }
            val files = helper.filesMessageId
            if (actions.onReply != null || actions.onStop != null || (files != null && actions.onShowFiles != null)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    actions.onReply?.let { CardButton(stringResource(Res.string.card_helper_reply), ButtonVariant.OUTLINE, enabled = true, onClick = it) }
                    actions.onStop?.let { stop -> CardButton(stringResource(Res.string.card_helper_stop), ButtonVariant.OUTLINE, enabled = !stopping) { stopping = true; stop() } }
                    if (files != null) actions.onShowFiles?.let { show -> CardButton(stringResource(Res.string.card_helper_files), ButtonVariant.GHOST, enabled = true) { show(files) } }
                }
            }
        }
    }
}

/** A helper's work at the right of the chat on a computer, or over it on a phone. */
@Composable
internal fun HelperPane(helper: MessagePart.Helper, messageId: String, actions: HelperActions, wide: Boolean, onClose: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxSize().background(colors.background)) {
        val name = @Composable { modifier: Modifier ->
            Text(helper.name, modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (wide) {
            PaneHeader(actions = { Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.card_helper_close), onClose, tint = colors.mutedForeground, square = true) }) {
                name(Modifier.widthIn(max = 200.dp))
                HelperState(helper.status)
            }
        } else {
            TopBar(
                hairline = true,
                leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onClose, iconSize = 26.dp) },
                center = {
                    Column(Modifier.padding(horizontal = 52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        name(Modifier)
                        HelperState(helper.status)
                    }
                },
            )
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Nadi2Spacing.lg).navigationBarsPadding()) {
            HelperWork(helper, messageId, actions)
        }
    }
}
