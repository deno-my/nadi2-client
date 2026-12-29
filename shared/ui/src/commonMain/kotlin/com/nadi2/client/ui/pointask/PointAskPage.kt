package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.ui.KeyCap
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.computers.permissionName
import com.nadi2.client.ui.computers.permissionTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.computers_open
import com.nadi2.client.ui.resources.computers_permissions
import com.nadi2.client.ui.resources.pointask_accessibility_detail
import com.nadi2.client.ui.resources.pointask_arrived
import com.nadi2.client.ui.resources.pointask_change
import com.nadi2.client.ui.resources.pointask_clash_macos
import com.nadi2.client.ui.resources.pointask_clash_menus
import com.nadi2.client.ui.resources.pointask_clash_option_space
import com.nadi2.client.ui.resources.pointask_clear
import com.nadi2.client.ui.resources.pointask_footer
import com.nadi2.client.ui.resources.pointask_listening
import com.nadi2.client.ui.resources.pointask_menu_bar
import com.nadi2.client.ui.resources.pointask_needs_accessibility
import com.nadi2.client.ui.resources.pointask_needs_bot
import com.nadi2.client.ui.resources.pointask_needs_server
import com.nadi2.client.ui.resources.pointask_not_set
import com.nadi2.client.ui.resources.pointask_plain
import com.nadi2.client.ui.resources.pointask_refused
import com.nadi2.client.ui.resources.pointask_screen_detail
import com.nadi2.client.ui.resources.pointask_screen_detail_reopen
import com.nadi2.client.ui.resources.pointask_set
import com.nadi2.client.ui.resources.pointask_shortcut
import com.nadi2.client.ui.resources.pointask_shortcut_detail
import com.nadi2.client.ui.resources.pointask_shortcut_none
import com.nadi2.client.ui.resources.pointask_title
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Settings, Computers, Point and Ask. The permissions are this app's own, which [computer] knows. */
@Composable
internal fun PointAskPage(pointAsk: PointAsk, computer: BotComputer) {
    val state by pointAsk.state.collectAsStateWithLifecycle()
    TestsShortcut(pointAsk)
    val title = stringResource(Res.string.pointask_title)
    val shortcut = stringResource(Res.string.pointask_shortcut)
    val shortcutDetail = when {
        state.tooPlain -> Res.string.pointask_plain
        state.listening -> Res.string.pointask_listening
        state.shortcut == null -> Res.string.pointask_shortcut_none
        state.refused -> null
        else -> Res.string.pointask_shortcut_detail
    }?.let { stringResource(it) }
    val menuBar = stringResource(Res.string.pointask_menu_bar)
    Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
        SettingsSection(null, footer = stringResource(Res.string.pointask_footer)) {
            row(title, trailing = SettingsTrailing.Switch(state.on, pointAsk::turn))
            if (state.on) {
                row(
                    shortcut, subtitle = shortcutDetail, trailing = SettingsTrailing.Custom { ShortcutChoice(state, pointAsk) },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (state.hasNote) custom { ShortcutNotes(state, Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp)) }
                row(menuBar, trailing = SettingsTrailing.Switch(state.inMenuBar, pointAsk::showInMenuBar))
            }
        }
        if (state.on) {
            if (state.needs == PointAskNeed.BOT) Missing(stringResource(Res.string.pointask_needs_bot))
            if (state.needs == PointAskNeed.SERVER) Missing(stringResource(Res.string.pointask_needs_server))
            Permissions(computer, asked = state.needs == PointAskNeed.ACCESSIBILITY)
        }
    }
}

/** While this is in front, a press of the shortcut only says that it arrived. From another app it points as always, also with this open behind it. */
@Composable
internal fun TestsShortcut(pointAsk: PointAsk) {
    val window = LocalWindowInfo.current
    LaunchedEffect(pointAsk, window) {
        snapshotFlow { window.isWindowFocused }.collect {
            pointAsk.check(it)
            if (!it) pointAsk.stopListening()
        }
    }
    DisposableEffect(pointAsk) {
        onDispose {
            pointAsk.check(false)
            pointAsk.stopListening()
        }
    }
}

