package com.nadi2.client.ui.computers

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.computers.AWAKE_HOURS
import com.nadi2.client.data.computers.Awake
import com.nadi2.client.data.computers.BotComputerState
import com.nadi2.client.data.computers.ComputerStatus
import com.nadi2.client.data.computers.ComputerState
import com.nadi2.client.ui.ProfileSectionLabel
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.botpc_asleep
import com.nadi2.client.ui.resources.botpc_awake
import com.nadi2.client.ui.resources.botpc_awake_auto
import com.nadi2.client.ui.resources.botpc_awake_footer
import com.nadi2.client.ui.resources.botpc_awake_hours
import com.nadi2.client.ui.resources.botpc_erase
import com.nadi2.client.ui.resources.botpc_error
import com.nadi2.client.ui.resources.botpc_hand_back
import com.nadi2.client.ui.resources.botpc_in_control
import com.nadi2.client.ui.resources.botpc_key_down
import com.nadi2.client.ui.resources.botpc_key_left
import com.nadi2.client.ui.resources.botpc_key_right
import com.nadi2.client.ui.resources.botpc_key_up
import com.nadi2.client.ui.resources.botpc_keyboard
import com.nadi2.client.ui.resources.botpc_label
import com.nadi2.client.ui.resources.botpc_name
import com.nadi2.client.ui.resources.botpc_needs_you
import com.nadi2.client.ui.resources.botpc_restart
import com.nadi2.client.ui.resources.botpc_restore
import com.nadi2.client.ui.resources.botpc_running
import com.nadi2.client.ui.resources.botpc_screenshot
import com.nadi2.client.ui.resources.botpc_section
import com.nadi2.client.ui.resources.botpc_starting
import com.nadi2.client.ui.resources.botpc_stop
import com.nadi2.client.ui.resources.botpc_stopped
import com.nadi2.client.ui.resources.botpc_typed
import com.nadi2.client.ui.resources.botpc_working
import com.nadi2.client.ui.resources.botpc_zoom_in
import com.nadi2.client.ui.resources.botpc_zoom_out
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The way in on a phone: a row of the bot's profile with what its screen shows. */
@Composable
internal fun ComputerProfileRow(computers: BotComputers, bot: ChatRow) {
    val state by computers.of(bot).state.collectAsStateWithLifecycle()
    WatchComputer(computers, bot, screen = false)
    val colors = Nadi2Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        ProfileSectionLabel(stringResource(Res.string.botpc_section))
        SettingsSection(null) {
            custom {
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { computers.show(bot) }.padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val shape = RoundedCornerShape(8.dp)
                    val picture = computers.pictures[bot.id]?.takeIf { state.status?.state == ComputerState.RUNNING }
                    Box(Modifier.width(96.dp).aspectRatio(state.status?.screenShape ?: ComputerStatus.DEFAULT_SHAPE).clip(shape).background(colors.muted).border(1.dp, colors.border, shape), contentAlignment = Alignment.Center) {
                        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Nadi2Icon(Nadi2Icons.Monitor, 20.dp, colors.mutedForeground)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(Res.string.botpc_label), color = colors.foreground, style = Nadi2Theme.type.control)
                        val line = when (state.status?.state) {
                            null -> null
                            ComputerState.RUNNING -> if (state.status?.needsPerson == true) stringResource(Res.string.botpc_needs_you, bot.name) else stringResource(if (bot.working) Res.string.botpc_working else Res.string.botpc_running)
                            ComputerState.STARTING -> stringResource(Res.string.botpc_starting)
                            ComputerState.STOPPED -> stringResource(Res.string.botpc_stopped)
                            ComputerState.ASLEEP -> stringResource(Res.string.botpc_asleep)
                            ComputerState.FAILED -> stringResource(Res.string.botpc_error)
                        }
                        if (line != null) Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                    }
                    Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                }
            }
        }
    }
}

/** The computer on a phone: a page of its own, or its screen close up while the person controls it. */
@Composable
internal fun PhoneComputerPage(computers: BotComputers, bot: ChatRow) {
    val state by computers.of(bot).state.collectAsStateWithLifecycle()
    WatchComputer(computers, bot, screen = true)
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        if (state.controls) PhoneControl(computers, bot, state) else PhoneLook(computers, bot, state)
    }
}

