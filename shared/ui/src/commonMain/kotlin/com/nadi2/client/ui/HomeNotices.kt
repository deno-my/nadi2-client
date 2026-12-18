package com.nadi2.client.ui

import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.resources.billing_add_credit
import com.nadi2.client.ui.resources.banner_low_credit_member
import com.nadi2.client.ui.resources.banner_low_credit
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

/**
 * The email is not verified: what that means with the way to put this away at its right, and under it a way to get
 * the link again. The same on every platform but for its sizes. Nothing when [state] has no such notice.
 */
@Composable
internal fun EmailBanner(state: HomeNotices, onResend: () -> Unit, onDismiss: () -> Unit) {
    val notice = state.email ?: return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val text = if (desktop) sized(13, 18) else sized(14, 19)
    // On touch the X is taller than a line, so the words start lower to line up with it.
    val inset = if (desktop) 8.dp else 12.dp
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (desktop) 8.dp else 16.dp, end = if (desktop) 8.dp else 16.dp, top = if (desktop) 8.dp else 10.dp)
            .clip(RoundedCornerShape(if (desktop) 10.dp else 14.dp))
            .background(colors.card)
            .padding(start = if (desktop) 12.dp else 14.dp, end = if (desktop) 6.dp else 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(vertical = inset).semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(Res.string.banner_unverified), color = colors.foreground, style = text)
            if (notice == EmailNotice.SENT) Text(stringResource(Res.string.banner_sent), Modifier.padding(top = 2.dp), color = colors.mutedForeground, style = text)
            state.emailError?.let { Text(it.userText(), Modifier.padding(top = 2.dp), color = colors.destructive, style = text) }
            if (notice == EmailNotice.UNVERIFIED) {
                Nadi2Button(
                    stringResource(Res.string.banner_resend), onResend, Modifier.padding(top = if (desktop) 8.dp else 10.dp),
                    variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, height = if (desktop) null else 44.dp, busy = state.sending,
                )
            }
        }
        Nadi2IconButton(
            Nadi2Icons.X, stringResource(Res.string.banner_dismiss), onDismiss, Modifier.padding(top = if (desktop) inset else 0.dp),
            tint = colors.mutedForeground, iconSize = if (desktop) 15.dp else 16.dp, size = if (desktop) 26.dp else 44.dp,
        )
    }
}

/**
 * Credit is running low. Someone who manages billing gets Add credit beside the words; anyone else
 * is told to ask the account owner. The same card as the email notice, and on every platform.
 */
@Composable
internal fun LowCreditBanner(state: HomeNotices, onAddCredit: () -> Unit) {
    val low = state.lowCredit ?: return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val text = if (desktop) sized(13, 18) else sized(14, 19)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (desktop) 8.dp else 16.dp, end = if (desktop) 8.dp else 16.dp, top = if (desktop) 8.dp else 10.dp)
            .clip(RoundedCornerShape(if (desktop) 10.dp else 14.dp))
            .background(colors.card)
            .padding(horizontal = if (desktop) 12.dp else 14.dp, vertical = if (desktop) 8.dp else 12.dp)
            .testTag(LOW_CREDIT_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Text(
            stringResource(if (low.canManage) Res.string.banner_low_credit else Res.string.banner_low_credit_member),
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.foreground,
            style = text,
        )
        if (low.canManage) {
            Nadi2Button(
                stringResource(Res.string.billing_add_credit), onAddCredit,
                variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, height = if (desktop) null else 44.dp,
            )
        }
    }
}

internal const val LOW_CREDIT_TAG = "low-credit"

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
