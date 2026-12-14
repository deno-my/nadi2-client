package com.nadi2.client.desktop.demo

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.JavaLocalPreferences
import com.nadi2.client.desktop.NativeWindowChrome
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.onWindowKey
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.Nadi2App
import java.util.prefs.Preferences

/**
 * The real desktop app in a window, signed in to [FakeNadi2Server] with the screenshot harness's
 * made-up bots and group. No network, no real account, and the session lives in memory only.
 *
 * Preferences (theme, open sidebar, pane widths) are in memory too, unless NADI2_DEMO_PREFS_NODE
 * names a Java preferences node to keep them in, to try a restart. Use a node of its own, not the
 * real app's `com/nadi2/client`.
 *
 * Dev only: this file is in the test source set, so it is not in the app's classpath or in any
 * package built from it. Run: `./gradlew :apps:desktop:runDemo`
 */
fun main() {
    val server = FakeNadi2Server(showcase = true)
    val session = server.session(signedIn = true)
    println("Nadi2 demo: made-up data from an in-memory server, nothing goes over the network.")
    val preferences = System.getenv("NADI2_DEMO_PREFS_NODE")?.takeIf { it.isNotBlank() }
        ?.let { JavaLocalPreferences(Preferences.userRoot().node(it)) }
        ?: InMemoryLocalPreferences()

    val commands = AppCommands()

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "${AppInfo.NAME} (demo data)",
            state = rememberWindowState(width = 1280.dp, height = 800.dp),
            onPreviewKeyEvent = commands::onWindowKey,
        ) {
            // Signing out shows the sign-in screen with the fake server's sign-in options.
            NativeWindowChrome { Nadi2App(session, browserSignInAvailable = false, preferences = preferences, commands = commands) }
        }
    }
}
