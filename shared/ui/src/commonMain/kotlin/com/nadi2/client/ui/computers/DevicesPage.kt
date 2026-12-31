package com.nadi2.client.ui.computers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.computers.BotAccessDraft
import com.nadi2.client.data.computers.BotAccessMode
import com.nadi2.client.data.computers.CloudComputer
import com.nadi2.client.data.computers.ComputersChange
import com.nadi2.client.data.computers.ComputersState
import com.nadi2.client.data.computers.DeviceBot
import com.nadi2.client.data.computers.DeviceKind
import com.nadi2.client.data.computers.MachineSize
import com.nadi2.client.data.computers.PairedDevice
import com.nadi2.client.data.computers.hourOf
import com.nadi2.client.data.computers.promo
import com.nadi2.client.data.onboarding.ComputerPricing
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.HoverLabel
import com.nadi2.client.ui.components.HoverLabelPlace
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.formatSize
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.botpc_name
import com.nadi2.client.ui.resources.cloud_bots
import com.nadi2.client.ui.resources.cloud_busy
import com.nadi2.client.ui.resources.cloud_delete_bots
import com.nadi2.client.ui.resources.cloud_delete_confirm
import com.nadi2.client.ui.resources.cloud_delete_menu
import com.nadi2.client.ui.resources.cloud_delete_safe
import com.nadi2.client.ui.resources.cloud_delete_text
import com.nadi2.client.ui.resources.cloud_delete_title
import com.nadi2.client.ui.resources.cloud_error
import com.nadi2.client.ui.resources.cloud_failed_delete
import com.nadi2.client.ui.resources.cloud_failed_reset
import com.nadi2.client.ui.resources.cloud_failed_resize
import com.nadi2.client.ui.resources.cloud_files
import com.nadi2.client.ui.resources.cloud_machine
import com.nadi2.client.ui.resources.cloud_no_files
import com.nadi2.client.ui.resources.cloud_not_started
import com.nadi2.client.ui.resources.cloud_owner_only
import com.nadi2.client.ui.resources.cloud_paused
import com.nadi2.client.ui.resources.cloud_reset_confirm
import com.nadi2.client.ui.resources.cloud_reset_menu
import com.nadi2.client.ui.resources.cloud_reset_text
import com.nadi2.client.ui.resources.cloud_reset_title
import com.nadi2.client.ui.resources.cloud_resize_menu
import com.nadi2.client.ui.resources.cloud_resize_next
import com.nadi2.client.ui.resources.cloud_resize_now
import com.nadi2.client.ui.resources.cloud_resize_save
import com.nadi2.client.ui.resources.cloud_resize_text
import com.nadi2.client.ui.resources.cloud_resize_title
import com.nadi2.client.ui.resources.cloud_running
import com.nadi2.client.ui.resources.cloud_saved
import com.nadi2.client.ui.resources.cloud_size
import com.nadi2.client.ui.resources.cloud_state
import com.nadi2.client.ui.resources.cloud_stopped
import com.nadi2.client.ui.resources.cloud_title
import com.nadi2.client.ui.resources.cloud_unnamed
import com.nadi2.client.ui.resources.cloud_unused
import com.nadi2.client.ui.resources.cloud_used_by
import com.nadi2.client.ui.resources.credit_team_computer
import com.nadi2.client.ui.resources.devices_access
import com.nadi2.client.ui.resources.devices_access_allow
import com.nadi2.client.ui.resources.devices_access_ask
import com.nadi2.client.ui.resources.devices_access_failed
import com.nadi2.client.ui.resources.devices_access_footer
import com.nadi2.client.ui.resources.devices_access_never
import com.nadi2.client.ui.resources.devices_access_no_match
import com.nadi2.client.ui.resources.devices_access_none
import com.nadi2.client.ui.resources.devices_access_save
import com.nadi2.client.ui.resources.devices_access_search
import com.nadi2.client.ui.resources.devices_access_unsaved
import com.nadi2.client.ui.resources.devices_add_mac
import com.nadi2.client.ui.resources.devices_all_allowed
import com.nadi2.client.ui.resources.devices_all_ask
import com.nadi2.client.ui.resources.devices_all_never
import com.nadi2.client.ui.resources.devices_and_bots
import com.nadi2.client.ui.resources.devices_bots_allowed
import com.nadi2.client.ui.resources.devices_bots_ask
import com.nadi2.client.ui.resources.devices_browser
import com.nadi2.client.ui.resources.devices_default
import com.nadi2.client.ui.resources.devices_default_detail
import com.nadi2.client.ui.resources.devices_failed_access
import com.nadi2.client.ui.resources.devices_failed_default
import com.nadi2.client.ui.resources.devices_failed_remove
import com.nadi2.client.ui.resources.devices_load_failed
import com.nadi2.client.ui.resources.devices_make_default
import com.nadi2.client.ui.resources.devices_make_default_named
import com.nadi2.client.ui.resources.devices_more
import com.nadi2.client.ui.resources.devices_n_ask
import com.nadi2.client.ui.resources.devices_n_never
import com.nadi2.client.ui.resources.devices_needs_update
import com.nadi2.client.ui.resources.devices_none
import com.nadi2.client.ui.resources.devices_offline
import com.nadi2.client.ui.resources.devices_offline_default
import com.nadi2.client.ui.resources.devices_online
import com.nadi2.client.ui.resources.devices_online_default
import com.nadi2.client.ui.resources.devices_phone
import com.nadi2.client.ui.resources.devices_remove
import com.nadi2.client.ui.resources.devices_remove_browser
import com.nadi2.client.ui.resources.devices_remove_menu
import com.nadi2.client.ui.resources.devices_remove_phone
import com.nadi2.client.ui.resources.devices_yours
import com.nadi2.client.ui.resources.devices_yours_footer
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What the person can do on the pages of Settings, Computers. */
internal class DevicesActions(
    val canSetBots: Boolean,
    val onRetry: () -> Unit,
    val onOpen: (PairedDevice) -> Unit,
    val onDefault: (PairedDevice) -> Unit,
    val onRemove: (PairedDevice) -> Unit,
    val onAccess: (DeviceBot, BotAccessMode) -> Unit,
    val onSave: () -> Unit,
    val onOpenCloud: (CloudComputer) -> Unit,
    val onCloud: (CloudQuestion) -> Unit,
)

