package com.nadi2.client.desktop.demo

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.window.application
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.JavaLocalPreferences
import com.nadi2.client.desktop.onLinks
import com.nadi2.client.desktop.MainWindow
import com.nadi2.client.desktop.menuBarIcon
import com.nadi2.client.ui.menu.AppMenuBar
import com.nadi2.client.ui.menu.MacMenuBarIcon
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SignInOptions
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeCredit
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.screenshots.FIRST_QUESTION
import com.nadi2.client.desktop.screenshots.LONG_QUESTION
import com.nadi2.client.desktop.screenshots.RICH_CHAT
import com.nadi2.client.desktop.screenshots.SECRET_SCREENS
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.data.update.MacUpdateSource
import com.nadi2.client.ui.PlanSale
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.desktop.TrayNotifier
import com.nadi2.client.desktop.macUpdates
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import kotlinx.coroutines.flow.MutableStateFlow
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.notify.MacNotifications
import com.nadi2.client.ui.toCommand
import java.io.File
import java.net.URI
import java.util.prefs.Preferences
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/**
 * The real desktop app in a window, signed in to [FakeNadi2Server] with the screenshot harness's
 * made-up bots and group. No network, no real account, and the session lives in memory only.
 *
 * Preferences (theme, open sidebar, pane widths) are in memory too, unless NADI2_DEMO_PREFS_NODE
 * names a Java preferences node to keep them in, to try a restart. Use a node of its own, not the
 * real app's `com/nadi2/client`.
 *
 * NADI2_DEMO_START=new starts signed out with a new account to make, `signin` with the usual one;
 * NADI2_DEMO_UNVERIFIED=true and NADI2_DEMO_ZONE=Asia/Tokyo bring up the notices about the account.
 *
 * NADI2_DEMO_PLAN gives it credit and a plan in a state [FakeCredit.planIn] names.
 * NADI2_DEMO_PACE is how many milliseconds each thing a bot does before it writes its reply takes.
 * NADI2_DEMO_THREAD=cards opens every chat with a long question and a permission that wait, and =rich with a table, pictures and other wide things.
 * It also takes the names of SECRET_SCREENS, such as =command and =apikey, for a chat that asks for that.
 * NADI2_DEMO_WRITES=between has a bot write the start of its reply between two of its tools.
 * NADI2_DEMO_SPACE is the space shown last on this device, such as one the person has since left.
 * NADI2_DEMO_UPLOADS=hold keeps every upload from ending.
 * NADI2_DEMO_LINK is a `nadi2://` link to open once the app is there, such as `nadi2://page?pageId=page-penang`.
 * NADI2_DEMO_SERVER is a real server on this computer to use in place of the made-up one, with NADI2_DEMO_TOKEN, an app token of a test account there.
 * NADI2_DEMO_STEPS names a file whose lines work the window, for screenshots (see [followSteps]).
 *
 * Dev only: this file is in the test source set, so it is not in the app's classpath or in any
 * package built from it. Run: `./gradlew :apps:desktop:runDemo`
 */
