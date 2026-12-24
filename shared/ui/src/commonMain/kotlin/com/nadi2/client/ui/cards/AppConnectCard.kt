package com.nadi2.client.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.app_line_notion
import com.nadi2.client.ui.resources.provider_connect
import com.nadi2.client.ui.resources.provider_connected
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.data.apps.BotAppState
import com.nadi2.client.ui.apps.AppLogo
import com.nadi2.client.ui.resources.card_use_in_bot

/**
 * An app the bot suggests connecting: its logo or first letter, its name and what it does, and
 * how it stands for this bot ([state]): Connect, "Use in Nadi" when another bot has it, or
 * Connected. Without [state] the message's own status says; without [onConnect] the card only
 * shows the app. A card without its own description shows the catalog's [catalogLine].
 */
@Composable
fun AppConnectCard(
    app: MessagePart.AppConnect,
    onConnect: (() -> Unit)?,
    modifier: Modifier = Modifier,
    state: BotAppState? = null,
    botName: String? = null,
    onUseInBot: (() -> Unit)? = null,
    busy: Boolean = false,
    logo: String? = null,
    catalogLine: String? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val line = app.description ?: catalogLine ?: if (app.appId == "notion") stringResource(Res.string.app_line_notion) else null
    val connected = state?.let { it == BotAppState.CONNECTED } ?: app.connected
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
        AppLogo(app.name, logo, if (desktop) 36.dp else 40.dp, appId = app.appId)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs)) {
            Text(app.name, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            connected -> CardStatus(stringResource(Res.string.provider_connected))
            state == BotAppState.USE_IN_BOT && onUseInBot != null && botName != null ->
                CardButton(stringResource(Res.string.card_use_in_bot, botName), ButtonVariant.OUTLINE, enabled = !busy, onUseInBot)
            onConnect != null -> CardButton(stringResource(Res.string.provider_connect), ButtonVariant.PRIMARY, enabled = !busy, onConnect)
        }
    }
}