/** What is asked before a hosted computer changes. */
internal class CloudQuestion(val change: ComputersChange, val computer: CloudComputer)

/** The person's devices and the hosted computers, under this computer's own part on a Mac. */
@Composable
internal fun DeviceLists(state: ComputersState, showsDevices: Boolean, showsCloud: Boolean, actions: DevicesActions, noCloud: @Composable () -> Unit = {}) {
    val devices = state.devices
    val cloud = state.cloud
    if (state.open == null) FailedLine(state)
    if (devices == null && cloud == null) {
        if (state.loadFailed) RetryLine(stringResource(Res.string.devices_load_failed), actions.onRetry) else Spinner()
        return
    }
    if (showsDevices && devices != null) {
        val desktop = Nadi2Theme.isDesktop
        val none = stringResource(Res.string.devices_none)
        SettingsSection(stringResource(Res.string.devices_yours), footer = stringResource(if (desktop && devices.isNotEmpty()) Res.string.devices_yours_footer else Res.string.devices_add_mac)) {
            if (devices.isEmpty()) row(none)
            for (device in devices) custom { DeviceRow(device, state, actions) }
        }
    }
    if (showsCloud && !cloud.isNullOrEmpty()) SettingsSection(stringResource(Res.string.cloud_title)) {
        for (computer in cloud) custom { CloudRow(computer, actions) }
    }
    if (showsCloud && cloud?.isEmpty() == true) noCloud()
}

