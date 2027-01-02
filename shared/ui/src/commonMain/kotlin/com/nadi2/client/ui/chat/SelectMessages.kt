package com.nadi2.client.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.copyText
import com.nadi2.client.data.thread.isPeerReceipt
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.LocalOnCopied
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.select_cancel
import com.nadi2.client.ui.resources.select_copy
import com.nadi2.client.ui.resources.select_count
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The messages of a chat being selected on a phone, to copy them together. */
@Stable
class MessagePicking {
    /** The ids selected; null while nothing is being selected. */
    var picked: Set<String>? by mutableStateOf(null)
        private set

    val on: Boolean get() = picked != null

    fun start(id: String) {
        picked = setOf(id)
    }

    fun toggle(id: String) {
        picked = picked?.let { if (id in it) it - id else it + id }
    }

    fun end() {
        picked = null
    }
}

/** Selecting messages in the chat that shows; null on a computer. */
internal val LocalMessagePicking = staticCompositionLocalOf<MessagePicking?> { null }

/** What selecting the message copies; blank for one that is not selected: without words, not sent yet, or a line of the app's own. */
internal val ChatMessage.pickedText: String
    get() = when {
        delivery != Delivery.SENT || isPeerReceipt || role == MessageRole.SYSTEM -> ""
        role == MessageRole.USER -> if (quotes.isEmpty()) plainText else copyText
        else -> parts.copyText()
    }

/** The selected of [messages], which are oldest first, as one text. */
internal fun pickedText(messages: List<ChatMessage>, picked: Set<String>): String =
    messages.filter { it.id in picked }.map { it.pickedText }.filter { it.isNotBlank() }.joinToString("\n\n")

/** A message while messages are being selected: a press anywhere on it selects it, and nothing in it can be pressed. */
@Composable
internal fun PickableMessage(message: ChatMessage, picking: MessagePicking, sender: String? = null, content: @Composable () -> Unit) {
    val picked = picking.picked ?: return content()
    val text = message.pickedText
    val able = text.isNotBlank()
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp)) { if (able) PickMark(message.id in picked) }
            Box(Modifier.weight(1f)) { content() }
        }
        Box(
            Modifier.matchParentSize().then(
                if (able) Modifier.toggleable(message.id in picked, interactionSource = null, indication = null, role = Role.Checkbox) { picking.toggle(message.id) }.semantics { contentDescription = if (sender == null) text else "$sender, $text" } else Modifier.toggleable(false, enabled = false) {},
            ),
        )
    }
}

/** The round mark of something that can be selected. */
@Composable
internal fun PickMark(on: Boolean, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Box(
        modifier.size(if (Nadi2Theme.isDesktop) 18.dp else 24.dp).clip(CircleShape)
            .then(if (on) Modifier.background(colors.primary) else Modifier.border(1.5.dp, colors.faintForeground, CircleShape)),
        contentAlignment = Alignment.Center,
    ) { if (on) Nadi2Icon(Nadi2Icons.Check, if (Nadi2Theme.isDesktop) 12.dp else 15.dp, colors.primaryForeground) }
}

/** In place of the message box while messages are selected. */
@Suppress("DEPRECATION") // As the message menu's Copy.
@Composable
internal fun PickBar(picking: MessagePicking, messages: List<ChatMessage>) {
    val clipboard = LocalClipboardManager.current
    val onCopied = LocalOnCopied.current
    val picked = picking.picked.orEmpty()
    val count = messages.count { it.id in picked && it.pickedText.isNotBlank() }
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Nadi2Button(stringResource(Res.string.select_cancel), picking::end, variant = ButtonVariant.SECONDARY, height = 44.dp)
        Text(
            stringResource(Res.string.select_count, count), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium),
        )
        Nadi2Button(stringResource(Res.string.select_copy), {
            clipboard.setText(AnnotatedString(pickedText(messages, picked)))
            onCopied()
            picking.end()
        }, enabled = count > 0, icon = Nadi2Icons.Copy, height = 44.dp)
    }
}
