package com.nadi2.client.ui.computers

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.computers.AWAKE_HOURS
import com.nadi2.client.data.computers.Awake
import com.nadi2.client.data.computers.BotComputerState
import com.nadi2.client.data.computers.BotComputerStore
import com.nadi2.client.data.computers.ComputerAction
import com.nadi2.client.data.computers.ComputerState
import com.nadi2.client.data.computers.ScreenConnection
import com.nadi2.client.data.thread.ComputerRequest
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.workingLine
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.workingWords
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.botpc_again
import com.nadi2.client.ui.resources.botpc_asleep
import com.nadi2.client.ui.resources.botpc_awake
import com.nadi2.client.ui.resources.botpc_awake_auto
import com.nadi2.client.ui.resources.botpc_awake_hours
import com.nadi2.client.ui.resources.botpc_awake_note
import com.nadi2.client.ui.resources.botpc_awake_off
import com.nadi2.client.ui.resources.botpc_awake_until
import com.nadi2.client.ui.resources.botpc_busy
import com.nadi2.client.ui.resources.botpc_connecting
import com.nadi2.client.ui.resources.botpc_disk
import com.nadi2.client.ui.resources.botpc_disk_clean
import com.nadi2.client.ui.resources.botpc_disk_detail
import com.nadi2.client.ui.resources.botpc_disk_dismiss
import com.nadi2.client.ui.resources.botpc_disk_message
import com.nadi2.client.ui.resources.botpc_erase_again
import com.nadi2.client.ui.resources.botpc_erase_confirm
import com.nadi2.client.ui.resources.botpc_erase_in_use
import com.nadi2.client.ui.resources.botpc_erase_menu
import com.nadi2.client.ui.resources.botpc_erase_text
import com.nadi2.client.ui.resources.botpc_erase_title
import com.nadi2.client.ui.resources.botpc_erasing
import com.nadi2.client.ui.resources.botpc_erasing_detail
import com.nadi2.client.ui.resources.botpc_error
import com.nadi2.client.ui.resources.botpc_error_detail
import com.nadi2.client.ui.resources.botpc_failed_awake
import com.nadi2.client.ui.resources.botpc_failed_back
import com.nadi2.client.ui.resources.botpc_failed_erase
import com.nadi2.client.ui.resources.botpc_failed_restart
import com.nadi2.client.ui.resources.botpc_failed_restore
import com.nadi2.client.ui.resources.botpc_failed_start
import com.nadi2.client.ui.resources.botpc_failed_stop
import com.nadi2.client.ui.resources.botpc_failed_take
import com.nadi2.client.ui.resources.botpc_half_erased
import com.nadi2.client.ui.resources.botpc_half_erased_detail
import com.nadi2.client.ui.resources.botpc_hand_back
import com.nadi2.client.ui.resources.botpc_in_control
import com.nadi2.client.ui.resources.botpc_load_failed
import com.nadi2.client.ui.resources.botpc_lost
import com.nadi2.client.ui.resources.botpc_lost_detail
import com.nadi2.client.ui.resources.botpc_needs_you
import com.nadi2.client.ui.resources.botpc_other_control
import com.nadi2.client.ui.resources.botpc_persons_own
import com.nadi2.client.ui.resources.botpc_persons_own_detail
import com.nadi2.client.ui.resources.botpc_reconnect
import com.nadi2.client.ui.resources.botpc_resting
import com.nadi2.client.ui.resources.botpc_restart
import com.nadi2.client.ui.resources.botpc_restart_menu
import com.nadi2.client.ui.resources.botpc_restart_text
import com.nadi2.client.ui.resources.botpc_restart_title
import com.nadi2.client.ui.resources.botpc_restore_confirm
import com.nadi2.client.ui.resources.botpc_restore_menu
import com.nadi2.client.ui.resources.botpc_restore_text
import com.nadi2.client.ui.resources.botpc_restore_title
import com.nadi2.client.ui.resources.botpc_screen
import com.nadi2.client.ui.resources.botpc_screenshot_failed
import com.nadi2.client.ui.resources.botpc_start
import com.nadi2.client.ui.resources.botpc_starting
import com.nadi2.client.ui.resources.botpc_starting_detail
import com.nadi2.client.ui.resources.botpc_stop
import com.nadi2.client.ui.resources.botpc_stopped
import com.nadi2.client.ui.resources.botpc_stopped_detail
import com.nadi2.client.ui.resources.botpc_stopping
import com.nadi2.client.ui.resources.botpc_take
import com.nadi2.client.ui.resources.botpc_try_again
import com.nadi2.client.ui.resources.botpc_working
import com.nadi2.client.ui.resources.computer_answer_done
import com.nadi2.client.ui.resources.computer_answer_skip
import com.nadi2.client.ui.resources.run_error_computer_credit_title
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.tokenColor
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What is behind a screen that fills its place only in part, light or dark. */
internal val ScreenSurround = tokenColor("#17191C")