@Composable
private fun DeviceRow(device: PairedDevice, state: ComputersState, actions: DevicesActions) {
    val desktop = Nadi2Theme.isDesktop
    val computer = device.kind == DeviceKind.COMPUTER
    val said = deviceLine(device)
    val bots = state.access[device.id]?.takeIf { desktop && computer && it.isNotEmpty() }?.let { accessLine(it) }
    val detail = if (bots != null) stringResource(Res.string.devices_and_bots, said, bots) else said
    ListRow(
        when {
            device.kind == DeviceKind.BROWSER -> Nadi2Icons.Globe
            device.kind == DeviceKind.PHONE -> Nadi2Icons.Smartphone
            "book" in device.name.lowercase() -> Nadi2Icons.Laptop
            else -> Nadi2Icons.Monitor
        },
        device.name, device.connected, detail,
        warning = if (device.needsUpdate) stringResource(Res.string.devices_needs_update) else null,
        onClick = if (desktop) null else ({ actions.onOpen(device) }),
    ) {
        if (!desktop) {
            if (device.isDefault) DefaultStar()
            return@ListRow Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, Nadi2Theme.colors.faintForeground)
        }
        if (computer && actions.canSetBots) Nadi2Button(stringResource(Res.string.devices_access), { actions.onOpen(device) }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
        val makeDefault = stringResource(Res.string.devices_make_default)
        val remove = stringResource(Res.string.devices_remove_menu)
        if (device.isDefault) HoverLabel(stringResource(Res.string.devices_default), HoverLabelPlace.BELOW) { DefaultStar(Modifier.size(28.dp)) }
        else if (computer) HoverLabel(makeDefault, HoverLabelPlace.BELOW) {
            Nadi2IconButton(
                Nadi2Icons.Star, stringResource(Res.string.devices_make_default_named, device.name), { actions.onDefault(device) },
                tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = 28.dp, square = true, enabled = !state.busy,
            )
        }
        RowMenu(
            device.name,
            listOfNotNull(
                MenuItem(makeDefault, Nadi2Icons.Check) { actions.onDefault(device) }.takeIf { computer && !device.isDefault },
                MenuItem(remove, Nadi2Icons.Trash2, destructive = true, startsGroup = computer && !device.isDefault) { actions.onRemove(device) },
            ),
        )
    }
}

/** Marks the computer bots use when none is named. It only shows that; nothing happens on a press. */
@Composable
private fun DefaultStar(modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.devices_default)
    Box(
        modifier.semantics {
            contentDescription = label
            role = Role.Image
        },
        contentAlignment = Alignment.Center,
    ) {
        Nadi2Icon(Nadi2Icons.StarFill, 16.dp, Nadi2Theme.colors.defaultStar)
        Nadi2Icon(Nadi2Icons.Star, 16.dp, Nadi2Theme.colors.defaultStarEdge)
    }
}

@Composable
private fun deviceLine(device: PairedDevice): String = stringResource(
    when {
        device.kind == DeviceKind.BROWSER -> Res.string.devices_browser
        device.kind == DeviceKind.PHONE -> Res.string.devices_phone
        device.connected == true -> if (device.isDefault) Res.string.devices_online_default else Res.string.devices_online
        else -> if (device.isDefault) Res.string.devices_offline_default else Res.string.devices_offline
    },
)

/** "2 bots allowed, 1 ask, 1 never", or one word for all when they are the same. */
@Composable
internal fun accessLine(bots: List<DeviceBot>): String {
    val allow = bots.count { it.mode == BotAccessMode.ALLOW }
    val ask = bots.count { it.mode == BotAccessMode.ASK }
    val never = bots.size - allow - ask
    if (allow == bots.size) return stringResource(Res.string.devices_all_allowed)
    if (ask == bots.size) return stringResource(Res.string.devices_all_ask)
    if (never == bots.size) return stringResource(Res.string.devices_all_never)
    return listOfNotNull(
        if (allow > 0) pluralStringResource(Res.plurals.devices_bots_allowed, allow, allow) else null,
        if (ask > 0) if (allow > 0) stringResource(Res.string.devices_n_ask, ask) else pluralStringResource(Res.plurals.devices_bots_ask, ask, ask) else null,
        if (never > 0) stringResource(Res.string.devices_n_never, never) else null,
    ).joinToString(", ")
}

@Composable
private fun CloudRow(computer: CloudComputer, actions: DevicesActions) {
    val desktop = Nadi2Theme.isDesktop
    val state = stringResource(computer.stateName())
    val saved = computer.savedBytes?.takeIf { it > 0 }?.let { stringResource(Res.string.cloud_saved, state, formatSize(it)) } ?: state
    val detail = when {
        !desktop || !computer.shared && !computer.unused -> saved
        computer.unused -> stringResource(Res.string.devices_and_bots, saved, stringResource(Res.string.cloud_unused))
        else -> pluralStringResource(Res.plurals.cloud_used_by, computer.bots.size, saved, computer.bots.size)
    }
    ListRow(Nadi2Icons.HardDrive, cloudName(computer), computer.state == "running", detail, onClick = if (desktop) null else ({ actions.onOpenCloud(computer) })) {
        if (!desktop) return@ListRow Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, Nadi2Theme.colors.faintForeground)
        computer.size?.let { size -> Text(machineText(size), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary) }
        val resize = stringResource(Res.string.cloud_resize_menu)
        val reset = stringResource(Res.string.cloud_reset_menu)
        val delete = stringResource(Res.string.cloud_delete_menu)
        RowMenu(
            cloudName(computer),
            listOfNotNull(
                MenuItem(resize, Nadi2Icons.Cpu) { actions.onCloud(CloudQuestion(ComputersChange.RESIZE, computer)) }.takeIf { computer.canResize },
                MenuItem(reset, Nadi2Icons.RotateCcw) { actions.onCloud(CloudQuestion(ComputersChange.RESET, computer)) }.takeIf { computer.canReset },
                MenuItem(delete, Nadi2Icons.Trash2, destructive = true, startsGroup = computer.canResize || computer.canReset) { actions.onCloud(CloudQuestion(ComputersChange.DELETE, computer)) }.takeIf { computer.canDelete },
            ),
        )
    }
}

