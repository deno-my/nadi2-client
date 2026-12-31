package com.nadi2.client.ui.computers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computer.ComputerProblem
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pointask.PointAsk
import com.nadi2.client.ui.pointask.PointAskPage
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.computers_accessibility
import com.nadi2.client.ui.resources.computers_accessibility_detail
import com.nadi2.client.ui.resources.computers_allow
import com.nadi2.client.ui.resources.computers_allow_detail
import com.nadi2.client.ui.resources.computers_allowed
import com.nadi2.client.ui.resources.computers_asks
import com.nadi2.client.ui.resources.computers_asks_off
import com.nadi2.client.ui.resources.computers_asks_unknown
import com.nadi2.client.ui.resources.computers_control_uses
import com.nadi2.client.ui.resources.computers_device_control
import com.nadi2.client.ui.resources.computers_needs_permissions
import com.nadi2.client.ui.resources.computers_offline
import com.nadi2.client.ui.resources.computers_open
import com.nadi2.client.ui.resources.computers_permissions
import com.nadi2.client.ui.resources.computers_point_needs
import com.nadi2.client.ui.resources.computers_point_needs_off
import com.nadi2.client.ui.resources.computers_point_ready
import com.nadi2.client.ui.resources.computers_point_ready_off
import com.nadi2.client.ui.resources.computers_ready
import com.nadi2.client.ui.resources.computers_screen_audio_recording
import com.nadi2.client.ui.resources.computers_screen_detail
import com.nadi2.client.ui.resources.computers_screen_detail_reopen
import com.nadi2.client.ui.resources.computers_screen_recording
import com.nadi2.client.ui.resources.computers_screen_uses
import com.nadi2.client.ui.resources.computers_screen_uses_reopen
import com.nadi2.client.ui.resources.computers_this
import com.nadi2.client.ui.resources.computers_title
import com.nadi2.client.ui.resources.computers_too_many
import com.nadi2.client.ui.resources.computers_verify_email
import com.nadi2.client.ui.resources.computers_warning_accept
import com.nadi2.client.ui.resources.computers_warning_allow
import com.nadi2.client.ui.resources.computers_warning_all
import com.nadi2.client.ui.resources.computers_warning_off
import com.nadi2.client.ui.resources.computers_warning_screen
import com.nadi2.client.ui.resources.computers_warning_screenshots
import com.nadi2.client.ui.resources.computers_warning_switch
import com.nadi2.client.ui.resources.computers_warning_title
import com.nadi2.client.ui.resources.devices_only_this_account
import com.nadi2.client.ui.resources.mac_apps_allow_detail
import com.nadi2.client.ui.resources.mac_apps_full_disk
import com.nadi2.client.ui.resources.mac_apps_full_disk_detail
import com.nadi2.client.ui.resources.mac_apps_messages
import com.nadi2.client.ui.resources.mac_apps_messages_detail
import com.nadi2.client.ui.resources.mac_apps_warning
import com.nadi2.client.ui.resources.pointask_detail
import com.nadi2.client.ui.resources.pointask_title
import com.nadi2.client.ui.resources.server_connecting
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** This computer, where bots can use it; null in every app but the Mac's. */
val LocalBotComputer = staticCompositionLocalOf<BotComputer?> { null }

/**
 * Settings, Computers: whether bots may use this computer and what the system still has to allow, then
 * the person's other devices and the hosted computers. [computer] is null in every app but the Mac's.
 */
