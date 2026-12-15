package com.nadi2.client.ui

import androidx.compose.ui.window.ComposeUIViewController
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.KeychainSecureStore
import com.nadi2.client.data.auth.WebAuthSessionLauncher
import com.nadi2.client.data.prefs.UserDefaultsLocalPreferences
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController
import kotlin.experimental.ExperimentalNativeApi

/**
 * One environment for the app's lifetime. The server defaults to nadi2.com; set `NADI2_SERVER` in
 * the Xcode scheme's environment to start with another one, such as http://127.0.0.1:3100.
 */
@OptIn(ExperimentalNativeApi::class)
private val environment: Nadi2Environment by lazy {
    val server = NSProcessInfo.processInfo.environment["NADI2_SERVER"] as? String
    val commands = AppCommands()
    Nadi2Environment(
        secureStore = KeychainSecureStore(),
        browser = WebAuthSessionLauncher(),
        defaultConfig = server?.let { runCatching { Nadi2Config.fromUserInput(it) }.getOrNull() } ?: Nadi2Config(),
        preferences = UserDefaultsLocalPreferences(),
        notifications = iosAppNotifications(commands),
        commands = commands,
        // The framework is built as the app is: Debug in Xcode gives a debug binary, Release does not.
        canChangeServer = Platform.isDebugBinary,
    )
}

/** Entry point for the SwiftUI shell in apps/ios. */
fun MainViewController(): UIViewController = ComposeUIViewController { Nadi2App(environment) }
