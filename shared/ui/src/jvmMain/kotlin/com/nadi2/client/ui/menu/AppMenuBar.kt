package com.nadi2.client.ui.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.update.UpdatePhase
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.notify.png
import com.nadi2.client.ui.onMac
import com.nadi2.client.ui.pointask.PointAsk
import com.nadi2.client.ui.pointask.PointAskState
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.updates.UpdateMenuCheck
import com.nadi2.client.ui.updates.updateMenuLabel
import java.awt.EventQueue
import java.awt.KeyboardFocusManager
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** What the menus do to the window itself. */
interface WindowActions {
    /** Shows the window again after it was closed, or brings it to the front. */
    fun show()

    fun close()

    fun minimize()

    /** Makes the window as large as the screen allows, or puts it back. */
    fun zoom()

    fun toggleFullScreen()

    /** Draws the app a step larger or smaller; 0 for its actual size. */
    fun scale(by: Int)

    fun quit()
}

/**
 * The menus of the menu bar, with the shortcuts of `macShortcut`: the window answers those keys
 * itself before a menu sees them, so an item here runs once. The app menu is `MacMenus.appMenu`'s.
 */
@Composable
fun FrameWindowScope.AppMenuBar(commands: AppCommands, window: WindowActions, updates: UpdateMenuCheck? = null) {
    val send: (AppCommand) -> () -> Unit = { command -> { commands.send(command) } }
    val updating = updates?.takeIf { it.updates.supported }
    val update = updating?.updates?.state?.collectAsState()?.value
    val updateLabel = update?.let { updateMenuLabel(it.phase) }
    val updateReady = update != null && !update.downloading && update.phase != UpdatePhase.CHECKING && update.phase != UpdatePhase.INSTALLING
    val check = {
        window.show()
        updating?.check()
        Unit
    }
    val name = AppInfo.NAME
    if (onMac) {
        val words = MacAppMenuWords(
            stringResource(Res.string.menu_about, name), stringResource(Res.string.menu_settings), stringResource(Res.string.menu_services),
            stringResource(Res.string.menu_hide, name), stringResource(Res.string.menu_hide_others), stringResource(Res.string.menu_show_all), stringResource(Res.string.menu_quit, name),
        )
        LaunchedEffect(words, updateLabel, updateReady) { MacMenus.appMenu(words, updateLabel?.let { MacMenuLine.Item(it, enabled = updateReady, run = check) }) }
    }
    MenuBar {
        Menu(stringResource(Res.string.menu_file)) {
            Item(stringResource(Res.string.menu_new), shortcut = KeyShortcut(Key.N, meta = true), onClick = send(AppCommand.New))
            Item(stringResource(Res.string.menu_new_from_template), onClick = send(AppCommand.NewFromTemplate))
            Separator()
            Item(stringResource(Res.string.menu_connect), shortcut = KeyShortcut(Key.A, meta = true, shift = true), onClick = send(AppCommand.ConnectApps))
            if (!onMac) {
                Separator()
                if (updateLabel != null) Item(updateLabel, enabled = updateReady, onClick = check)
                Item(stringResource(Res.string.menu_settings), shortcut = KeyShortcut(Key.Comma, meta = true), onClick = send(AppCommand.Settings))
                Item(stringResource(Res.string.menu_quit, name), onClick = window::quit)
            }
        }
        Menu(stringResource(Res.string.menu_edit)) {
            Item(stringResource(Res.string.menu_undo), shortcut = KeyShortcut(Key.Z, meta = true), onClick = { edit("undo:", KeyEvent.VK_Z) })
            Item(stringResource(Res.string.menu_redo), shortcut = KeyShortcut(Key.Z, meta = true, shift = true), onClick = { edit("redo:", KeyEvent.VK_Z, shift = true) })
            Separator()
            Item(stringResource(Res.string.menu_cut), shortcut = KeyShortcut(Key.X, meta = true), onClick = { edit("cut:", KeyEvent.VK_X) })
            Item(stringResource(Res.string.menu_copy), shortcut = KeyShortcut(Key.C, meta = true), onClick = { edit("copy:", KeyEvent.VK_C) })
            Item(stringResource(Res.string.menu_paste), shortcut = KeyShortcut(Key.V, meta = true), onClick = { edit("paste:", KeyEvent.VK_V) })
            // Every field of the app holds plain text, so this is Paste under its other key.
            Item(stringResource(Res.string.menu_paste_plain), shortcut = KeyShortcut(Key.V, meta = true, alt = true, shift = true), onClick = { edit("pasteAsPlainText:", KeyEvent.VK_V, fromKey = true) })
            Item(stringResource(Res.string.menu_delete), onClick = { edit("delete:", KeyEvent.VK_DELETE, command = false) })
            Item(stringResource(Res.string.menu_select_all), shortcut = KeyShortcut(Key.A, meta = true), onClick = { edit("selectAll:", KeyEvent.VK_A) })
            Separator()
            Item(stringResource(Res.string.menu_find), shortcut = KeyShortcut(Key.F, meta = true), onClick = send(AppCommand.FindInChat))
            Item(stringResource(Res.string.menu_search_bots), shortcut = KeyShortcut(Key.F, meta = true, shift = true), onClick = send(AppCommand.Search))
        }
        Menu(stringResource(Res.string.menu_view)) {
            Item(stringResource(Res.string.menu_sidebar), shortcut = KeyShortcut(Key.B, meta = true), onClick = send(AppCommand.ToggleSidebar))
            Item(stringResource(Res.string.menu_details), shortcut = KeyShortcut(Key.Comma, meta = true, shift = true), onClick = send(AppCommand.ChatDetails))
            Separator()
            Item(stringResource(Res.string.menu_model_picker), shortcut = KeyShortcut(Key.M, meta = true, shift = true), onClick = send(AppCommand.ModelPicker))
            Item(stringResource(Res.string.menu_next_thinking), shortcut = KeyShortcut(Key.E, meta = true, shift = true), onClick = send(AppCommand.NextThinking))
            Separator()
            Item(stringResource(Res.string.menu_actual_size), shortcut = KeyShortcut(Key.Zero, meta = true), onClick = { window.scale(0) })
            Item(stringResource(Res.string.menu_zoom_in), shortcut = KeyShortcut(Key.Plus, meta = true), onClick = { window.scale(1) })
            Item(stringResource(Res.string.menu_zoom_out), shortcut = KeyShortcut(Key.Minus, meta = true), onClick = { window.scale(-1) })
            Separator()
            Item(stringResource(Res.string.menu_full_screen), shortcut = KeyShortcut(Key.F, meta = true, ctrl = true), onClick = window::toggleFullScreen)
        }
        Menu(stringResource(Res.string.menu_go)) {
            Item(stringResource(Res.string.menu_back), shortcut = KeyShortcut(Key.LeftBracket, meta = true), onClick = send(AppCommand.Back))
            Item(stringResource(Res.string.menu_forward), shortcut = KeyShortcut(Key.RightBracket, meta = true), onClick = send(AppCommand.Forward))
            Separator()
            Item(stringResource(Res.string.menu_next_bot), shortcut = KeyShortcut(Key.Tab, ctrl = true), onClick = send(AppCommand.NextBot))
            Item(stringResource(Res.string.menu_previous_bot), shortcut = KeyShortcut(Key.Tab, ctrl = true, shift = true), onClick = send(AppCommand.PreviousBot))
            Separator()
            Item(stringResource(Res.string.menu_command_menu), shortcut = KeyShortcut(Key.K, meta = true), onClick = send(AppCommand.CommandMenu))
        }
        Menu(stringResource(Res.string.menu_window)) {
            Item(stringResource(Res.string.menu_minimize), shortcut = KeyShortcut(Key.M, meta = true), onClick = window::minimize)
            Item(stringResource(Res.string.menu_zoom), onClick = window::zoom)
            Item(stringResource(Res.string.menu_close), shortcut = KeyShortcut(Key.W, meta = true), onClick = window::close)
            Separator()
            Item(stringResource(Res.string.menu_front), onClick = window::show)
        }
        Menu(stringResource(Res.string.menu_help)) {
            Item(stringResource(Res.string.menu_shortcuts), shortcut = KeyShortcut(Key.Slash, meta = true), onClick = send(AppCommand.Shortcuts))
        }
    }
}

