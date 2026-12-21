package com.nadi2.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.PeerLine
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_peer_exchange
import com.nadi2.client.ui.resources.chat_peer_received
import com.nadi2.client.ui.resources.chat_peer_sent
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** A translated peer label around the bot's name: the avatar goes before the name's last place in it. */
data class PeerLabelParts(val before: String, val name: String, val after: String)

/** Splits [label] at the last [peerName] in it; with no name in it the avatar comes first. */
fun splitPeerLabel(label: String, peerName: String): PeerLabelParts {
    val index = if (peerName.isEmpty()) -1 else label.lastIndexOf(peerName)
    return if (index < 0) PeerLabelParts("", "", label) else PeerLabelParts(label.substring(0, index), peerName, label.substring(index + peerName.length))
}

/**
 * "Messaged X", "Message from X" or "N messages with X": small grey text on the right with the
 * other bot's small avatar before its name. A tap opens the line, or closes it, where it has more.
 */
@Composable
internal fun PeerLineRow(line: PeerLine, peer: ChatMember?, onToggle: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val exchange = line.exchange
    val name = exchange.peerBotName.ifBlank { peer?.name.orEmpty() }
    val label = when {
        exchange.count > 1 -> pluralStringResource(Res.plurals.chat_peer_exchange, exchange.count, exchange.count, name)
        exchange.sent -> stringResource(Res.string.chat_peer_sent, name)
        else -> stringResource(Res.string.chat_peer_received, name)
    }
    val parts = splitPeerLabel(label, name)
    val tappable = line.opens
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .then(if (tappable) Modifier.clickable(onClick = onToggle) else Modifier)
                .heightIn(min = if (tappable && !desktop) Nadi2Layout.touchTarget else 24.dp)
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .clearAndSetSemantics {
                    contentDescription = label
                    if (tappable) role = Role.Button
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val style = type.secondary.copy(color = colors.mutedForeground)
            if (parts.before.isNotEmpty()) Text(parts.before, style = style, maxLines = 1)
            BotAvatar(peer?.color, exchange.peerBotId, 16.dp, logo = peer?.logoAvatar == true)
            if (parts.name.isNotEmpty()) {
                Text(parts.name, Modifier.weight(1f, fill = false), style = style.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (parts.after.isNotEmpty()) Text(parts.after, style = style, maxLines = 1)
        }
    }
}