@Composable
internal fun cloudName(computer: CloudComputer): String = when {
    computer.shared -> stringResource(Res.string.credit_team_computer)
    else -> (computer.name ?: computer.bots.firstOrNull()?.name)?.let { stringResource(Res.string.botpc_name, it) } ?: stringResource(Res.string.cloud_unnamed)
}

@Composable
private fun machineText(size: MachineSize): String = stringResource(Res.string.cloud_machine, size.cpus, size.memoryGb)

private fun CloudComputer.stateName() = when (state) {
    "running" -> Res.string.cloud_running
    "paused" -> Res.string.cloud_paused
    "stopped" -> Res.string.cloud_stopped
    "error" -> Res.string.cloud_error
    else -> Res.string.cloud_not_started
}

/** A row of either list: an icon, a name, and whether it is on. */
@Composable
private fun ListRow(icon: ImageVector, name: String, online: Boolean?, detail: String, warning: String? = null, onClick: (() -> Unit)?, end: @Composable RowScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).heightIn(min = if (desktop) 52.dp else 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Nadi2Icon(icon, if (desktop) 18.dp else 22.dp, colors.mutedForeground)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = if (desktop) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (online != null) Box(Modifier.size(7.dp).clip(CircleShape).background(if (online) colors.workingDot else colors.faintForeground))
                Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (warning != null) Text(warning, color = colors.warning, style = Nadi2Theme.type.caption)
        }
        end()
    }
}

@Composable
private fun RowMenu(name: String, items: List<MenuItem>) {
    if (items.isEmpty()) return
    val menus = LocalMenuHost.current
    val label = stringResource(Res.string.devices_more, name)
    var anchor by remember { mutableStateOf(Rect.Zero) }
    Nadi2IconButton(
        Nadi2Icons.Ellipsis, label, { menus.open(MenuRequest(label, items, anchor)) }, Modifier.onGloballyPositioned { anchor = it.boundsInRoot() },
        tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = 28.dp, square = true,
    )
}

/** The page of one of the person's devices: whether it is the default, and its bots. */
@Composable
internal fun DevicePage(device: PairedDevice, state: ComputersState, search: TextFieldState, actions: DevicesActions) {
    val desktop = Nadi2Theme.isDesktop
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        FailedLine(state)
        if (device.kind == DeviceKind.COMPUTER) {
            val default = stringResource(Res.string.devices_default)
            val detail = stringResource(Res.string.devices_default_detail)
            // It goes off when another becomes the default.
            SettingsSection(null) { row(default, subtitle = detail, trailing = SettingsTrailing.Switch(device.isDefault, enabled = !device.isDefault && !state.busy) { if (it) actions.onDefault(device) }) }
            if (actions.canSetBots) BotAccessPart(state, search, actions)
        }
        if (!desktop) {
            val remove = stringResource(
                when (device.kind) {
                    DeviceKind.COMPUTER -> Res.string.devices_remove
                    DeviceKind.BROWSER -> Res.string.devices_remove_browser
                    DeviceKind.PHONE -> Res.string.devices_remove_phone
                },
            )
            val red = Nadi2Theme.colors.destructive
            SettingsSection(null) { row(remove, titleColor = red, onClick = { actions.onRemove(device) }) }
        }
    }
}

