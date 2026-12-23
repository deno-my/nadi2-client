package com.nadi2.client.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.NewsInFront
import com.nadi2.client.data.notify.PushNews
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.AppMenuLabels
import com.nadi2.client.ui.notify.MacNotifications
import com.nadi2.client.ui.notify.png
import com.nadi2.client.ui.toCommand
import com.nadi2.client.ui.updates.UpdateMenuCheck
import com.nadi2.client.ui.updates.updateMenuLabel
import com.nadi2.client.data.update.UpdatePhase
import java.awt.Frame
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import javax.swing.SwingUtilities
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.KeyringSecureStore
import com.nadi2.client.data.auth.LoopbackBrowserAuthLauncher
import com.nadi2.client.data.prefs.JavaLocalPreferences
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.Nadi2Environment
import com.nadi2.client.ui.PlanSale
import com.nadi2.client.ui.signin.DesktopSocialSignIn
import java.awt.Desktop
import java.net.URI

/** The width in pixels of a bot's picture beside its news. */
private const val NEWS_PICTURE = 128

fun main() {
    // The tray icon is drawn as a shape; macOS then colours it to suit a light or dark menu bar.
    System.setProperty("apple.awt.enableTemplateImages", "true")
    val commands = AppCommands()
    // Focused while any window of the app is the active one; notifications wait for the background.
    val appActive = MutableStateFlow(true)
    var bringToFront: () -> Unit = {}
    val shell = AppShell()
    val open: (PushNews) -> Unit = { news ->
        bringToFront()
        commands.send(news.toCommand())
    }
    val tray = TrayNotifier { open(PushNews(it)) }
    val notifier = MacNotifications.ofThisApp(tray, picture = { alert -> shell.faceOf(alert.botId)?.let { face -> withContext(Dispatchers.Swing) { face.png(NEWS_PICTURE) } } }, onOpen = open) ?: tray
    // A packaged app names its own launcher; `./gradlew run` does not.
    val development = System.getProperty("jpackage.app-path") == null
    val browser = LoopbackBrowserAuthLauncher { url -> openInBrowser(url) }
    val preferences = JavaLocalPreferences()
    var quit: () -> Unit = { exitProcess(0) }
    val updates = macUpdates(preferences, shell, quit = { quit() })
    val environment = Nadi2Environment(
        secureStore = KeyringSecureStore.createOrNull() ?: InMemorySecureStore().also {
            System.err.println("Nadi Bot: no OS keyring found; your sign-in is kept only until the app quits.")
        },
        // Sign-in returns to a loopback port, so it works the same in the packaged app, in
        // `./gradlew run`, and on every desktop system, with no URL scheme to register.
        browser = browser,
        browserSignInAvailable = development,
        canChangeServer = development,
        social = DesktopSocialSignIn(browser),
        sale = PlanSale.Browser,
        defaultConfig = serverFromEnvironment(),
        preferences = preferences,
        notifications = AppNotifications(appActive, notifier, NewsInFront.OTHER_CHATS),
        commands = commands,
        shell = shell,
        updates = updates,
    )

    onLinks { link -> if (commands.openLink(link)) bringToFront() }

    val keys = WindowKeys(commands)
    application {
        quit = ::exitApplication
        Window(
            onCloseRequest = ::exitApplication,
            title = AppInfo.NAME,
            state = rememberWindowState(width = 1280.dp, height = 800.dp),
            onPreviewKeyEvent = keys::preview,
            onKeyEvent = keys::rest,
        ) {
            window.minimumSize = java.awt.Dimension(720, 480)
            DisposableEffect(window) {
                val focus = object : WindowFocusListener {
                    override fun windowGainedFocus(e: WindowEvent?) { appActive.value = true }
                    override fun windowLostFocus(e: WindowEvent?) { appActive.value = false }
                }
                window.addWindowFocusListener(focus)
                bringToFront = {
                    SwingUtilities.invokeLater {
                        if (window.extendedState and Frame.ICONIFIED != 0) window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
                        window.toFront()
                        window.requestFocus()
                    }
                }
                onDispose { window.removeWindowFocusListener(focus) }
            }
            NativeWindowChrome {
                Nadi2App(environment, menu = { labels -> AppMenuBar(labels, commands, updates) })
            }
        }
    }
}

/**
 * The menu bar, with the Mac's keyboard shortcuts: New Bot (Command-N), New Bot from Template, Find (Command-F),
 * Choose Model (Shift-Command-M), Next Thinking Level (Shift-Command-E), Settings
 * (Command-comma), and Show or Hide Sidebar (Control-Command-S). Sending is Return in
 * the message field, or Command-Return.
 */
@Composable
private fun FrameWindowScope.AppMenuBar(labels: AppMenuLabels, commands: AppCommands, updates: UpdateMenuCheck?) {
    MenuBar {
        Menu(labels.chats) {
            Item(labels.newChat, shortcut = KeyShortcut(Key.N, meta = true), onClick = { commands.send(AppCommand.New) })
            Item(labels.newFromTemplate, onClick = { commands.send(AppCommand.NewFromTemplate) })
            Item(labels.findInChat, shortcut = KeyShortcut(Key.F, meta = true), onClick = { commands.send(AppCommand.FindInChat) })
            Item(labels.searchChats, shortcut = KeyShortcut(Key.F, meta = true, shift = true), onClick = { commands.send(AppCommand.Search) })
            Separator()
            Item(labels.modelPicker, shortcut = KeyShortcut(Key.M, meta = true, shift = true), onClick = { commands.send(AppCommand.ModelPicker) })
            Item(labels.nextThinking, shortcut = KeyShortcut(Key.E, meta = true, shift = true), onClick = { commands.send(AppCommand.NextThinking) })
            Separator()
            if (updates != null && updates.updates.supported) {
                val update by updates.updates.state.collectAsState()
                Item(updateMenuLabel(update.phase), enabled = !update.downloading && update.phase != UpdatePhase.CHECKING && update.phase != UpdatePhase.INSTALLING, onClick = updates::check)
            }
            Item(labels.settings, shortcut = KeyShortcut(Key.Comma, meta = true), onClick = { commands.send(AppCommand.Settings) })
        }
        Menu(labels.view) {
            Item(labels.toggleSidebar, shortcut = KeyShortcut(Key.B, meta = true), onClick = { commands.send(AppCommand.ToggleSidebar) })
        }
    }
}

/** Hands [open] each `nadi2://` link macOS gives the app, and the one that started it. */
internal fun onLinks(open: (String) -> Unit) {
    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_URI)) return
    Desktop.getDesktop().setOpenURIHandler { event -> open(event.uri.toString()) }
}

/** `-Dnadi2.server=...` or `NADI2_SERVER`, for example http://127.0.0.1:3100; nadi.bot otherwise. */
private fun serverFromEnvironment(): Nadi2Config {
    val value = System.getProperty("nadi2.server") ?: System.getenv("NADI2_SERVER") ?: return Nadi2Config()
    return runCatching { Nadi2Config.fromUserInput(value) }.getOrElse {
        System.err.println("Nadi Bot: ignoring server \"$value\": ${it.message}")
        Nadi2Config()
    }
}

/**
 * Opens [url] in the system browser, or with the `BROWSER` command when it is set (the usual
 * convention for command-line tools; handy for running sign-in from a script).
 */
private fun openInBrowser(url: String): Boolean = runCatching {
    System.getenv("BROWSER")?.takeIf { it.isNotBlank() }?.let { command ->
        ProcessBuilder(command, url).inheritIO().start()
        return true
    }
    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) return false
    Desktop.getDesktop().browse(URI(url))
    true
}.getOrDefault(false)
