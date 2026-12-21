package com.nadi2.client.ui

import androidx.compose.ui.window.ComposeUIViewController
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.IosSocialSignIn
import com.nadi2.client.data.auth.KeychainSecureStore
import com.nadi2.client.data.auth.WebAuthSessionLauncher
import com.nadi2.client.data.prefs.UserDefaultsLocalPreferences
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController
import kotlin.experimental.ExperimentalNativeApi

/**
 * One environment for the app's lifetime. The server defaults to nadi.bot; set `NADI2_SERVER` in
 * the Xcode scheme's environment to start with another one, such as http://127.0.0.1:3100.
 */
@OptIn(ExperimentalNativeApi::class)
private fun environment(shop: StoreKitBridge): Nadi2Environment {
    val commands = AppCommands()
    return Nadi2Environment(
        secureStore = KeychainSecureStore(),
        browser = WebAuthSessionLauncher(),
        defaultConfig = defaultConfig(),
        preferences = UserDefaultsLocalPreferences(),
        notifications = iosAppNotifications(commands),
        commands = commands,
        social = IosSocialSignIn(),
        sale = PlanSale.Store(AppStorePlans(shop)),
        // The framework is built as the app is: Debug in Xcode gives a debug binary, Release does not.
        browserSignInAvailable = Platform.isDebugBinary,
        canChangeServer = Platform.isDebugBinary,
    )
}

/** The server to start with: nadi.bot, or `NADI2_SERVER` from the Xcode scheme. */
internal fun defaultConfig(): Nadi2Config {
    val server = NSProcessInfo.processInfo.environment["NADI2_SERVER"] as? String
    return server?.let { runCatching { Nadi2Config.fromUserInput(it) }.getOrNull() } ?: Nadi2Config()
}

private var started: Nadi2Environment? = null

/** Entry point for the SwiftUI shell in apps/ios, which brings the App Store as [shop]. */
fun MainViewController(shop: StoreKitBridge): UIViewController {
    // SPIKE, dev only: NADI2_QUOTE_SPIKE=1 opens the inline quote chips test screen.
    // NADI2_QUOTE_SPIKE=demo starts with two chips; demo-open also opens the first chip's popover.
    val spike = NSProcessInfo.processInfo.environment["NADI2_QUOTE_SPIKE"] as? String
    if (spike != null) {
        return ComposeUIViewController {
            com.nadi2.client.ui.theme.Nadi2Theme {
                com.nadi2.client.ui.quotes.CiteSpikeScreen(demo = spike.startsWith("demo"), demoOpen = spike == "demo-open")
            }
        }
    }
    val environment = started ?: environment(shop).also { started = it }
    return ComposeUIViewController { Nadi2App(environment) }
}
