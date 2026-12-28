package com.nadi2.client.desktop

import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.update.AppUpdates
import com.nadi2.client.data.update.MacUpdateSource
import com.nadi2.client.data.update.UpdatePhase
import com.nadi2.client.data.update.UpdateSource
import com.nadi2.client.ui.updates.MacIdle
import com.nadi2.client.ui.updates.UpdateMenuCheck
import java.awt.Taskbar
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing

/** The Mac app's updater, or null on other systems, which have none yet. [busy] says when it must not restart by itself; [quit] ends the app. */
internal fun macUpdates(preferences: LocalPreferences, busy: () -> Boolean, quit: () -> Unit, source: UpdateSource = macUpdateSource()): UpdateMenuCheck? {
    if (!System.getProperty("os.name").startsWith("Mac")) return null
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
    val updates = AppUpdates(source, AppInfo.VERSION, scope, quit, preferences, idle = MacIdle::time, busy = busy)
    // Every way the app ends comes by here, also signing out of the Mac.
    Runtime.getRuntime().addShutdownHook(Thread { updates.quitting() })
    scope.launch { updates.state.collect { showInDock(if (it.phase == UpdatePhase.DOWNLOADING) it.percent ?: 0 else -1) } }
    updates.start()
    return UpdateMenuCheck(updates, scope)
}

/** The build says where its updates are; one that does not never looks for any. */
private fun macUpdateSource(): UpdateSource {
    val bundle = MacUpdateSource.runningBundle()
    val cache = File(System.getProperty("user.home"), "Library/Caches/${bundle?.let(MacUpdateSource::idOf) ?: "com.nadi2.desktop.dev"}/updates")
    return MacUpdateSource(System.getProperty("nadi2.updates.feed").orEmpty(), bundle, AppInfo.VERSION, cache)
}

/** A bar under the Dock icon; none below zero. */
private fun showInDock(percent: Int) {
    runCatching { Taskbar.getTaskbar().takeIf { it.isSupported(Taskbar.Feature.PROGRESS_VALUE) }?.setProgressValue(percent) }
}
