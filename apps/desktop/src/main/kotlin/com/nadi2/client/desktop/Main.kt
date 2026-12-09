package com.nadi2.client.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.DeepLinkBrowserAuthLauncher
import com.nadi2.client.data.auth.DeepLinkInbox
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.KeyringSecureStore
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.Nadi2Environment
import java.awt.Desktop
import java.net.URI

fun main(args: Array<String>) {
    val inbox = DeepLinkInbox()
    // macOS hands `nadi2://` links to a running app through this handler. It must be set before the
    // first window opens, or the link that launched the app is lost.
    val canReceiveLinks = Desktop.isDesktopSupported() &&
        Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_URI)
    if (canReceiveLinks) Desktop.getDesktop().setOpenURIHandler { event -> inbox.deliver(event.uri.toString()) }
    // Windows and Linux pass a link as an argument. Registering the scheme there is not done yet,
    // so this only helps when someone runs the app with a link by hand.
    args.firstOrNull { it.startsWith("nadi2:", ignoreCase = true) }?.let(inbox::deliver)

    val environment = Nadi2Environment(
        secureStore = KeyringSecureStore.createOrNull() ?: InMemorySecureStore().also {
            System.err.println("Nadi2: no OS keyring found; your sign-in is kept only until the app quits.")
        },
        browser = DeepLinkBrowserAuthLauncher(inbox) { url -> openInBrowser(url) },
        defaultConfig = serverFromEnvironment(),
        browserSignInAvailable = browserSignInAvailable(canReceiveLinks),
    )

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = AppInfo.NAME,
            state = rememberWindowState(width = 1280.dp, height = 800.dp),
        ) {
            window.minimumSize = java.awt.Dimension(720, 480)
            NativeWindowChrome { Nadi2App(environment) }
        }
    }
}

/** `-Dnadi2.server=...` or `NADI2_SERVER`, for example http://127.0.0.1:3100; nadi2.com otherwise. */
private fun serverFromEnvironment(): Nadi2Config {
    val value = System.getProperty("nadi2.server") ?: System.getenv("NADI2_SERVER") ?: return Nadi2Config()
    return runCatching { Nadi2Config.fromUserInput(value) }.getOrElse {
        System.err.println("Nadi2: ignoring server \"$value\": ${it.message}")
        Nadi2Config()
    }
}

/**
 * Browser sign-in returns through the `nadi2://` URL scheme, which only the packaged macOS app
 * registers (see the Info.plist settings in build.gradle.kts). `./gradlew run` and Windows and
 * Linux builds offer email codes instead. `-Dnadi2.browserSignIn=true` forces the buttons on.
 */
private fun browserSignInAvailable(canReceiveLinks: Boolean): Boolean {
    System.getProperty("nadi2.browserSignIn")?.let { return it.toBoolean() }
    val packaged = System.getProperty("jpackage.app-path") != null
    val mac = System.getProperty("os.name").orEmpty().lowercase().startsWith("mac")
    return mac && packaged && canReceiveLinks
}

private fun openInBrowser(url: String): Boolean = runCatching {
    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) return false
    Desktop.getDesktop().browse(URI(url))
    true
}.getOrDefault(false)
