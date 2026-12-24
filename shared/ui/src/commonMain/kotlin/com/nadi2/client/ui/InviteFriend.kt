package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.billing.Referral
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.FormButton
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.invite_copy
import com.nadi2.client.ui.resources.invite_earned
import com.nadi2.client.ui.resources.invite_link
import com.nadi2.client.ui.resources.invite_share
import com.nadi2.client.ui.resources.invite_they_get
import com.nadi2.client.ui.resources.invite_title
import com.nadi2.client.ui.resources.invite_you_get
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The free days a friend gets. The server does not say it, so it is written here as on the web. */
private const val FRIEND_DAYS = 7

/** The web's invitation picture: these colours, the one in the middle larger. */
private val InviteBots = listOf("#A97EFE", "#00C972", "#FF781C", "#1CC3B0", "#2A92FE")

/** Inviting a friend: what each gets, and the link to send. A dialog on a computer, a sheet on a phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InviteFriend(referral: Referral, onDismiss: () -> Unit) {
    if (Nadi2Theme.isDesktop) Nadi2Dialog(onDismiss) {
        Box {
            DialogSurface(width = 384.dp) { InviteContent(referral) }
            CloseButton(onDismiss, Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
    } else Nadi2BottomSheet(onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) { InviteContent(referral) }
    }
}

@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun ColumnScope.InviteContent(referral: Referral) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        InviteBots.forEachIndexed { i, color -> BotAvatar(color, "invite-$i", if (i == InviteBots.size / 2) 64.dp else 48.dp) }
    }
    Text(
        pluralStringResource(Res.plurals.invite_title, FRIEND_DAYS, FRIEND_DAYS), Modifier.fillMaxWidth().semantics { heading() },
        color = colors.foreground, style = Nadi2Theme.type.headline, textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(18.dp))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Gain(Nadi2Icons.Gift, pluralStringResource(Res.plurals.invite_they_get, FRIEND_DAYS, FRIEND_DAYS))
        Gain(Nadi2Icons.CalendarPlus, stringResource(Res.string.invite_you_get))
    }
    if (referral.rewards > 0) Text(
        pluralStringResource(Res.plurals.invite_earned, referral.rewards, referral.rewards), Modifier.fillMaxWidth().padding(top = 14.dp),
        color = colors.mutedForeground, style = Nadi2Theme.type.body, textAlign = TextAlign.Center,
    )
    // Shown as well, so it can be copied by hand.
    val link = stringResource(Res.string.invite_link)
    val shape = RoundedCornerShape(if (desktop) 8.dp else 13.dp)
    Box(
        Modifier.padding(top = 16.dp, bottom = 10.dp).fillMaxWidth().height(if (desktop) 40.dp else 50.dp).clip(shape)
            .then(if (desktop) Modifier.hairline(colors.input, shape) else Modifier.background(colors.secondary)).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) { SelectionContainer { Text(referral.url, Modifier.semantics { contentDescription = "$link: ${referral.url}" }, color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    val actions = rememberFileActions()
    if (!desktop && actions.canShare) FormButton(stringResource(Res.string.invite_share), { actions.shareLink(referral.url) }, mark = Nadi2Icons.Share)
    else FormButton(stringResource(if (copied) Res.string.chat_copied else Res.string.invite_copy), {
        clipboard.setText(AnnotatedString(referral.url))
        copied = true
    }, mark = if (copied) Nadi2Icons.Check else Nadi2Icons.Copy)
}

@Composable
private fun Gain(icon: ImageVector, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Nadi2Icon(icon, 20.dp, Nadi2Theme.colors.mutedForeground)
    Text(text, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
}