/** What the computer shows, as the state of it has it. Anything but the screen itself is said by [NoScreen]. */
internal enum class Shows { SCREEN, READING, UNREACHABLE, PERSONS_OWN, STARTING, STOPPING, STOPPED, FAILED, ERASING, HALF_ERASED, CONNECTING, AGAIN, LOST }

internal fun BotComputerState.shows(live: Boolean): Shows {
    val status = status ?: return if (doing == ComputerAction.ERASE) Shows.ERASING else if (unreachable) Shows.UNREACHABLE else Shows.READING
    return when {
        status.personsOwn -> Shows.PERSONS_OWN
        doing == ComputerAction.ERASE -> Shows.ERASING
        doing == ComputerAction.STOP -> Shows.STOPPING
        doing == ComputerAction.START || doing == ComputerAction.RESTART || doing == ComputerAction.TAKE_CONTROL && status.state != ComputerState.RUNNING -> Shows.STARTING
        status.state == ComputerState.STARTING -> Shows.STARTING
        status.state == ComputerState.FAILED -> if (halfErased) Shows.HALF_ERASED else Shows.FAILED
        status.state != ComputerState.RUNNING -> Shows.STOPPED
        !live && status.showsScreen -> Shows.SCREEN
        connection == ScreenConnection.LOST -> Shows.LOST
        connection == ScreenConnection.AGAIN -> Shows.AGAIN
        screen == null -> Shows.CONNECTING
        else -> Shows.SCREEN
    }
}

/** The bot's live screen, or its last picture where the app cannot show it live. */
@Composable
internal fun BotScreen(computers: BotComputers, bot: ChatRow, state: BotComputerState, modifier: Modifier = Modifier, keys: ScreenKeys? = null, scale: Float = 1f) {
    val store = computers.of(bot)
    val described = modifier.semantics { contentDescription = "" }
    val label = stringResource(Res.string.botpc_screen)
    val drawing = LocalScreenDrawing.current
    val address = state.screen
    if (address != null) {
        val frame = remember(address, state.load, state.controls, keys, scale) {
            ScreenFrame(address, state.load, state.controls, keys, scale, onSay = { store.pageSays(state.load, it) }, onTouched = store::touched)
        }
        val named = modifier.semantics { contentDescription = label }
        if (drawing != null) drawing(frame, named) else ScreenWeb(frame, named)
        return
    }
    val picture = computers.pictures[bot.id]
    if (picture != null) Image(picture, label, modifier, contentScale = ContentScale.Fit) else Box(described, contentAlignment = Alignment.Center) { Spinner() }
}

