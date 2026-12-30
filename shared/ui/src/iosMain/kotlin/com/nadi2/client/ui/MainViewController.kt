package com.nadi2.client.ui

import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.window.ComposeUIViewController
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.IosSocialSignIn
import com.nadi2.client.data.auth.KeychainSecureStore
import com.nadi2.client.data.auth.WebAuthSessionLauncher
import com.nadi2.client.data.prefs.UserDefaultsLocalPreferences
import com.nadi2.client.ui.calls.CallSoundEngine
import com.nadi2.client.ui.calls.callsOf
import com.nadi2.client.ui.calls.phoneCallAudio
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.meetings.MeetingHost
import com.nadi2.client.ui.phone.IosPhone
import com.nadi2.client.ui.phone.LocalPhoneSystem
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController
import kotlin.experimental.ExperimentalNativeApi

/**
 * One environment for the app's lifetime. The server defaults to nadi.bot; set `NADI2_SERVER` in
 * the Xcode scheme's environment to start with another one, such as http://127.0.0.1:3100.
 */
@OptIn(ExperimentalNativeApi::class)
private fun environment(shop: StoreKitBridge, callSound: () -> CallSoundEngine): Nadi2Environment {
    return Nadi2Environment(
        secureStore = KeychainSecureStore(),
        browser = WebAuthSessionLauncher(),
        defaultConfig = defaultConfig(),
        preferences = UserDefaultsLocalPreferences(),
        notifications = iosAppNotifications(),
        commands = IosPush.commands,
        social = IosSocialSignIn(),
        sale = PlanSale.Store(AppStorePlans(shop)),
        // The framework is built as the app is: Debug in Xcode gives a debug binary, Release does not.
        browserSignInAvailable = Platform.isDebugBinary,
        canChangeServer = Platform.isDebugBinary,
        meetings = { session -> MeetingHost.create(session).also { IosPhone.meetings = it } },
        // TestFlight and the App Store get Release builds.
        calls = { session -> callsOf(session, development = Platform.isDebugBinary) { phoneCallAudio(callSound()) } },
    )
}

/** The server to start with: nadi.bot, or `NADI2_SERVER` from the Xcode scheme. */
internal fun defaultConfig(): Nadi2Config {
    val server = NSProcessInfo.processInfo.environment["NADI2_SERVER"] as? String
    return server?.let { runCatching { Nadi2Config.fromUserInput(it) }.getOrNull() } ?: Nadi2Config()
}

private var started: Nadi2Environment? = null

/** Entry point for the SwiftUI shell in apps/ios, which brings the App Store as [shop], and in [callSound] what makes the sound of one call. */
@OptIn(ExperimentalFoundationApi::class)
fun MainViewController(shop: StoreKitBridge, callSound: () -> CallSoundEngine): UIViewController {
    // The text fields' newer menu takes items of our own: Paste for a copied picture or file (see PasteMenuAttaches).
    ComposeFoundationFlags.isNewContextMenuEnabled = true
    val environment = started ?: environment(shop, callSound).also { started = it }
    return ComposeUIViewController {
        CompositionLocalProvider(LocalPhoneSystem provides IosPhone.system, LocalWindowChrome provides IosWindowChrome) { Nadi2App(environment) }
    }
}
