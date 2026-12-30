package com.nadi2.client.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.nadi2.client.computer.host.MacBotComputer
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.NewsInFront
import com.nadi2.client.data.notify.PushNews
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.ui.menu.AppMenuBar
import com.nadi2.client.ui.menu.MacMenuBarIcon
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.notify.MacNotifications
import com.nadi2.client.ui.notify.png
import com.nadi2.client.ui.toCommand
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import androidx.compose.ui.window.application
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.KeyringSecureStore
import com.nadi2.client.data.auth.LoopbackBrowserAuthLauncher
import com.nadi2.client.data.prefs.JavaLocalPreferences
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.Nadi2Environment
import com.nadi2.client.ui.PlanSale
import com.nadi2.client.ui.calls.CallHost
import com.nadi2.client.ui.meetings.MeetingHost
import com.nadi2.client.ui.pointask.LocalPointAsk
import com.nadi2.client.ui.signin.DesktopSocialSignIn
import com.nadi2.client.ui.speech.LocalSystemSpeech
import java.awt.Desktop
import java.net.URI

/** The width in pixels of a bot's picture beside its news. */
private const val NEWS_PICTURE = 128

/** Where every build that people get starts. */
fun main() = start(development = false)

/** Starts the app. Only `src/devTools`, which no release holds, starts it for [development], with what is hidden from everybody else. */
fun start(development: Boolean) {
    // The tray icon is drawn as a shape; macOS then colours it to suit a light or dark menu bar.
    System.setProperty("apple.awt.enableTemplateImages", "true")
    val commands = AppCommands()
    val preferences = JavaLocalPreferences()
    val window = MainWindow(preferences, commands)
    val shell = AppShell()
    val open: (PushNews) -> Unit = { news ->
        window.show()
        commands.send(news.toCommand())
    }
    val tray = TrayNotifier { open(PushNews(it)) }
    val notifier = MacNotifications.ofThisApp(tray, picture = { alert -> shell.faceOf(alert.botId)?.let { face -> withContext(Dispatchers.Swing) { face.png(NEWS_PICTURE) } } }, onOpen = open) ?: tray
    val unreadCount = MutableStateFlow(0)
    // The count is on the Dock icon and beside the one in the menu bar.
    val counting = object : SystemNotifier by notifier {
        override fun badge(unread: Int) {
            unreadCount.value = unread
            notifier.badge(unread)
        }
    }
    // A packaged app names its own launcher; `./gradlew run` does not.
    val unpackaged = System.getProperty("jpackage.app-path") == null
    val browser = LoopbackBrowserAuthLauncher { url -> openInBrowser(url) }
    window.onQuit = { exitProcess(0) }
    val secrets = KeyringSecureStore.createOrNull() ?: InMemorySecureStore().also {
        System.err.println("Nadi Bot: no OS keyring found; your sign-in is kept only until the app quits.")
    }
    val helper = macHelper()
    var computer: MacBotComputer? = null
    var meetings: MeetingHost? = null
    var calls: CallHost? = null
    val updates = macUpdates(preferences, busy = { shell.busy || computer?.working == true || meetings?.meetings?.recording == true || calls?.goesOn == true }, quit = window::quit)
    val environment = Nadi2Environment(
        secureStore = secrets,
        // Sign-in returns to a loopback port, so it works the same in the packaged app, in
        // `./gradlew run`, and on every desktop system, with no URL scheme to register.
        browser = browser,
        browserSignInAvailable = unpackaged,
        canChangeServer = unpackaged,
        social = DesktopSocialSignIn(browser),
        sale = PlanSale.Browser,
        defaultConfig = serverFromEnvironment(),
        preferences = preferences,
        notifications = AppNotifications(window.active, counting, NewsInFront.OTHER_CHATS),
        commands = commands,
        shell = shell,
        updates = updates,
        computer = { session -> macComputer(session, secrets, preferences, helper, onQuestion = window::attend).also { computer = it } },
        meetings = { session -> MeetingHost.create(session).also { meetings = it } },
        calls = { session -> macCalls(session, development).also { calls = it } },
    )
    window.asksBeforeQuit = { quit -> meetings?.asksBefore(quit) == true }
    window.endsBeforeQuit = { quit -> calls?.endsBefore(quit) == true }

    onLinks { link -> if (commands.openLink(link)) window.show() }

    window.listen()
    val icon = menuBarIcon()
    val speech = macSpeech()
    // Not finished, so it is hidden (`POINT_AND_ASK`).
    val pointAsk = macPointAsk(preferences, environment.settings, shell, commands, window, helper) { computer }
    // Hidden as well (`LIVE_ASSIST`).
    val liveAssist = computer?.let { macLiveAssist(it, environment.settings, shell, window) }
    application {
        window.onQuit = ::exitApplication
        window.Content(AppInfo.NAME) {
            CompositionLocalProvider(LocalSystemSpeech provides speech, LocalPointAsk provides pointAsk) {
                Nadi2App(environment, menu = {
                    AppMenuBar(commands, window, updates)
                    val count by unreadCount.collectAsState()
                    MacMenuBarIcon(icon, shell, count, commands, window, pointAsk, liveAssist?.let { live -> { live.start() } })
                })
            }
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