@Composable
private fun ShortcutChoice(state: PointAskState, pointAsk: PointAsk) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
    val shortcut = state.shortcut
    if (state.listening) {
        if (shortcut != null) SmallButton(stringResource(Res.string.pointask_clear)) { pointAsk.use(null) }
        SmallButton(stringResource(Res.string.common_cancel), pointAsk::stopListening)
    } else {
        if (shortcut == null) {
            Text(stringResource(Res.string.pointask_not_set), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        } else {
            val spoken = shortcut.names.joinToString(" ")
            Row(Modifier.clearAndSetSemantics { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) { for (key in shortcut.names) KeyCap(key) }
        }
        SmallButton(stringResource(if (shortcut == null) Res.string.pointask_set else Res.string.pointask_change), pointAsk::listen)
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit) = Nadi2Button(label, onClick, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)

internal val PointAskState.hasNote: Boolean get() = !listening && (refused || arrived || shortcut?.knownClash != null)

/** What is known of the shortcut: that macOS refused it, that it arrived, and who else may have it. */
@Composable
internal fun ShortcutNotes(state: PointAskState, modifier: Modifier, /** Also when it arrived. */ warns: Boolean = true) = Column(
    Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.then(modifier),
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    val colors = Nadi2Theme.colors
    if (state.refused) return@Column Note(Nadi2Icons.CircleAlert, colors.destructive, stringResource(Res.string.pointask_refused), colors.destructive)
    if (state.arrived) Note(Nadi2Icons.Check, colors.success, stringResource(Res.string.pointask_arrived), colors.success)
    if (state.arrived && !warns) return@Column
    val clash = when (state.shortcut?.knownClash) {
        KnownClash.OPTION_SPACE -> Res.string.pointask_clash_option_space
        KnownClash.MACOS -> Res.string.pointask_clash_macos
        KnownClash.MENUS -> Res.string.pointask_clash_menus
        null -> return@Column
    }
    Note(Nadi2Icons.TriangleAlert, colors.warning, stringResource(clash), colors.mutedForeground)
}

@Composable
private fun Note(icon: ImageVector, tint: Color, text: String, ink: Color) = Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
    Nadi2Icon(icon, 14.dp, tint, Modifier.padding(top = 1.dp))
    Text(text, color = ink, style = Nadi2Theme.type.caption)
}

/** Why nothing opened when the person began to point. */
@Composable
private fun Missing(text: String) = Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
    Note(Nadi2Icons.TriangleAlert, Nadi2Theme.colors.warning, text, Nadi2Theme.colors.foreground)
}

/** Only Accessibility is needed, which is said when the person [asked] to point without it. Without Screen Recording there are no pictures of an area. */
@Composable
private fun Permissions(computer: BotComputer, asked: Boolean) {
    LaunchedEffect(computer) { computer.watchPermissions() }
    val state by computer.state.collectAsStateWithLifecycle()
    // Nothing is said before the system has answered, or an allowed one would flash as missing.
    val allowed = state.allowed ?: return
    val sees = ComputerPermission.SCREEN_RECORDING in allowed
    val screen = permissionName(ComputerPermission.SCREEN_RECORDING, computer.systemVersion)
    val screenDetail = stringResource(if (sees) Res.string.pointask_screen_detail else Res.string.pointask_screen_detail_reopen)
    val control = permissionName(ComputerPermission.ACCESSIBILITY, computer.systemVersion)
    val controlDetail = stringResource(Res.string.pointask_accessibility_detail)
    val open = stringResource(Res.string.computers_open)
    if (asked && ComputerPermission.ACCESSIBILITY !in allowed) Missing(stringResource(Res.string.pointask_needs_accessibility, control))
    SettingsSection(stringResource(Res.string.computers_permissions), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        row(screen, subtitle = screenDetail, trailing = permissionTrailing(ComputerPermission.SCREEN_RECORDING, allowed, open, computer::openSettings))
        row(control, subtitle = controlDetail, trailing = permissionTrailing(ComputerPermission.ACCESSIBILITY, allowed, open, computer::openSettings))
    }
}
