package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.banner_dismiss
import com.nadi2.client.ui.resources.banner_resend
import com.nadi2.client.ui.resources.banner_sent
import com.nadi2.client.ui.resources.banner_unverified
import com.nadi2.client.ui.resources.zone_failed
import com.nadi2.client.ui.resources.zone_keep
import com.nadi2.client.ui.resources.zone_switch
import com.nadi2.client.ui.resources.zone_title
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The email is not verified: what that means, a way to get the link again, and a way to put this away. Nothing when [state] has no such notice. */
@Composable
internal fun EmailBanner(state: HomeNotices, onResend: () -> Unit, onDismiss: () -> Unit) {
    val notice = state.email ?: return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val text = if (desktop) sized(13, 18) else sized(14, 19)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (desktop) 8.dp else 16.dp, end = if (desktop) 8.dp else 16.dp, top = if (desktop) 8.dp else 10.dp)
            .clip(RoundedCornerShape(if (desktop) 10.dp else 14.dp))
            .background(colors.card)
            .padding(start = if (desktop) 12.dp else 14.dp, end = if (desktop) 6.dp else 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = if (desktop) Alignment.Top else Alignment.CenterVertically,
    ) {
        val resend: @Composable () -> Unit = {
            if (desktop) {
                Nadi2Button(stringResource(Res.string.banner_resend), onResend, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, busy = state.sending)
            } else {
                // Only the words, so the sentence beside them keeps to two lines.
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !state.sending, role = Role.Button, onClick = onResend).heightIn(min = 44.dp).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(Res.string.banner_resend), Modifier.alpha(if (state.sending) 0f else 1f), color = colors.foreground, style = text.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                    if (state.sending) BusyIcon(16.dp, colors.foreground)
                }
            }
        }
        Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(Res.string.banner_unverified), color = colors.foreground, style = text)
            if (notice == EmailNotice.SENT) Text(stringResource(Res.string.banner_sent), Modifier.padding(top = 2.dp), color = colors.mutedForeground, style = text)
            state.emailError?.let { Text(it.userText(), Modifier.padding(top = 2.dp), color = colors.destructive, style = text) }
            // The sidebar is too narrow for the button beside the words.
            if (desktop && notice == EmailNotice.UNVERIFIED) Box(Modifier.padding(top = 8.dp)) { resend() }
        }
        if (!desktop && notice == EmailNotice.UNVERIFIED) resend()
        Nadi2IconButton(
            Nadi2Icons.X, stringResource(Res.string.banner_dismiss), onDismiss,
            tint = colors.mutedForeground, iconSize = if (desktop) 15.dp else 16.dp, size = if (desktop) 26.dp else 44.dp,
        )
    }
}

/** This device is in another time zone than the account: switch to its time, or keep the account's. */
@Composable
internal fun ZoneDialog(state: HomeNotices, onSwitch: () -> Unit, onKeep: () -> Unit) {
    val place = state.place ?: return
    Nadi2Dialog(onKeep) {
        DialogSurface(width = 360.dp, padding = PaddingValues(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp)) {
            Text(
                stringResource(Res.string.zone_title, place),
                Modifier.semantics { heading() },
                color = Nadi2Theme.colors.foreground,
                style = sized(17, 24).copy(fontWeight = FontWeight.SemiBold),
            )
            if (state.zoneFailed) {
                Text(stringResource(Res.string.zone_failed), Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption)
            }
            Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Nadi2Button(stringResource(Res.string.zone_keep), onKeep, variant = ButtonVariant.OUTLINE, enabled = !state.switching)
                Nadi2Button(stringResource(Res.string.zone_switch), onSwitch, busy = state.switching)
            }
        }
    }
}
