package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.ui.ChatFeature
import com.nadi2.client.ui.ChatPlace
import com.nadi2.client.ui.FullSizePage
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.page_reply_action
import com.nadi2.client.ui.resources.page_reply_body
import com.nadi2.client.ui.resources.page_reply_body_chart
import com.nadi2.client.ui.resources.page_reply_create
import com.nadi2.client.ui.resources.page_reply_failed
import com.nadi2.client.ui.resources.page_reply_title
import org.jetbrains.compose.resources.stringResource

/** A reply that may become a page of its own. Only the person can open that until they share it. */
@Stable
internal class ReplyPageAsk(val spaceId: String?, val botId: String?, val groupId: String?, val messageId: String, val hasChart: Boolean) {
    var busy: Boolean by mutableStateOf(false)
    var failed: Boolean by mutableStateOf(false)
}

/** [message] when it has words or charts of a bot's to make a page of. */
internal fun replyPageOf(message: ChatMessage, spaceId: String?, botId: String?, groupId: String?): ReplyPageAsk? {
    val chart = message.parts.any { it is MessagePart.Chart }
    if (message.role != MessageRole.BOT || !chart && message.parts.none { it is MessagePart.Text && it.text.isNotBlank() }) return null
    return ReplyPageAsk(spaceId, botId, groupId, message.id, chart)
}

/** "Share as page" in the menu of a bot's reply. */
internal class ReplyPageFeature(private val pages: PageHost) : ChatFeature {
    @Composable
    override fun messageActions(chat: ChatPlace, message: ChatMessage): List<PlaceAction> {
        val ask = replyPageOf(message, chat.row.spaceId, chat.store.target.botId, chat.store.target.groupId) ?: return emptyList()
        return listOf(PlaceAction(stringResource(Res.string.page_reply_action), Nadi2Icons.FileUp) { pages.replyAsk = ask })
    }
}

/** What pages put over the whole window. */
@Composable
internal fun PageLayers(pages: PageHost) {
    pages.guest?.let { if (it.fullSize) FullSizePage(it, closes = false) }
    val desk = pages.desk ?: return
    val ask = pages.replyAsk ?: return
    val leave = { if (!ask.busy) pages.replyAsk = null }
    Nadi2Dialog(leave) {
        ConfirmContent(
            stringResource(Res.string.page_reply_title), stringResource(if (ask.hasChart) Res.string.page_reply_body_chart else Res.string.page_reply_body),
            stringResource(Res.string.page_reply_create), onConfirm = { desk.createPage(ask, pages) }, onDismiss = leave, busy = ask.busy,
            error = if (ask.failed) stringResource(Res.string.page_reply_failed) else null,
        )
    }
}
