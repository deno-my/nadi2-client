package com.nadi2.client.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.KeyringSecureStore
import com.nadi2.client.data.auth.LoopbackBrowserAuthLauncher
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.Nadi2Environment
import java.awt.Desktop
import java.net.URI

fun main() {
    val environment = Nadi2Environment(
        secureStore = KeyringSecureStore.createOrNull() ?: InMemorySecureStore().also {
            System.err.println("Nadi2: no OS keyring found; your sign-in is kept only until the app quits.")
        },
        // Sign-in returns to a loopback port, so it works the same in the packaged app, in
        // `./gradlew run`, and on every desktop system, with no URL scheme to register.
        browser = LoopbackBrowserAuthLauncher { url -> openInBrowser(url) },
        defaultConfig = serverFromEnvironment(),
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

private fun openInBrowser(url: String): Boolean = runCatching {
    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) return false
    Desktop.getDesktop().browse(URI(url))
    true
}.getOrDefault(false)