/** An Edit item is being passed on as its key, which must not find the item again. */
private var passingOn = false

/**
 * Does an Edit item chosen with the pointer, as its key does it in the field with the cursor. The
 * field has already had its turn when the key itself was pressed, so then there is nothing to do,
 * but for one ([fromKey]) that no field knows.
 */
private fun edit(selector: String, key: Int, shift: Boolean = false, command: Boolean = true, fromKey: Boolean = false) {
    if (passingOn || (!fromKey && EventQueue.getCurrentEvent() is KeyEvent)) return
    val focused = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner
    MacMenus.edit(selector) {
        val target = focused ?: return@edit
        val held = (if (command) InputEvent.META_DOWN_MASK else 0) or (if (shift) InputEvent.SHIFT_DOWN_MASK else 0)
        passingOn = true
        try {
            for (kind in listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED)) target.dispatchEvent(KeyEvent(target, kind, System.currentTimeMillis(), held, key, KeyEvent.CHAR_UNDEFINED))
        } finally {
            passingOn = false
        }
    }
}

/**
 * The app's icon in a Mac's menu bar: how many chats are [unread] beside it, and a menu with the
 * bots that wrote last. [icon] is a PNG for each scale of screen, of which only the shape counts.
 * [pointAsk] is in the menu when the person chose that, and [liveAssist] where there is one.
 */