@Composable
private fun PhoneLook(computers: BotComputers, bot: ChatRow, state: BotComputerState) {
    val colors = Nadi2Theme.colors
    val store = computers.of(bot)
    var asked by remember { mutableStateOf<Pair<RiskyChange, String>?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(NOTICE_MS)
        notice = null
    }
    val shot = rememberScreenshot(store) { notice = it }
    val shows = state.shows(computers.live)
    val choices = computerChoices(computers, bot, state) { change, id -> asked = change to id }
    TopBar(
        hairline = true,
        leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), computers::close, iconSize = 26.dp) },
        trailing = { if (shows == Shows.SCREEN) Nadi2IconButton(Nadi2Icons.Camera, stringResource(Res.string.botpc_screenshot), shot.take, enabled = !shot.taking) },
    ) { TopBarTitle(stringResource(Res.string.botpc_name, bot.name)) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DiskWarning(computers, bot, state)
        val shape = RoundedCornerShape(14.dp)
        if (shows == Shows.SCREEN) {
            BotScreen(computers, bot, state, Modifier.fillMaxWidth().aspectRatio(state.status?.screenShape ?: ComputerStatus.DEFAULT_SHAPE).clip(shape).border(1.dp, colors.border, shape))
        } else {
            Box(Modifier.fillMaxWidth().height(260.dp).clip(shape).background(colors.muted), contentAlignment = Alignment.Center) { NoScreen(shows, state, store, computers, choices.erase) }
        }
        (notice ?: failedText(state))?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.foreground, style = Nadi2Theme.type.secondary) }
        // Nothing can be done with it until the erase is over.
        if (shows == Shows.ERASING) return@Column
        if (state.status?.state == ComputerState.RUNNING) BotAtWork(bot, state, botWork(computers, bot), Modifier.fillMaxWidth())
        if (computers.canTake(state)) Row { ControlButtons(computers, bot, state, Modifier.weight(1f), height = 50.dp) }
        choices.awake?.let { AwakeRow(it, store::keepAwake) }
        if (choices.stop != null || choices.restart != null || choices.restore != null) {
            val stop = stringResource(Res.string.botpc_stop)
            val restart = stringResource(Res.string.botpc_restart)
            val restore = stringResource(Res.string.botpc_restore)
            SettingsSection(null) {
                choices.stop?.let { row(stop, icon = Nadi2Icons.Square, onClick = it) }
                choices.restart?.let { row(restart, icon = Nadi2Icons.RotateCcw, onClick = it) }
                choices.restore?.let { row(restore, icon = Nadi2Icons.History, onClick = it) }
            }
        }
        choices.erase?.let { ask ->
            val erase = stringResource(Res.string.botpc_erase)
            SettingsSection(null) { row(erase, icon = Nadi2Icons.Eraser, titleColor = colors.destructive, iconTint = colors.destructive, onClick = ask) }
        }
    }
    RiskyQuestion(asked, state, store) { asked = null }
}

@Composable
private fun AwakeRow(awake: Awake, onAwake: (Int) -> Unit) {
    val menus = LocalMenuHost.current
    val title = stringResource(Res.string.botpc_awake)
    val value = awakeText(awake)
    val items = listOf(MenuItem(stringResource(Res.string.botpc_awake_auto), checked = awake == Awake.Automatic) { onAwake(0) }) +
        AWAKE_HOURS.mapIndexed { i, hours -> MenuItem(pluralStringResource(Res.plurals.botpc_awake_hours, hours, hours), startsGroup = i == 0) { onAwake(hours) } }
    var anchor by remember { mutableStateOf(Rect.Zero) }
    SettingsSection(null, Modifier.onGloballyPositioned { anchor = it.boundsInRoot() }, footer = stringResource(Res.string.botpc_awake_footer)) {
        row(title, icon = Nadi2Icons.Sun, trailing = SettingsTrailing.ValueChevron(value), onClick = { menus.open(MenuRequest(title, items, anchor)) })
    }
}

