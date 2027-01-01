package com.nadi2.client.desktop

import com.nadi2.client.computer.helper.PointHelper
import com.nadi2.client.computer.helper.SharedHelper
import com.nadi2.client.computer.host.MacBotComputer
import com.nadi2.client.computer.host.MacBotComputerFiles
import com.nadi2.client.computer.host.MacSystem
import com.nadi2.client.computer.sound.MacCallAudio
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.data.update.MacUpdateSource
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.calls.CallHost
import com.nadi2.client.ui.calls.callsOf
import com.nadi2.client.ui.pointask.LIVE_ASSIST
import com.nadi2.client.ui.pointask.MacLiveAssist
import com.nadi2.client.ui.pointask.MacLiveBar
import com.nadi2.client.ui.pointask.MacPointAsk
import com.nadi2.client.ui.pointask.MacPointing
import com.nadi2.client.ui.pointask.OwnWindows
import com.nadi2.client.ui.pointask.PointAsk
import com.nadi2.client.ui.pointask.isPersonsPress
import com.nadi2.client.ui.pointask.macLog
import com.nadi2.client.ui.speech.MacSpeech
import com.nadi2.client.ui.speech.SystemSpeech
import java.awt.Desktop
import java.awt.desktop.ScreenSleepEvent
import java.awt.desktop.ScreenSleepListener
import java.awt.desktop.SystemSleepEvent
import java.awt.desktop.SystemSleepListener
import java.awt.desktop.UserSessionEvent
import java.awt.desktop.UserSessionListener
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The one that all below share, as two that take pictures block each other. Null in an app without it, as below. */
internal fun macHelper(): SharedHelper? = MacUpdateSource.runningBundle()?.let { helperIn(it.toPath(), COMPUTER_HELPER) }?.let(::SharedHelper)

/**
 * This Mac for the person's bots, off until they turn it on. Null in an app without the helper: one that runs
 * from Gradle, whose permissions would be those of the terminal it was started from, and on other systems.
 */
internal fun macComputer(session: SessionManager, secrets: SecureStore, preferences: LocalPreferences, shared: SharedHelper?, onQuestion: () -> Unit): MacBotComputer? {
    if (shared == null) return null
    val bundle = MacUpdateSource.runningBundle() ?: return null
    val helper = helperIn(bundle.toPath(), COMPUTER_HELPER) ?: return null
    // A development build has a folder of its own, as it has settings of its own.
    val root = Path.of(System.getProperty("user.home"), "Library/Application Support", MacUpdateSource.idOf(bundle) ?: return null, "computers")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val computer = MacBotComputer(session, secrets, preferences, scope, MacBotComputerFiles(root, helper, apps = helperIn(bundle.toPath(), "nadi2-mac-apps")), shared, ::isPersonsPress)
    // A bot asks while the person is mostly somewhere else.
    scope.launch { computer.state.map { it.question }.distinctUntilChanged().filterNotNull().collect { onQuestion() } }
    // Every way the app ends comes by here, also signing out of the Mac.
    Runtime.getRuntime().addShutdownHook(Thread(computer::quit))
    return computer
}

/** The Mac's own speech recognition, for dictation; null in an app without its helper, as above. */
internal fun macSpeech(): SystemSpeech? = MacUpdateSource.runningBundle()?.let { helperIn(it.toPath(), "nadi2-speech") }?.let(::MacSpeech)

/** The sound of a call; null in an app without its helper, as above. */
internal fun macCallAudio(): CallAudio? = MacUpdateSource.runningBundle()?.let { helperIn(it.toPath(), "nadi2-call-sound") }?.let(::MacCallAudio)

/** The calls of the app; null while they are hidden, which they are not for [development], and in an app without the helper. */
internal fun macCalls(session: SessionManager, development: Boolean): CallHost? {
    if (macCallAudio() == null) return null
    return callsOf(session, development) { checkNotNull(macCallAudio()) { "The helper for the sound of a call is gone" } }
}

/**
 * Point and Ask; null while it is hidden, and in an app without the helper, as above. What it needs of the person,
 * a sign-in or a permission, is in the app's [window].
 */
internal fun macPointAsk(preferences: LocalPreferences, settings: AppSettingsStore, shell: AppShell, commands: AppCommands, window: MainWindow, shared: SharedHelper?, computer: () -> MacBotComputer?): PointAsk? {
    if (shared == null) return null
    val main = window.asOwnWindow(shell)
    computer()?.panels = OwnWindows(null, main)
    var pointing: MacPointing? = null
    val pointAsk = MacPointAsk.orNull(preferences) { pointing?.toggle() } ?: return null
    pointing = MacPointing.create(pointAsk.state.map { it.on }, PointHelper(shared, ::macLog), shell, settings, preferences, MacSystem::screenLocked, openApp = { bot ->
        window.show()
        if (bot != null) commands.send(AppCommand.OpenChat(bot.id, null, bot.spaceId))
    }, openSettings = { computer()?.openSettings(ComputerPermission.SCREEN_RECORDING) }) { need ->
        pointAsk.needs(need)
        if (need != null) {
            window.show()
            commands.send(AppCommand.PointAskSettings)
        }
    }
    computer()?.panels = OwnWindows(pointing, main)
    onSleep(pointing::close)
    return pointAsk
}

/** Live Assist, whose permission is in [computer], with the bar of its session; null while it is hidden. */
internal fun macLiveAssist(computer: MacBotComputer, settings: AppSettingsStore, shell: AppShell, window: MainWindow, shown: Boolean = LIVE_ASSIST): MacLiveAssist? {
    if (!shown) return null
    val liveAssist = MacLiveAssist.create(
        computer.live, shell.pointBots, settings, hold = computer.hold::take, MacSystem::screenLocked,
        // The server does not say it yet, and without it nothing opens.
        provider = { null },
        faceOf = { shell.faceOf(it) }, openApp = window::show,
        // The permission stays for the session. The line that starts one comes next, and without it the permission ends after a minute.
        onAllowed = {},
    )
    MacLiveBar.create(computer.liveSession, shell.pointBots, settings, faceOf = { shell.faceOf(it) })
    onSleep(liveAssist::close)
    return liveAssist
}

/** Calls [gone] when the Mac or its screens go to sleep, or another user takes over. */
private fun onSleep(gone: () -> Unit) {
    if (!Desktop.isDesktopSupported()) return
    Desktop.getDesktop().addAppEventListener(object : SystemSleepListener, ScreenSleepListener, UserSessionListener {
        override fun systemAboutToSleep(e: SystemSleepEvent?) = gone()
        override fun systemAwoke(e: SystemSleepEvent?) = Unit
        override fun screenAboutToSleep(e: ScreenSleepEvent?) = gone()
        override fun screenAwoke(e: ScreenSleepEvent?) = Unit
        override fun userSessionDeactivated(e: UserSessionEvent?) = gone()
        override fun userSessionActivated(e: UserSessionEvent?) = Unit
    })
}

private const val COMPUTER_HELPER = "nadi2-computer-helper"

private fun helperIn(bundle: Path, name: String): Path? = bundle.resolve("Contents/Helpers/$name").takeIf(Files::isExecutable)