class ComputersArea internal constructor(
    private val computer: BotComputer?,
    private val devices: DeviceSettings?,
    /** The server takes this computer. */
    private val pairs: Boolean = true,
    /** The server lets bots ask for this computer's own apps. */
    appsServed: Boolean = false,
    /** Null while it is not there. It needs [computer] for its permissions. */
    pointAsk: PointAsk? = null,
    /** The server takes its questions. Without that its page only opens to say so. */
    private val pointAskServed: Boolean = true,
) : SettingsArea {
    constructor(computer: BotComputer) : this(computer, null)

    private val apps = appsServed && computer?.apps != null

    private val pointAsk = pointAsk?.takeIf { computer != null }

    /** Point and Ask can be used, which needs the permissions also while bots may not use this computer. */
    private val points = this.pointAsk != null && pointAskServed

    private var warns by mutableStateOf(false)

    /** The page of Point and Ask is over the list. */
    private var pointAskOpen by mutableStateOf(false)

    override fun open() {
        devices?.open()
    }

    internal fun openPointAsk() {
        pointAskOpen = true
    }

    override fun leave() {
        warns = false
        pointAskOpen = false
        devices?.leave()
    }

    override fun back(): Boolean {
        if (!pointAskOpen) return devices?.back() == true
        pointAskOpen = false
        return true
    }

    @Composable
    override fun pages(): List<SettingsAreaPage> = listOfNotNull(
        SettingsAreaPage(this, stringResource(Res.string.computers_title)) {
            Column(verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 28.dp else 20.dp)) {
                if (computer != null && (pairs || points)) ThisComputer(computer)
                if (points) PointAskRow { pointAskOpen = true }
                devices?.Lists()
            }
        },
        if (pointAskOpen && pointAsk != null && computer != null) SettingsAreaPage("point-ask", stringResource(Res.string.pointask_title)) { PointAskPage(pointAsk, computer) } else devices?.page(),
    )

    @Composable
    private fun PointAskRow(onOpen: () -> Unit) {
        val title = stringResource(Res.string.pointask_title)
        val detail = stringResource(Res.string.pointask_detail)
        SettingsSection(null) { row(title, subtitle = detail, trailing = SettingsTrailing.Chevron, onClick = onOpen) }
    }

    @Composable
    private fun ThisComputer(computer: BotComputer) {
        val state by computer.state.collectAsStateWithLifecycle()
        if (state.on == true || points) LaunchedEffect(computer) { computer.watchPermissions() }
        ComputersPage(state, computer.systemVersion, onChange = { if (it) warns = true else computer.turnOff() }, onOpen = computer::openSettings, apps = apps, onMessages = computer::letMessages, pairs = pairs, pointAsk = points)
    }

    @Composable
    override fun Questions() {
        devices?.Questions()
        if (!warns || computer == null) return
        val close = { warns = false }
        Nadi2Dialog(close) {
            // Allow here also lets through what a bot asked meanwhile.
            ComputerWarning(
                onAllow = {
                    close()
                    computer.turnOn()
                },
                onCancel = close,
                apps = apps,
            )
        }
    }

    /**
     * The question a bot opened, over whatever is open, for the account whose bot asked. While the switch's own
     * warning is open it waits: Allow there lets the bot through as well, and closed without it, this shows.
     * Only Cancel saves off. Escape or a click outside hide it and save nothing.
     */
    @Composable
    fun BotQuestion(askerOf: (botId: String) -> ComputerAsker) {
        if (computer == null) return
        val state by computer.state.collectAsStateWithLifecycle()
        val question = state.question ?: return
        if (warns) return
        key(question) {
            Nadi2Dialog({ computer.putOff(question) }) {
                ComputerWarning(onAllow = { computer.allow(question) }, onCancel = { computer.refuse(question) }, asker = askerOf(question.botId), apps = apps)
            }
        }
    }
}

