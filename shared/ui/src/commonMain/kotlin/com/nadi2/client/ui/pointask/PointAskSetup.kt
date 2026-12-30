package com.nadi2.client.ui.pointask

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.ui.HomeCard
import com.nadi2.client.ui.LocalAppShell
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.computers.NeededPermission
import com.nadi2.client.ui.computers.rememberPermissionHelp
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.keys_done
import com.nadi2.client.ui.resources.mac_apps_continue
import com.nadi2.client.ui.resources.pointask_change
import com.nadi2.client.ui.resources.pointask_listening
import com.nadi2.client.ui.resources.pointask_offer
import com.nadi2.client.ui.resources.pointask_plain
import com.nadi2.client.ui.resources.pointask_set_up
import com.nadi2.client.ui.resources.pointask_setup_about
import com.nadi2.client.ui.resources.pointask_setup_refuses
import com.nadi2.client.ui.resources.pointask_setup_title
import com.nadi2.client.ui.resources.pointask_title
import com.nadi2.client.ui.resources.pointask_try
import com.nadi2.client.ui.resources.pointask_try_sends
import com.nadi2.client.ui.resources.pointask_try_title
import com.nadi2.client.ui.resources.pointask_try_worked
import com.nadi2.client.ui.resources.sharing_not_now
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Offers Point and Ask at the end of the chat list, where there is a bot to ask, until the person set it up or put it off. */
@Composable
internal fun PointAskOffer(modifier: Modifier = Modifier) {
    val pointAsk = LocalPointAsk.current ?: return
    val computer = LocalBotComputer.current ?: return
    val state by pointAsk.state.collectAsStateWithLifecycle()
    val bots by LocalAppShell.current.pointBots.collectAsState()
    var settingUp by remember { mutableStateOf(false) }
    if (state.offered && !bots.isNullOrEmpty()) HomeCard(modifier) {
        Text(stringResource(Res.string.pointask_title), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
        Text(stringResource(Res.string.pointask_offer), Modifier.padding(top = Nadi2Spacing.xxs), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Row(Modifier.padding(top = Nadi2Spacing.sm, bottom = Nadi2Spacing.xs), Arrangement.spacedBy(6.dp)) {
            Nadi2Button(stringResource(Res.string.pointask_set_up), { settingUp = true }, size = ButtonSize.SMALL)
            Nadi2Button(stringResource(Res.string.sharing_not_now), pointAsk::putOff, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        }
    }
    if (settingUp) PointAskSetup(pointAsk, state, computer) { settingUp = false }
}

/**
 * The shortcut to try, and before it what it does and the permission it needs, only where that is missing. It is on
 * from the shortcut. Closed before that, it is offered again.
 */
@Composable
private fun PointAskSetup(pointAsk: PointAsk, state: PointAskState, computer: BotComputer, onClose: () -> Unit) {
    var trying by remember { mutableStateOf(false) }
    // The permission was missing. From then on the person goes on by themselves, once they have seen that it is allowed.
    var asks by remember { mutableStateOf(false) }
    val allowed = computer.state.collectAsStateWithLifecycle().value.allowed
    val ready = allowed?.contains(ComputerPermission.ACCESSIBILITY)
    val help = rememberPermissionHelp(missing = !trying && ready == false)
    val goOn = {
        pointAsk.turn(true)
        trying = true
    }
    if (trying) TestsShortcut(pointAsk) else LaunchedEffect(computer) { computer.watchPermissions(screen = false) }
    LaunchedEffect(ready) {
        if (ready == false) asks = true else if (ready == true && !asks && !trying) goOn()
    }
    // Nothing shows before the system has answered, or a step that is not needed would flash.
    if (trying) {
        Nadi2Dialog(onClose) { TryShortcut(pointAsk, state, saysWhatIsSent = !asks, onClose) }
    } else if (allowed != null && (ready == false || asks)) {
        Nadi2Dialog(onClose) {
            ConfirmContent(
                stringResource(Res.string.pointask_setup_title), stringResource(Res.string.pointask_setup_about), stringResource(Res.string.mac_apps_continue), goOn,
                onDismiss = {
                    pointAsk.putOff()
                    onClose()
                },
                confirmEnabled = ready == true, dismissLabel = stringResource(Res.string.sharing_not_now),
            ) {
                NeededPermission(
                    computer.systemVersion, allowed, help,
                    onOpen = { computer.openSettings(ComputerPermission.ACCESSIBILITY) },
                    Modifier.padding(top = Nadi2Spacing.md), footer = stringResource(Res.string.pointask_setup_refuses),
                )
            }
        }
    }
}

/** With [saysWhatIsSent] also what a bot gets, where no step before this one said it. */
@Composable
private fun TryShortcut(pointAsk: PointAsk, state: PointAskState, saysWhatIsSent: Boolean, onDone: () -> Unit) = ConfirmContent(
    stringResource(Res.string.pointask_try_title), null, stringResource(Res.string.keys_done), onDone,
    onDismiss = if (state.listening) pointAsk::stopListening else pointAsk::listen,
    dismissLabel = stringResource(if (state.listening) Res.string.common_cancel else Res.string.pointask_change),
) {
    val colors = Nadi2Theme.colors
    val words = when {
        state.tooPlain -> Res.string.pointask_plain
        state.listening -> Res.string.pointask_listening
        // Its note says all there is to say.
        state.refused -> null
        state.arrived -> Res.string.pointask_try_worked
        else -> Res.string.pointask_try
    }
    if (words != null) Text(stringResource(words), Modifier.padding(top = Nadi2Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Box(Modifier.padding(top = Nadi2Spacing.md).fillMaxWidth().clip(shape).hairline(colors.cardOutline, shape).heightIn(min = 76.dp).padding(Nadi2Spacing.lg), Alignment.Center) {
        val names = state.shortcut?.names.orEmpty()
        val spoken = names.joinToString(" ")
        FlowRow(Modifier.clearAndSetSemantics { contentDescription = spoken }, Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
            for (name in names) Text(
                name, Modifier.clip(RoundedCornerShape(Nadi2Radius.inset)).background(colors.secondary).padding(horizontal = 12.dp, vertical = 6.dp),
                color = if (state.listening) colors.mutedForeground else colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium),
            )
        }
    }
    if (state.hasNote) ShortcutNotes(state, Modifier.padding(top = Nadi2Spacing.sm), warns = false)
    if (saysWhatIsSent) Text(stringResource(Res.string.pointask_try_sends), Modifier.padding(top = Nadi2Spacing.md), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
}