@Composable
private fun BotAccessPart(state: ComputersState, search: TextFieldState, actions: DevicesActions) {
    val open = state.open ?: return
    val draft = open.bots
    if (open.failed) return RetryLine(stringResource(Res.string.devices_access_failed), actions.onRetry)
    if (draft == null) return Spinner()
    val asked = search.text.toString().trim()
    val shown = draft.bots.filter { it.name.contains(asked, ignoreCase = true) }
    val none = stringResource(if (draft.bots.isEmpty()) Res.string.devices_access_none else Res.string.devices_access_no_match)
    val placeholder = stringResource(Res.string.devices_access_search)
    val searches = draft.bots.size > MANY || Nadi2Theme.isDesktop && draft.bots.isNotEmpty()
    SettingsSection(stringResource(Res.string.devices_access), footer = stringResource(Res.string.devices_access_footer)) {
        if (searches) custom { Box(Modifier.padding(12.dp)) { SearchField(search, placeholder = placeholder) } }
        if (shown.isEmpty()) row(none)
        for (bot in shown) custom { AccessRow(bot, draft, state.busy) { actions.onAccess(bot, it) } }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
        if (draft.dirty) Text(stringResource(Res.string.devices_access_unsaved), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Nadi2Button(
            stringResource(Res.string.devices_access_save), actions.onSave, if (Nadi2Theme.isDesktop) Modifier else Modifier.weight(1f),
            enabled = draft.dirty && !state.busy, busy = state.busy, height = if (Nadi2Theme.isDesktop) null else 46.dp,
        )
    }
}

/** From this many bots on a phone offers the search, which a computer always has. */
private const val MANY = 8

/** Room for the longest choice, also in Malay. */
private val ACCESS_WIDTH = 176.dp

@Composable
private fun AccessRow(bot: DeviceBot, draft: BotAccessDraft, busy: Boolean, onChoose: (BotAccessMode) -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val mode = draft.mode(bot)
    val names = BotAccessMode.entries.associateWith { stringResource(it.title()) }
    var choosing by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !busy, role = Role.DropdownList) { choosing = true }
            .heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BotAvatar(bot.color, bot.botId, if (desktop) 28.dp else 34.dp)
        Column(Modifier.weight(1f)) {
            Text(bot.name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (draft.severalSpaces) Text(bot.spaceName, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val shape = RoundedCornerShape(8.dp)
        Box { Row(
            (if (desktop) Modifier.width(ACCESS_WIDTH).height(30.dp).clip(shape).border(1.dp, colors.input, shape).padding(start = 10.dp, end = 8.dp) else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                names.getValue(mode), if (desktop) Modifier.weight(1f) else Modifier,
                color = when (mode) {
                    BotAccessMode.ALLOW -> colors.success
                    BotAccessMode.ASK -> if (desktop) colors.foreground else colors.mutedForeground
                    BotAccessMode.NEVER -> colors.destructive
                },
                style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Nadi2Icon(if (desktop) Nadi2Icons.ChevronDown else Nadi2Icons.ChevronsUpDown, 14.dp, colors.faintForeground)
        }
        Nadi2Dropdown(choosing, { choosing = false }, minWidth = if (desktop) ACCESS_WIDTH else 230.dp) {
            for (choice in BotAccessMode.entries) DropdownChoice(names.getValue(choice), checked = choice == mode, picks = true) {
                choosing = false
                onChoose(choice)
            }
        } }
    }
}

private fun BotAccessMode.title() = when (this) {
    BotAccessMode.ALLOW -> Res.string.devices_access_allow
    BotAccessMode.ASK -> Res.string.devices_access_ask
    BotAccessMode.NEVER -> Res.string.devices_access_never
}

/** A hosted computer on a phone, which has no menu in its row. */
@Composable
internal fun CloudPage(computer: CloudComputer, state: ComputersState, actions: DevicesActions) {
    val labels = listOf(Res.string.cloud_state, Res.string.cloud_size, Res.string.cloud_files, Res.string.cloud_bots).map { stringResource(it) }
    val status = stringResource(computer.stateName())
    val size = computer.size?.let { machineText(it) }
    val files = computer.savedBytes?.takeIf { it > 0 }?.let(::formatSize) ?: stringResource(Res.string.cloud_no_files)
    val bots = computer.bots.joinToString(", ") { it.name }.ifEmpty { stringResource(Res.string.cloud_unused) }
    val footer = when {
        !computer.canManage -> stringResource(Res.string.cloud_owner_only)
        else -> computer.busyBotName?.let { stringResource(Res.string.cloud_busy, it) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        FailedLine(state)
        SettingsSection(null, footer = footer) {
            row(labels[0], trailing = SettingsTrailing.Value(status))
            if (size != null) row(labels[1], trailing = SettingsTrailing.Value(size))
            row(labels[2], trailing = SettingsTrailing.Value(files))
            row(labels[3], subtitle = bots)
        }
        val resize = stringResource(Res.string.cloud_resize_menu)
        val reset = stringResource(Res.string.cloud_reset_menu)
        val delete = stringResource(Res.string.cloud_delete_menu)
        val red = Nadi2Theme.colors.destructive
        if (computer.canResize || computer.canReset || computer.canDelete) SettingsSection(null) {
            if (computer.canResize) row(resize, onClick = { actions.onCloud(CloudQuestion(ComputersChange.RESIZE, computer)) })
            if (computer.canReset) row(reset, onClick = { actions.onCloud(CloudQuestion(ComputersChange.RESET, computer)) })
            if (computer.canDelete) row(delete, titleColor = red, onClick = { actions.onCloud(CloudQuestion(ComputersChange.DELETE, computer)) })
        }
    }
}

/** What is asked before a hosted computer changes, in words that say what is lost. */
@Composable
internal fun CloudQuestionDialog(question: CloudQuestion, pricing: ComputerPricing?, busy: Boolean, onResize: (MachineSize, now: Boolean) -> Unit, onReset: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val computer = question.computer
    val name = cloudName(computer)
    val working = computer.busyBotName?.let { stringResource(Res.string.cloud_busy, it) }
    Nadi2Dialog(onDismiss) {
        when (question.change) {
            ComputersChange.RESET -> ConfirmContent(
                stringResource(Res.string.cloud_reset_title, name), listOfNotNull(stringResource(Res.string.cloud_reset_text), working).joinToString(" "), stringResource(Res.string.cloud_reset_confirm),
                onConfirm = onReset, onDismiss = onDismiss, destructive = true, busy = busy, confirmEnabled = working == null,
            )
            ComputersChange.DELETE -> ConfirmContent(
                stringResource(Res.string.cloud_delete_title, name),
                listOfNotNull(
                    stringResource(Res.string.cloud_delete_text),
                    computer.bots.takeIf { it.isNotEmpty() }?.let { bots -> stringResource(Res.string.cloud_delete_bots, bots.joinToString(", ") { it.name }) },
                    stringResource(Res.string.cloud_delete_safe), working,
                ).joinToString("\n\n"),
                stringResource(Res.string.cloud_delete_confirm), onConfirm = onDelete, onDismiss = onDismiss, destructive = true, busy = busy, confirmEnabled = working == null,
            )
            else -> ResizeContent(computer, pricing, name, working, busy, onResize, onDismiss)
        }
    }
}

@Composable
private fun ResizeContent(computer: CloudComputer, pricing: ComputerPricing?, name: String, working: String?, busy: Boolean, onResize: (MachineSize, now: Boolean) -> Unit, onDismiss: () -> Unit) {
    var size by remember { mutableStateOf(computer.configuredSize) }
    val names = computer.enabledSizes.associateWith { machineText(it) }
    ConfirmContent(
        stringResource(Res.string.cloud_resize_title, name), stringResource(Res.string.cloud_resize_text),
        stringResource(if (computer.hasMachine) Res.string.cloud_resize_next else Res.string.cloud_resize_save),
        onConfirm = { size?.let { onResize(it, false) } }, onDismiss = onDismiss, busy = busy, confirmEnabled = size != computer.configuredSize,
    ) {
        // On a small phone or with large text this scrolls, so that the buttons under it stay in sight.
        Column(Modifier.padding(top = 14.dp).weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            pricing?.promo?.let { ComputerPromoLine(it) }
            SettingsSection(null) {
                for (choice in computer.enabledSizes) {
                    val price = pricing?.hourOf(choice)
                    choice(names.getValue(choice), selected = choice == size, value = price?.let { { ComputerPrice(it) } }) { size = choice }
                }
            }
            if (computer.hasMachine) {
                Nadi2Button(stringResource(Res.string.cloud_resize_now), { size?.let { onResize(it, true) } }, Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY, enabled = !busy && working == null && size != null && size != computer.startedSize)
                if (working != null) Text(working, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
        }
    }
}

/** The change that did not go through. */
@Composable
private fun FailedLine(state: ComputersState) {
    val failed = state.failed ?: return
    Text(
        stringResource(
            when (failed.change) {
                ComputersChange.REMOVE -> Res.string.devices_failed_remove
                ComputersChange.MAKE_DEFAULT -> Res.string.devices_failed_default
                ComputersChange.SAVE_ACCESS -> Res.string.devices_failed_access
                ComputersChange.RESIZE -> Res.string.cloud_failed_resize
                ComputersChange.RESET -> Res.string.cloud_failed_reset
                ComputersChange.DELETE -> Res.string.cloud_failed_delete
            },
        ),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.secondary,
    )
}