/** In place of the screen: why there is none, and what can be done about it. [onErase] asks before it erases; null where that cannot be done. */
@Composable
internal fun NoScreen(shows: Shows, state: BotComputerState, store: BotComputerStore, computers: BotComputers, onErase: (() -> Unit)? = null) {
    val desktop = Nadi2Theme.isDesktop
    val pill = !desktop
    when (shows) {
        Shows.SCREEN -> Unit
        Shows.READING -> Spinner()
        Shows.UNREACHABLE -> RetryLine(stringResource(Res.string.botpc_load_failed)) { computers.scope.launch { store.refresh() } }
        Shows.PERSONS_OWN -> Says(stringResource(Res.string.botpc_persons_own), stringResource(Res.string.botpc_persons_own_detail))
        Shows.STARTING -> Says(stringResource(Res.string.botpc_starting), stringResource(Res.string.botpc_starting_detail), busy = true)
        Shows.STOPPING -> Says(stringResource(Res.string.botpc_stopping), null, busy = true)
        Shows.STOPPED -> Says(stringResource(if (state.status?.state == ComputerState.ASLEEP) Res.string.botpc_asleep else Res.string.botpc_stopped), stringResource(Res.string.botpc_stopped_detail)) {
            Nadi2Button(stringResource(Res.string.botpc_start), store::start, icon = Nadi2Icons.Play, pill = pill, enabled = state.doing == null)
        }
        Shows.FAILED -> Says(stringResource(Res.string.botpc_error), stringResource(Res.string.botpc_error_detail)) {
            Nadi2Button(stringResource(Res.string.botpc_try_again), store::start, icon = Nadi2Icons.Play, pill = pill, enabled = state.doing == null)
        }
        Shows.ERASING -> Says(stringResource(Res.string.botpc_erasing), stringResource(Res.string.botpc_erasing_detail), busy = true)
        Shows.HALF_ERASED -> Says(stringResource(Res.string.botpc_half_erased), stringResource(Res.string.botpc_half_erased_detail), action = onErase?.let { erase ->
            { Nadi2Button(stringResource(Res.string.botpc_erase_again), erase, icon = Nadi2Icons.Eraser, pill = pill) }
        })
        Shows.CONNECTING -> Says(stringResource(Res.string.botpc_connecting), null, busy = true)
        Shows.AGAIN -> Says(stringResource(Res.string.botpc_again), null, busy = true)
        Shows.LOST -> Says(stringResource(Res.string.botpc_lost), stringResource(Res.string.botpc_lost_detail)) {
            Nadi2Button(stringResource(Res.string.botpc_reconnect), store::reconnect, icon = Nadi2Icons.RefreshCw, pill = pill)
        }
    }
}

