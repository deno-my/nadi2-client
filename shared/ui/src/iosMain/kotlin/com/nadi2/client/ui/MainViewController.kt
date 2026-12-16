package com.nadi2.client.ui

import androidx.compose.ui.window.ComposeUIViewController
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.apps.AppConnections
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
    val server = NSProcessInfo.processInfo.environment["NADI2_SERVER"] as? String
    val commands = AppCommands()
    return Nadi2Environment(
        secureStore = KeychainSecureStore(),
        browser = WebAuthSessionLauncher(),
        defaultConfig = server?.let { runCatching { Nadi2Config.fromUserInput(it) }.getOrNull() } ?: Nadi2Config(),
        preferences = UserDefaultsLocalPreferences(),
        notifications = iosAppNotifications(commands),
        commands = commands,
        social = IosSocialSignIn(),
        appBrowser = WebAuthSessionLauncher(AppConnections.REDIRECT_URI),
        sale = PlanSale.Store(AppStorePlans(shop)),
        // The framework is built as the app is: Debug in Xcode gives a debug binary, Release does not.
        browserSignInAvailable = Platform.isDebugBinary,
        canChangeServer = Platform.isDebugBinary,
    )
}

private var started: Nadi2Environment? = null

/** Entry point for the SwiftUI shell in apps/ios, which brings the App Store as [shop]. */
fun MainViewController(shop: StoreKitBridge): UIViewController {
    val environment = started ?: environment(shop).also { started = it }
    return ComposeUIViewController { Nadi2App(environment) }
}