fun main() {
    System.setProperty("apple.awt.enableTemplateImages", "true")
    val server = FakeNadi2Server(showcase = true)
    server.heartbeats = true
    // `new` starts signed out, and whoever signs in has a new account; `signin` signs in to the usual one.
    val start = System.getenv("NADI2_DEMO_START")
    if (start == "new") {
        server.account = FakeAccount.new()
        server.thread = FIRST_QUESTION.json()
    }
    if (System.getenv("NADI2_DEMO_UNVERIFIED") == "true") server.account.verified = false
    System.getenv("NADI2_DEMO_ZONE")?.let { server.account.timeZone = it }
    System.getenv("NADI2_DEMO_PLAN")?.let { server.account.planWithCredit = FakeCredit.planIn(it) }
    (mapOf("cards" to LONG_QUESTION, "rich" to RICH_CHAT) + SECRET_SCREENS)[System.getenv("NADI2_DEMO_THREAD")]?.let {
        server.thread = it.json()
        server.oneThread = true
    }
    server.writesBetween = System.getenv("NADI2_DEMO_WRITES") == "between"
    server.holdsUploads = System.getenv("NADI2_DEMO_UPLOADS") == "hold"
    System.getenv("NADI2_DEMO_PACE")?.toLongOrNull()?.let { server.workPace = it }
    server.pages.onAsked = { path, body -> println("Page: $path $body") }
    val real = System.getenv("NADI2_DEMO_SERVER")?.takeIf { it.isNotBlank() }
    val session = if (real != null) sessionAt(real, System.getenv("NADI2_DEMO_TOKEN").orEmpty()) else server.session(signedIn = start == null)
    println(if (real != null) "Nadi Bot demo: the server at $real." else "Nadi Bot demo: made-up data from an in-memory server, nothing goes over the network.")
    val preferences = System.getenv("NADI2_DEMO_PREFS_NODE")?.takeIf { it.isNotBlank() }
        ?.let { JavaLocalPreferences(Preferences.userRoot().node(it)) }
        ?: InMemoryLocalPreferences()
    // `light` or `dark`, whatever the computer is set to.
    System.getenv("NADI2_DEMO_THEME")?.let { preferences.setString(AppSettingsStore.KEY_APPEARANCE, it) }
    System.getenv("NADI2_DEMO_SPACE")?.let { preferences.setString("spaces.shown", it) }
    // `en` or `ms`.
    System.getenv("NADI2_DEMO_LANGUAGE")?.let { preferences.setString(AppSettingsStore.KEY_LANGUAGE, it) }

    val commands = AppCommands()
    val window = MainWindow(preferences, commands)
    val unreadCount = MutableStateFlow(0)
    val tray = TrayNotifier { commands.send(AppCommand.OpenChat(it.botId, it.groupId, it.spaceId)) }
    val system = MacNotifications.ofThisApp(tray, onOpen = { commands.send(it.toCommand()) }) ?: tray
    // macOS draws the badge only on a packaged app that may notify, so it is also said here.
    val notifier = object : SystemNotifier by system {
        override fun badge(unread: Int) {
            println("Nadi Bot demo: $unread on the app icon.")
            unreadCount.value = unread
            system.badge(unread)
        }
    }

    // NADI2_DEMO_UPDATES is a feed on this computer, to try the updater in a packaged copy of the demo.
    // Nobody signed that copy, so an update of it only has to be signed for the same app.
    val updates = System.getenv("NADI2_DEMO_UPDATES")?.let { feed ->
        val bundle = MacUpdateSource.runningBundle() ?: return@let null
        val source = MacUpdateSource(feed, bundle, AppInfo.VERSION, File(bundle.parentFile, "cache"), requirement = "identifier \"${MacUpdateSource.idOf(bundle)}\"")
        macUpdates(preferences, busy = { false }, quit = window::quit, source = source)
    }

    val shell = AppShell()
    onLinks { link -> println("Link ${if (commands.openLink(link)) "opened" else "left alone"}: $link") }
    window.listen()
    application {
        window.onQuit = ::exitApplication
        window.Content("${AppInfo.NAME} (demo data)") {
            LaunchedEffect(Unit) { if (System.getenv("NADI2_DEMO_STEPS") != null) commands.commands.collect { println("Command: $it") } }
            LaunchedEffect(Unit) { System.getenv("NADI2_DEMO_STEPS")?.takeIf { it.isNotBlank() }?.let { followSteps(this@Content.window, File(it), notifier) } }
            LaunchedEffect(Unit) {
                val link = System.getenv("NADI2_DEMO_LINK") ?: return@LaunchedEffect
                delay(3.seconds)
                commands.openLink(link)
            }
            // Signing out shows the sign-in screen with the fake server's sign-in options.
            Nadi2App(session, browserSignInAvailable = false, social = DemoSocial, sale = PlanSale.Browser, preferences = preferences, notifications = AppNotifications(window.active, notifier), commands = commands, shell = shell, updates = updates, menu = {
                AppMenuBar(commands, window, updates)
                val count by unreadCount.collectAsState()
                MacMenuBarIcon(remember { menuBarIcon() }, shell, count, commands, window)
            })
        }
    }
}

/** Signed in with [token], which is kept in memory only. */
private fun sessionAt(server: String, token: String): SessionManager {
    val config = Nadi2Config.fromUserInput(server)
    check(URI(config.baseUrl).host == "127.0.0.1") { "Only a server on this computer" }
    val tokens = SessionTokenStore(InMemorySecureStore())
    return SessionManager(tokens, browser = { null }, defaultConfig = config).also {
        runBlocking {
            tokens.saveToken(config, token)
            it.restore()
        }
    }
}

/** Signs in at once, with no Apple and no Google. */
private object DemoSocial : SocialSignIn {
    override val providers = SocialProvider.entries.toSet()
    override suspend fun credential(provider: SocialProvider, options: SignInOptions) = Nadi2Result.Success<SocialCredential?>(SocialCredential.Apple("made-up", "made-up", null))
}