/** The person at the bot's computer: its screen close up, what the bot asked, and the keys a phone has not. */
@Composable
private fun ColumnScope.PhoneControl(computers: BotComputers, bot: ChatRow, state: BotComputerState) {
    val colors = Nadi2Theme.colors
    val store = computers.of(bot)
    val keys = remember { ScreenKeys() }
    val magnifies = screenWebMagnifies || LocalScreenDrawing.current != null
    var closeUp by remember { mutableStateOf(magnifies) }
    val shape = state.status?.screenShape ?: ComputerStatus.DEFAULT_SHAPE
    TopBar(
        hairline = true,
        // The cross leaves the computer, which hands it back.
        leading = { Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.botpc_hand_back), { store.handBack() }) },
        trailing = {
            if (magnifies) Nadi2IconButton(if (closeUp) Nadi2Icons.ZoomOut else Nadi2Icons.ZoomIn, stringResource(if (closeUp) Res.string.botpc_zoom_out else Res.string.botpc_zoom_in), { closeUp = !closeUp })
        },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TopBarTitle(stringResource(Res.string.botpc_name, bot.name))
            Text(stringResource(Res.string.botpc_in_control), color = colors.mutedForeground, style = Nadi2Theme.type.footnote)
        }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(ScreenSurround), contentAlignment = Alignment.Center) {
        val shows = state.shows(computers.live)
        if (shows == Shows.SCREEN) {
            // Close up the screen is as high as its place, and wider than it.
            val scale = if (closeUp) (maxHeight / (maxWidth / shape)).coerceIn(1f, MAX_SCALE) else 1f
            BotScreen(computers, bot, state, if (closeUp) Modifier.fillMaxWidth().height(minOf(maxHeight, maxWidth * scale / shape)) else Modifier.fillMaxWidth().aspectRatio(shape), keys, scale)
        } else {
            Box(Modifier.fillMaxSize().background(colors.muted), contentAlignment = Alignment.Center) { NoScreen(shows, state, store, computers) }
        }
    }
    val asks = state.status?.needsPerson == true
    Column(Modifier.fillMaxWidth().background(colors.background).padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        failedText(state)?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.foreground, style = Nadi2Theme.type.secondary) }
        if (asks) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotAvatar(bot.color, bot.id, 34.dp, logo = bot.logoAvatar)
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.botpc_needs_you, bot.name), color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold))
                botWork(computers, bot).asked?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ControlButtons(computers, bot, state, Modifier.weight(1f), height = 46.dp) }
        KeyRow(keys, onTouched = store::touched)
    }
}

/** The screen close up is never blown up more than this. */
private const val MAX_SCALE = 3f

/** Opens the phone's keyboard, whose text goes to the computer, and has the keys it lacks. Ctrl goes with the next key. */
@Composable
private fun KeyRow(keys: ScreenKeys, onTouched: () -> Unit) {
    val colors = Nadi2Theme.colors
    var control by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { TextFieldState(BUFFER) }
    val touched by rememberUpdatedState(onTouched)
    LaunchedEffect(field, keys) {
        var before = BUFFER
        snapshotFlow { field.text.toString() }.collect { now ->
            if (now == before) return@collect
            val change = TypedChange.of(before, now)
            before = now
            keys.type(change, control)
            control = false
            touched()
            // The field never runs empty, or the keyboard's delete key would say nothing, and never grows long.
            if (now.length !in MIN_BUFFER..MAX_BUFFER) {
                before = BUFFER
                field.setTextAndPlaceCursorAtEnd(BUFFER)
            }
        }
    }
    val press = { key: ScreenKey ->
        keys.press(key, control)
        control = false
        onTouched()
    }
    Box(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        val typed = stringResource(Res.string.botpc_typed)
        BasicTextField(
            field, Modifier.size(1.dp).alpha(0f).focusRequester(focus).onFocusChanged { typing = it.isFocused }.semantics { contentDescription = typed },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeyCap(stringResource(Res.string.botpc_keyboard), Modifier.weight(1.4f), Nadi2Icons.Keyboard, 21, lit = typing) {
                if (typing) focusManager.clearFocus() else {
                    focus.requestFocus()
                    keyboard?.show()
                }
            }
            KeyCap("esc", Modifier.weight(1f)) { press(ScreenKey.ESCAPE) }
            KeyCap("tab", Modifier.weight(1f)) { press(ScreenKey.TAB) }
            KeyCap("ctrl", Modifier.weight(1f), lit = control) { control = !control }
            for ((key, icon, label) in listOf(
                Triple(ScreenKey.LEFT, Nadi2Icons.ChevronLeft, Res.string.botpc_key_left), Triple(ScreenKey.RIGHT, Nadi2Icons.ChevronRight, Res.string.botpc_key_right),
                Triple(ScreenKey.UP, Nadi2Icons.ChevronUp, Res.string.botpc_key_up), Triple(ScreenKey.DOWN, Nadi2Icons.ChevronDown, Res.string.botpc_key_down),
            )) KeyCap(stringResource(label), Modifier.weight(0.9f), icon, 18) { press(key) }
        }
    }
}

/** What the hidden field holds while nothing is typed: enough for the delete key to take from. */
private val BUFFER = " ".repeat(24)
private const val MIN_BUFFER = 8
private const val MAX_BUFFER = 160

@Composable
private fun KeyCap(label: String, modifier: Modifier, icon: ImageVector? = null, iconSize: Int = 18, lit: Boolean = false, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    Box(
        modifier.height(42.dp).clip(RoundedCornerShape(10.dp)).background(if (lit) colors.foreground else colors.secondary).clickable(role = Role.Button, onClick = onClick)
            .semantics {
                if (icon != null) contentDescription = label
                selected = lit
            },
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (lit) colors.background else colors.foreground
        if (icon != null) Nadi2Icon(icon, iconSize.dp, ink) else Text(label, color = ink, style = Nadi2Theme.type.secondary)
    }
}