@Composable
fun ComputersPage(
    state: BotComputerState,
    systemVersion: Int,
    onChange: (Boolean) -> Unit,
    onOpen: (ComputerPermission) -> Unit,
    /** Bots can ask for the computer's own apps; Messages has a switch of its own. */
    apps: Boolean = false,
    onMessages: (Boolean) -> Unit = {},
    /** Bots can be let use this computer. Without that only the permissions show. */
    pairs: Boolean = true,
    /** Point and Ask is there, which uses the same permissions and works also while bots may not use this computer. */
    pointAsk: Boolean = false,
) {
    val on = pairs && state.on == true
    val allow = stringResource(Res.string.computers_allow)
    val allowDetail = stringResource(if (apps) Res.string.mac_apps_allow_detail else Res.string.computers_allow_detail)
    val messages = stringResource(Res.string.mac_apps_messages)
    val messagesDetail = stringResource(Res.string.mac_apps_messages_detail)
    Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
        if (pairs) SettingsSection(stringResource(Res.string.computers_this), footer = stringResource(Res.string.devices_only_this_account)) {
            row(allow, subtitle = allowDetail, trailing = SettingsTrailing.Switch(on, state.on != null, onChange))
            if (apps && on) row(messages, subtitle = messagesDetail, trailing = SettingsTrailing.Switch(state.messages, enabled = true, onMessages))
        }
        // Nothing is said before the system has answered, or an allowed one would flash as missing.
        val allowed = state.allowed
        val help = rememberPermissionHelp(missing = (on || pointAsk) && allowed != null && ComputerPermission.ACCESSIBILITY !in allowed)
        if ((on || pointAsk) && allowed != null) {
            val sees = ComputerPermission.SCREEN_RECORDING in allowed
            val screen = permissionName(ComputerPermission.SCREEN_RECORDING, systemVersion)
            val screenDetail = stringResource(
                when {
                    pointAsk -> if (sees) Res.string.computers_screen_uses else Res.string.computers_screen_uses_reopen
                    else -> if (sees) Res.string.computers_screen_detail else Res.string.computers_screen_detail_reopen
                },
            )
            val control = permissionName(ComputerPermission.ACCESSIBILITY, systemVersion)
            val controlDetail = stringResource(if (pointAsk) Res.string.computers_control_uses else Res.string.computers_accessibility_detail)
            val fullDisk = permissionName(ComputerPermission.FULL_DISK_ACCESS, systemVersion)
            val fullDiskDetail = stringResource(Res.string.mac_apps_full_disk_detail)
            val open = stringResource(Res.string.computers_open)
            val footer = if (on) stringResource(state.footer(allowed)) else pointAskFooter(control, ComputerPermission.ACCESSIBILITY in allowed, pairs)
            fun trailing(permission: ComputerPermission) = permissionTrailing(permission, allowed, open) {
                if (it == ComputerPermission.ACCESSIBILITY) help.opened = true
                onOpen(it)
            }
            SettingsSection(stringResource(Res.string.computers_permissions), footer = footer, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                row(screen, subtitle = screenDetail, trailing = trailing(ComputerPermission.SCREEN_RECORDING))
                row(control, subtitle = controlDetail, trailing = trailing(ComputerPermission.ACCESSIBILITY))
                if (help.shown) permissionHint()
                if (apps && on && state.messages) row(fullDisk, subtitle = fullDiskDetail, trailing = trailing(ComputerPermission.FULL_DISK_ACCESS))
            }
        }
    }
}

/** What System Settings calls it, which differs between versions of macOS. */
@Composable
internal fun permissionName(permission: ComputerPermission, systemVersion: Int): String = stringResource(
    when (permission) {
        ComputerPermission.SCREEN_RECORDING -> if (systemVersion >= 15) Res.string.computers_screen_audio_recording else Res.string.computers_screen_recording
        ComputerPermission.ACCESSIBILITY -> if (systemVersion >= 27) Res.string.computers_device_control else Res.string.computers_accessibility
        ComputerPermission.FULL_DISK_ACCESS -> Res.string.mac_apps_full_disk
    },
)

/** The end of a permission's row: that it is allowed, or [open], which leads to where the person allows it. */
internal fun permissionTrailing(permission: ComputerPermission, allowed: Set<ComputerPermission>, open: String, onOpen: (ComputerPermission) -> Unit): SettingsTrailing =
    if (permission in allowed) SettingsTrailing.Custom { Allowed() } else SettingsTrailing.Button(open) { onOpen(permission) }

/** What bots need to use the screen. */
private val SCREEN_NEEDS = setOf(ComputerPermission.SCREEN_RECORDING, ComputerPermission.ACCESSIBILITY)

/** It says what bots can do now, so never that they can use what they cannot reach. */
private fun BotComputerState.footer(allowed: Set<ComputerPermission>): StringResource = when {
    problem == ComputerProblem.OFFLINE -> Res.string.computers_offline
    problem == ComputerProblem.VERIFY_EMAIL -> Res.string.computers_verify_email
    problem == ComputerProblem.TOO_MANY -> Res.string.computers_too_many
    !connected -> Res.string.server_connecting
    allowed.containsAll(SCREEN_NEEDS) -> Res.string.computers_ready
    else -> Res.string.computers_needs_permissions
}

