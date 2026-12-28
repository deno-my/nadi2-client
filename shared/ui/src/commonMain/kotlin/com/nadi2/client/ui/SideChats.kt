package com.nadi2.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.OutgoingText
import com.nadi2.client.data.thread.SideChat
import com.nadi2.client.data.thread.SideChatsStore
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.composer_side_chat
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** A side chat shown beside its bot's chat, with what it is still to be asked. */
internal data class OpenSideChat(val id: String, val question: OutgoingText? = null)

/** The side chats of one bot's chat, and the one that is [open]. */
@Stable
class SideChatHost(internal val store: SideChatsStore) {
    internal var open: OpenSideChat? by mutableStateOf(null)
        private set

    fun open(id: String) {
        if (open?.id != id) open = OpenSideChat(id)
    }

    fun close() {
        open = null
    }

    /** The question was handed to the side chat, which must not ask it again. */
    internal fun asked() {
        open = open?.copy(question = null)
    }

    /** Starts one at [messageId] and opens it with [question]. Answers why it did not start. */
    internal suspend fun start(messageId: String, question: OutgoingText): Nadi2Error? = when (val started = store.start(messageId)) {
        is Nadi2Result.Success -> {
            open = OpenSideChat(started.value, question.takeIf { it.text.isNotEmpty() })
            null
        }
        is Nadi2Result.Failure -> started.error
    }
}

/** How a chat drawn as a side chat is named, and its way out on a computer. */
class SidePane(val onClose: () -> Unit, /** The side chat it is. */ val id: String? = null)

/** Under the message side chats were started at: a line for each, which opens it. */
@Composable
internal fun SideChatLines(chats: List<SideChat>, end: Boolean, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    if (chats.isEmpty()) return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(modifier.fillMaxWidth().padding(top = 2.dp), horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        for (chat in chats) {
            Row(
                Modifier.widthIn(max = 420.dp).heightIn(min = if (desktop) 28.dp else 44.dp).clip(RoundedCornerShape(Nadi2Radius.control))
                    .clickable(role = Role.Button) { onOpen(chat.id) }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Nadi2Icon(Nadi2Icons.MessageSquare, 14.dp, colors.mutedForeground)
                Text(stringResource(Res.string.composer_side_chat), color = colors.mutedForeground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1)
                Text(
                    chat.question.replace('\n', ' '), Modifier.weight(1f, fill = false),
                    color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Nadi2Icon(Nadi2Icons.ChevronRight, 13.dp, colors.faintForeground)
            }
        }
    }
}
