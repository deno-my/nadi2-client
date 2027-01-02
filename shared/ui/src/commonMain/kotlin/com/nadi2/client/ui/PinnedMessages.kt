package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.Pin
import com.nadi2.client.ui.resources.pins_detail
import com.nadi2.client.ui.resources.org_member
import com.nadi2.client.ui.resources.pins_you
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import com.nadi2.client.data.thread.PinsStore
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.MenuChoice
import com.nadi2.client.ui.components.MenuPosition
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.pins_hint
import com.nadi2.client.ui.resources.pins_picture
import com.nadi2.client.ui.resources.pins_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal const val PINS_LIST_TAG = "pinned-messages"

/**
 * The chat's pin button, shown while the chat has pinned messages. It opens their list: a menu
 * under it on a computer, a sheet on a phone. Picking one shows it in the chat. [detail] says who
 * wrote a pinned message and when, for the messages the chat has loaded.
 */
@Composable
fun PinnedMessagesButton(pins: PinsStore, detail: (String) -> String? = { null }) {
    val state by pins.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    // Other people pin too, and no live update says so: read the list again each time it opens.
    LaunchedEffect(open) { if (open) pins.load() }
    if (state.pins.isEmpty() && !open) return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val title = stringResource(Res.string.pins_title)
    Box {
        Nadi2IconButton(Nadi2Icons.Pin, title, { open = !open }, tint = if (desktop) colors.mutedForeground else colors.foreground, square = desktop)
        if (open) {
            val pick: (Pin) -> Unit = {
                open = false
                pins.jump(it.messageId)
            }
            if (desktop) PinsMenu(state.pins, pick) { open = false } else PinsSheet(state.pins, detail, pick) { open = false }
        }
    }
}

@Composable
private fun pinText(pin: Pin): String = pin.text.ifBlank { if (pin.image) stringResource(Res.string.pins_picture) else "" }

@Composable
private fun PinsMenu(pins: List<Pin>, onPick: (Pin) -> Unit, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val density = LocalDensity.current
    val position = with(density) { MenuPosition(IntOffset(-(PINS_MENU_WIDTH - Nadi2Layout.controlHeightSm).roundToPx(), 6.dp.roundToPx()), margin = 8.dp.roundToPx()) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Column(Modifier.width(PINS_MENU_WIDTH).testTag(PINS_LIST_TAG).menuSurface()) {
            Text(
                stringResource(Res.string.pins_title),
                Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp).semantics { heading() },
                color = colors.mutedForeground,
                style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            )
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                for (pin in pins) MenuChoice(Nadi2Icons.Pin, pinText(pin)) { onPick(pin) }
            }
        }
    }
}

private val PINS_MENU_WIDTH = 300.dp

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PinsSheet(pins: List<Pin>, detail: (String) -> String?, onPick: (Pin) -> Unit, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    Nadi2BottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().testTag(PINS_LIST_TAG).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.pins_title),
                    Modifier.weight(1f).semantics { heading() },
                    color = colors.foreground,
                    style = Nadi2Theme.type.title,
                )
                CloseButton(onDismiss)
            }
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                pins.forEachIndexed { i, pin ->
                    if (i > 0) Box(Modifier.padding(start = 20.dp).fillMaxWidth().height(Nadi2Layout.hairline).background(colors.border))
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(pin) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
                    ) {
                        Nadi2Icon(Nadi2Icons.Pin, 18.dp, colors.mutedForeground, Modifier.padding(top = 2.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(pinText(pin), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            detail(pin.messageId)?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1) }
                        }
                    }
                }
            }
            Text(
                stringResource(Res.string.pins_hint),
                Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                color = colors.mutedForeground,
                style = Nadi2Theme.type.secondary,
            )
        }
    }
}

/** Who wrote a pinned message and when, as the pinned list on a phone says it, for the messages loaded. */
@Composable
internal fun chatPinDetail(messages: List<ChatMessage>, header: ChatHeader, now: Instant, zone: TimeZone, labels: ChatTimeLabels, me: String?): (String) -> String? {
    val you = stringResource(Res.string.pins_you)
    val member = stringResource(Res.string.org_member)
    val pattern = stringResource(Res.string.pins_detail, "\u0000", "\u0001")
    return { id ->
        messages.firstOrNull { it.id == id }?.let { m ->
            val who = when (m.role) {
                MessageRole.USER -> if (header.group) m.personName(if (m.authorId == null || m.authorId == me) you else member) else you
                MessageRole.BOT -> m.authorName ?: header.members.firstOrNull { it.botId == m.botId }?.name ?: header.title
                else -> header.title
            }
            m.createdAt?.let { at -> pattern.replace("\u0000", who).replace("\u0001", formatChatTime(at, now, zone, labels)) } ?: who
        }
    }
}