/** What Point and Ask can do now, for a person whose bots may not use this computer. [control] is the name of what it needs. */
@Composable
private fun pointAskFooter(control: String, allowed: Boolean, pairs: Boolean): String = when {
    allowed -> stringResource(if (pairs) Res.string.computers_point_ready_off else Res.string.computers_point_ready)
    else -> stringResource(if (pairs) Res.string.computers_point_needs_off else Res.string.computers_point_needs, control)
}

@Composable
private fun Allowed() = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    val color = Nadi2Theme.colors.success
    Nadi2Icon(Nadi2Icons.Check, 16.dp, color)
    Text(stringResource(Res.string.computers_allowed), color = color, style = Nadi2Theme.type.secondary)
}

/** The bot whose request opened the warning. A null [name] is a bot the app does not know, shown without a picture. */
data class ComputerAsker(val id: String? = null, val name: String? = null, val color: String? = null)

/**
 * Shown each time it is turned on, with the box empty. Only a ticked box lets [onAllow] happen.
 * With an [asker] it says which bot asked, what Cancel means, and that the switch in Settings changes it later.
 * It then opens while the person may be typing elsewhere, so for a moment it takes no keys at all, and
 * nothing in it starts focused.
 */
@Composable
fun ComputerWarning(onAllow: () -> Unit, onCancel: () -> Unit, asker: ComputerAsker? = null, apps: Boolean = false) {
    var accepted by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(asker == null) }
    val focus = LocalFocusManager.current
    if (!settled) LaunchedEffect(Unit) {
        delay(SETTLE_MILLIS)
        // Where a Tab typed meanwhile moved to does not stay ready for the next key.
        focus.clearFocus()
        settled = true
    }
    Box(Modifier.onPreviewKeyEvent { !settled }) { Warning(accepted, { accepted = it }, onAllow, onCancel, asker, apps) }
}

/** Long enough that a key pressed as it appears is not taken as an answer. */
const val SETTLE_MILLIS = 1_000L

@Composable
private fun Warning(accepted: Boolean, onAccept: (Boolean) -> Unit, onAllow: () -> Unit, onCancel: () -> Unit, asker: ComputerAsker?, apps: Boolean) {
    ConfirmContent(
        stringResource(Res.string.computers_warning_title), message = null, stringResource(Res.string.computers_warning_allow),
        onConfirm = { if (accepted) onAllow() }, onDismiss = onCancel, confirmEnabled = accepted,
    ) {
        if (asker != null) Asker(asker, asker.name?.let { stringResource(Res.string.computers_asks, it) } ?: stringResource(Res.string.computers_asks_unknown))
        Column(Modifier.padding(top = Nadi2Spacing.md), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Risk(Nadi2Icons.Terminal, Res.string.computers_warning_all)
            if (apps) Risk(Nadi2Icons.CalendarDays, Res.string.mac_apps_warning)
            Risk(Nadi2Icons.Monitor, Res.string.computers_warning_screen)
            Risk(Nadi2Icons.Keyboard, Res.string.computers_warning_switch)
            Risk(Nadi2Icons.Eye, Res.string.computers_warning_screenshots)
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(if (asker != null) Res.string.computers_asks_off else Res.string.computers_warning_off), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Spacer(Modifier.height(14.dp))
        CheckRow(stringResource(Res.string.computers_warning_accept), accepted, onAccept, style = Nadi2Theme.type.secondary)
    }
}

@Composable
internal fun Asker(asker: ComputerAsker, text: String) = Row(Modifier.padding(top = Nadi2Spacing.md), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    // 20 and 6 put the words where the risks' words start, after their 16 and 10.
    if (asker.name != null && asker.id != null) BotAvatar(asker.color, asker.id, 20.dp)
    Text(text, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
}

@Composable
private fun Risk(icon: ImageVector, text: StringResource) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Nadi2Icon(icon, 16.dp, Nadi2Theme.colors.mutedForeground, Modifier.padding(top = 1.dp))
    Text(stringResource(text), Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
}