@Composable
fun MacMenuBarIcon(icon: List<ByteArray>, shell: AppShell, unread: Int, commands: AppCommands, window: WindowActions, pointAsk: PointAsk? = null, liveAssist: (() -> Unit)? = null) {
    if (!onMac) return
    val recent by shell.recentBots.collectAsState()
    val heading = stringResource(Res.string.tray_recent)
    val open = stringResource(Res.string.tray_open, AppInfo.NAME)
    val settings = stringResource(Res.string.menu_settings)
    val quit = stringResource(Res.string.menu_quit, AppInfo.NAME)
    val bots = recent.orEmpty().map { it to stringResource(Res.string.tray_unread, it.name) }
    val pointing = pointAsk?.let { pointAskLine(it, it.state.collectAsState().value, stringResource(Res.string.pointask_title)) }
    val live = liveAssist?.let { MacMenuLine.Item(stringResource(Res.string.live_assist), run = it) }
    LaunchedEffect(icon, bots, recent == null, unread, open, pointing != null, live != null) {
        val faces = withContext(Dispatchers.Main) { bots.associate { (bot, _) -> bot.id to shell.faceOf(bot.id)?.png((MacMenus.PICTURE_POINTS * 2).toInt()) } }
        MacMenus.statusItem(
            icon,
            title = if (unread > MOST_SHOWN) "$MOST_SHOWN+" else if (unread > 0) unread.toString() else "",
            lines = buildList {
                if (bots.isNotEmpty()) {
                    add(MacMenuLine.Heading(heading))
                    for ((bot, spoken) in bots) add(
                        MacMenuLine.Item(bot.name, picture = faces[bot.id], marked = bot.unread, spoken = spoken.takeIf { bot.unread }) {
                            window.show()
                            commands.send(AppCommand.OpenChat(bot.id, null, bot.spaceId))
                        },
                    )
                    add(MacMenuLine.Separator)
                }
                pointing?.let(::add)
                live?.let(::add)
                add(MacMenuLine.Item(open, run = window::show))
                add(
                    MacMenuLine.Item(settings, key = ",", enabled = recent != null) {
                        window.show()
                        commands.send(AppCommand.Settings)
                    },
                )
                add(MacMenuLine.Separator)
                add(MacMenuLine.Item(quit, key = "q", run = window::quit))
            },
        )
    }
}

/** Point and Ask in the menu; null while it is off, or not wanted there. */
internal fun pointAskLine(pointAsk: PointAsk, state: PointAskState, title: String): MacMenuLine.Item? =
    if (state.on && state.inMenuBar) MacMenuLine.Item(title, run = pointAsk::begin) else null

private const val MOST_SHOWN = 99
