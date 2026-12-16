package com.nadi2.client.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.AppMarks
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.app_connect_again
import com.nadi2.client.ui.resources.app_connect_offline
import com.nadi2.client.ui.resources.app_connect_refused
import com.nadi2.client.ui.resources.app_connecting
import com.nadi2.client.ui.resources.app_line_notion
import com.nadi2.client.ui.resources.coming_soon_title
import com.nadi2.client.ui.resources.provider_connect
import com.nadi2.client.ui.resources.provider_connected
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * An app the bot suggests connecting: its logo or first letter, its name and what it does.
 * [onConnect] connects it; without one the card only shows the app. [comingSoon] is an app that
 * cannot be connected from here yet. [sent] is a connection being made, or why it did not work.
 */
@Composable
fun AppConnectCard(app: MessagePart.AppConnect, onConnect: (() -> Unit)?, sent: CardSend? = null, comingSoon: Boolean = false, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val line = app.description ?: if (app.appId == "notion") stringResource(Res.string.app_line_notion) else null
    Row(
        modifier
            .widthIn(max = if (desktop) 520.dp else Dp.Unspecified)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.dialog)
            .hairline(colors.cardOutline, shape)
            .padding(horizontal = if (desktop) 16.dp else 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        AppTile(app, if (desktop) 36.dp else 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs)) {
            Text(app.name, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sent != null && !app.connected) ConnectLine(sent)
        }
        when {
            app.connected -> CardStatus(stringResource(Res.string.provider_connected))
            onConnect != null && comingSoon -> Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                CardButton(stringResource(Res.string.coming_soon_title), ButtonVariant.SECONDARY, enabled = false) {}
            }
            onConnect != null -> CardButton(stringResource(Res.string.provider_connect), ButtonVariant.PRIMARY, enabled = sent?.busy != true, onConnect)
        }
    }
}

/** Under the app's name: "Connecting", or that it did not connect and why. */
@Composable
private fun ConnectLine(sent: CardSend) {
    val text = when (val error = sent.error) {
        null -> stringResource(Res.string.app_connecting)
        CardError.Offline -> stringResource(Res.string.app_connect_offline)
        is CardError.Refused if error.reason.isNotBlank() -> stringResource(Res.string.app_connect_refused, error.reason)
        else -> stringResource(Res.string.app_connect_again)
    }
    Text(
        text,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (sent.busy) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.destructive,
        style = Nadi2Theme.type.caption,
    )
}

@Composable
private fun AppTile(app: MessagePart.AppConnect, size: Dp) {
    val colors = Nadi2Theme.colors
    val logo = AppMarks.of(app.appId)
    if (logo != null) return Nadi2Icon(logo, size, Color.Unspecified)
    Box(
        // The name beside it says the same.
        Modifier.size(size).clip(RoundedCornerShape(Nadi2Radius.control)).background(colors.muted).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { Text(app.name.take(1).uppercase(), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold)) }
}