@Composable
private fun Says(title: String, detail: String?, busy: Boolean = false, action: (@Composable () -> Unit)? = null) {
    val colors = Nadi2Theme.colors
    Column(Modifier.widthIn(max = 300.dp).padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        if (busy) Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { BusyIcon(24.dp, colors.mutedForeground) } else Nadi2Icon(Nadi2Icons.Monitor, 28.dp, colors.mutedForeground)
        Spacer(Modifier.height(12.dp))
        Text(title, color = colors.foreground, style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
        if (detail != null) {
            Spacer(Modifier.height(4.dp))
            Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

/** What the bot is doing, from its open chat: whether it works, and on what. */
internal class BotWork(val working: Boolean, val line: String?, /** What it asked the person to do on the computer. */ val asked: String?)

@Composable
internal fun botWork(computers: BotComputers, bot: ChatRow): BotWork {
    val thread = computers.chatOf(bot)?.state?.collectAsState()?.value ?: return BotWork(bot.working, null, null)
    val runs = thread.runs.filter { it.botId == bot.id }
    val asked = remember(thread.messages) {
        thread.messages.asReversed().firstNotNullOfOrNull { message -> message.parts.firstNotNullOfOrNull { (it as? MessagePart.Computer)?.takeIf { card -> card.request == ComputerRequest.WAITING } } }?.text?.trim()?.ifEmpty { null }
    }
    val line = if (runs.isEmpty()) null else workingLine(runs, streamed = false)?.let { workingWords(it) }
    return BotWork(bot.working || runs.isNotEmpty(), line, asked)
}

/** How [bot] and its computer stand, in a few words. */
@Composable
private fun standing(bot: ChatRow, state: BotComputerState, work: BotWork): String {
    val status = state.status
    val busyBot = status?.busyBot
    return when {
        status?.needsPerson == true -> stringResource(Res.string.botpc_needs_you, bot.name)
        state.controls -> stringResource(Res.string.botpc_in_control)
        status?.controlledByOther == true -> stringResource(Res.string.botpc_other_control)
        work.working -> stringResource(Res.string.botpc_working)
        busyBot != null -> stringResource(Res.string.botpc_busy, busyBot)
        else -> stringResource(Res.string.botpc_resting)
    }
}

/** The same in one line, with what the bot asks for or is doing. */
@Composable
internal fun standingLine(bot: ChatRow, state: BotComputerState, work: BotWork): String {
    val said = standing(bot, state, work)
    return when {
        state.status?.needsPerson == true -> listOfNotNull(said, work.asked).joinToString(". ")
        work.working && !state.controls && state.status?.controlledByOther != true -> work.line ?: said
        else -> said
    }
}

/** The bot, and how it and its computer stand. */
@Composable
internal fun BotAtWork(bot: ChatRow, state: BotComputerState, work: BotWork, modifier: Modifier = Modifier, avatar: Dp = if (Nadi2Theme.isDesktop) 30.dp else 40.dp) {
    val colors = Nadi2Theme.colors
    val asks = state.status?.needsPerson == true
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BotAvatar(bot.color, bot.id, avatar, working = work.working && !asks && !state.controls, logo = bot.logoAvatar)
        Column(Modifier.weight(1f, fill = false)) {
            Text(standing(bot, state, work), color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = if (asks) work.asked else work.line.takeIf { work.working && !state.controls }
            if (line != null) Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = if (asks) 3 else 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Take control, or what ends it: an answer to the bot that asked, or handing it back. */
@Composable
internal fun RowScope.ControlButtons(computers: BotComputers, bot: ChatRow, state: BotComputerState, modifier: Modifier = Modifier, height: Dp? = null) {
    val store = computers.of(bot)
    val free = state.doing == null
    if (state.controls) {
        if (state.status?.needsPerson == true) {
            Nadi2Button(stringResource(Res.string.computer_answer_skip), { store.handBack(skipped = true) { computers.back() } }, modifier, variant = ButtonVariant.SECONDARY, enabled = free, height = height)
            Nadi2Button(stringResource(Res.string.computer_answer_done), { store.handBack(skipped = false) { computers.back() } }, modifier, enabled = free, height = height)
        } else {
            Nadi2Button(stringResource(Res.string.botpc_hand_back), { store.handBack() }, modifier, enabled = free, height = height)
        }
        return
    }
    if (!computers.canTake(state)) return
    Nadi2Button(stringResource(Res.string.botpc_take), store::takeControl, modifier, enabled = free, height = height, busy = state.doing == ComputerAction.TAKE_CONTROL)
}

/** Control can be taken here: the server allows it, and this app can show the screen to use. */
internal fun BotComputers.canTake(state: BotComputerState): Boolean =
    canControl && live && state.status?.let { it.state == ComputerState.RUNNING && !it.personsOwn && !it.controlledByOther } == true

/** The computer's disk is nearly full: the bot can be asked to make room. */
@Composable
internal fun DiskCard(percent: Int, onCleanUp: (() -> Unit)?, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(if (desktop) 12.dp else 16.dp)).background(colors.background)) {
        Column(Modifier.fillMaxWidth().background(colors.warning.copy(alpha = 0.11f)).padding(if (desktop) 12.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Nadi2Icon(Nadi2Icons.HardDrive, if (desktop) 16.dp else 20.dp, colors.warning, Modifier.padding(top = 1.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(Res.string.botpc_disk, percent), color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
                    if (onCleanUp != null) Text(stringResource(Res.string.botpc_disk_detail), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                }
            }
            Row(Modifier.padding(start = if (desktop) 26.dp else 30.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onCleanUp != null) Nadi2Button(stringResource(Res.string.botpc_disk_clean), onCleanUp, size = ButtonSize.SMALL)
                Nadi2Button(stringResource(Res.string.botpc_disk_dismiss), onDismiss, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
            }
        }
    }
}

/** [DiskCard] for the computer of [bot], while its disk is nearly full. */
@Composable
internal fun DiskWarning(computers: BotComputers, bot: ChatRow, state: BotComputerState) {
    val percent = state.status?.diskFullPercent ?: return
    val store = computers.of(bot)
    val chat = computers.chatOf(bot)
    val request = stringResource(Res.string.botpc_disk_message)
    DiskCard(percent, onCleanUp = chat?.let { { if (it.send(request)) store.dismissDiskWarning() } }, onDismiss = store::dismissDiskWarning)
}

/** The line for a change that did not go through; null when there is none. */
@Composable
internal fun failedText(state: BotComputerState): String? {
    val failed = state.failed ?: return null
    return stringResource(
        when (failed.action) {
            ComputerAction.START -> if (failed.error.message.orEmpty().contains("credit", ignoreCase = true)) Res.string.run_error_computer_credit_title else Res.string.botpc_failed_start
            ComputerAction.STOP -> Res.string.botpc_failed_stop
            ComputerAction.TAKE_CONTROL -> Res.string.botpc_failed_take
            ComputerAction.HAND_BACK -> Res.string.botpc_failed_back
            ComputerAction.KEEP_AWAKE -> Res.string.botpc_failed_awake
            ComputerAction.RESTART -> Res.string.botpc_failed_restart
            ComputerAction.RESTORE -> Res.string.botpc_failed_restore
            ComputerAction.ERASE -> if (failed.inUse) Res.string.botpc_erase_in_use else Res.string.botpc_failed_erase
        },
    )
}

/** What the computer's menu can do now. Null parts are not offered. */
internal class ComputerChoices(val awake: Awake?, val stop: (() -> Unit)?, val restart: (() -> Unit)?, val restore: (() -> Unit)?, val erase: (() -> Unit)? = null) {
    val any: Boolean get() = awake != null || stop != null || restart != null || restore != null || erase != null
}

/** The question before something that loses work, about the computer it was asked of. */
internal enum class RiskyChange { RESTART, RESTORE, ERASE }

@Composable
internal fun computerChoices(computers: BotComputers, bot: ChatRow, state: BotComputerState, onAsk: (RiskyChange, computerId: String) -> Unit): ComputerChoices {
    val status = state.status
    val store = computers.of(bot)
    val routes = computers.routes
    val id = status?.computerId
    val free = state.doing == null
    return ComputerChoices(
        awake = status?.awake?.takeIf { ServerRoute.COMPUTER_KEEP_AWAKE in routes && it != Awake.Unavailable && id != null && !status.personsOwn && free },
        stop = if (free && status != null && !status.personsOwn && !status.controlledByOther && status.state == ComputerState.RUNNING) store::stop else null,
        restart = if (free && id != null && status.canRestart && ServerRoute.COMPUTER_RESTART in routes) ({ onAsk(RiskyChange.RESTART, id) }) else null,
        // After an erase that stopped part way the save may be gone.
        restore = if (free && id != null && status.canRestore && !state.halfErased && ServerRoute.COMPUTER_RESTORE in routes) ({ onAsk(RiskyChange.RESTORE, id) }) else null,
        erase = if (free && id != null && status.canErase && ServerRoute.ERASE_COMPUTER in routes) ({ onAsk(RiskyChange.ERASE, id) }) else null,
    )
}

/** [choices] as a menu, under the [first] ones. */
@Composable
internal fun computerMenu(choices: ComputerChoices, first: List<MenuItem> = emptyList(), onAwake: (hours: Int) -> Unit): List<MenuItem> {
    val awake = choices.awake
    val items = first.toMutableList()
    if (awake != null) items += MenuItem(
        stringResource(Res.string.botpc_awake), Nadi2Icons.Sun, detail = awakeText(awake), startsGroup = items.isNotEmpty(),
        children = listOf(MenuItem(stringResource(Res.string.botpc_awake_auto), checked = awake == Awake.Automatic) { onAwake(0) }) +
            AWAKE_HOURS.mapIndexed { i, hours -> MenuItem(pluralStringResource(Res.plurals.botpc_awake_hours, hours, hours), startsGroup = i == 0) { onAwake(hours) } },
        note = stringResource(Res.string.botpc_awake_note),
    )
    choices.stop?.let { items += MenuItem(stringResource(Res.string.botpc_stop), Nadi2Icons.Square, startsGroup = items.isNotEmpty(), onClick = it) }
    choices.restart?.let { items += MenuItem(stringResource(Res.string.botpc_restart_menu), Nadi2Icons.RotateCcw, startsGroup = choices.stop == null && items.isNotEmpty(), onClick = it) }
    choices.restore?.let { items += MenuItem(stringResource(Res.string.botpc_restore_menu), Nadi2Icons.History, startsGroup = choices.stop == null && choices.restart == null && items.isNotEmpty(), onClick = it) }
    choices.erase?.let { items += MenuItem(stringResource(Res.string.botpc_erase_menu), Nadi2Icons.Eraser, startsGroup = items.isNotEmpty(), destructive = true, onClick = it) }
    return items
}

/** "Off", or until when, with the day when it is not today. */
@Composable
internal fun awakeText(awake: Awake): String = when (awake) {
    is Awake.Until -> stringResource(Res.string.botpc_awake_until, untilText(awake.time))
    else -> stringResource(Res.string.botpc_awake_off)
}

@Composable
private fun untilText(at: Instant): String {
    val zone = TimeZone.currentSystemDefault()
    val then: LocalDateTime = at.toLocalDateTime(zone)
    val labels = chatTimeLabels()
    val today = Clock.System.now().toLocalDateTime(zone).date
    return if (then.date == today) labels.time(then.time) else "${labels.weekdayShort(then.date.dayOfWeek)} ${labels.time(then.time)}"
}

/** Restart, Restore and Erase ask first. The answer counts only for the computer the question was about. */
@Composable
internal fun RiskyQuestion(asked: Pair<RiskyChange, String>?, state: BotComputerState, store: BotComputerStore, onDone: () -> Unit) {
    val (change, computerId) = asked ?: return
    // It has another computer by now, or this one may no longer be erased.
    if (state.status?.computerId != computerId || change == RiskyChange.ERASE && state.status?.canErase != true) return LaunchedEffect(Unit) { onDone() }
    val (title, text, confirm) = when (change) {
        RiskyChange.RESTART -> Triple(Res.string.botpc_restart_title, Res.string.botpc_restart_text, Res.string.botpc_restart)
        RiskyChange.RESTORE -> Triple(Res.string.botpc_restore_title, Res.string.botpc_restore_text, Res.string.botpc_restore_confirm)
        RiskyChange.ERASE -> Triple(Res.string.botpc_erase_title, Res.string.botpc_erase_text, Res.string.botpc_erase_confirm)
    }
    ConfirmDialog(
        title = stringResource(title),
        message = stringResource(text),
        confirmLabel = stringResource(confirm),
        onConfirm = {
            onDone()
            when (change) {
                RiskyChange.RESTART -> store.restart(computerId)
                RiskyChange.RESTORE -> store.restore(computerId)
                RiskyChange.ERASE -> store.erase(computerId)
            }
        },
        onDismiss = onDone,
        destructive = true,
    )
}

/** Saves what the screen shows now: in a file on a computer, in Photos on a phone. */
@Composable
internal fun rememberScreenshot(store: BotComputerStore, onNotice: (String) -> Unit): Screenshot {
    val files = LocalChatFiles.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    val failed = stringResource(Res.string.botpc_screenshot_failed)
    val picture = !Nadi2Theme.isDesktop
    var taking by remember(store) { mutableStateOf(false) }
    return remember(store, files, actions, failed, picture, taking) {
        Screenshot(taking) {
            if (taking) return@Screenshot
            taking = true
            scope.launch {
                try {
                    val shot = (store.picture() as? Nadi2Result.Success)?.value
                    val name = shot?.let { screenshotName(Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()), it.extension) }
                    val path = shot?.let { files?.cache?.store(name!!, it.bytes) }
                    if (path == null || name == null) onNotice(failed)
                    else actions.save(path, name, picture) { result -> scope.launch { saveNotice(result, name)?.let(onNotice) } }
                } finally {
                    taking = false
                }
            }
        }
    }
}

internal class Screenshot(val taking: Boolean, val take: () -> Unit)

internal fun screenshotName(at: LocalDateTime, extension: String): String {
    fun two(n: Int) = n.toString().padStart(2, '0')
    return "screen-${at.year}-${two(at.month.ordinal + 1)}-${two(at.day)}-${two(at.hour)}-${two(at.minute)}-${two(at.second)}.$extension"
}
