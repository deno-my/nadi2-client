package com.nadi2.client.desktop

import com.nadi2.client.computer.host.MacBotComputer
import com.nadi2.client.computer.host.MacBotComputerFiles
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.update.MacUpdateSource
import com.nadi2.client.ui.pointask.MacPointAsk
import com.nadi2.client.ui.pointask.PointAsk
import com.nadi2.client.ui.speech.MacSpeech
import com.nadi2.client.ui.speech.SystemSpeech
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * This Mac for the person's bots, off until they turn it on. Null in an app without the helper: one that runs
 * from Gradle, whose permissions would be those of the terminal it was started from, and on other systems.
 */
internal fun macComputer(session: SessionManager, secrets: SecureStore, preferences: LocalPreferences, onQuestion: () -> Unit): MacBotComputer? {
    val bundle = MacUpdateSource.runningBundle() ?: return null
    val helper = helperIn(bundle.toPath(), "nadi2-computer-helper") ?: return null
    // A development build has a folder of its own, as it has settings of its own.
    val root = Path.of(System.getProperty("user.home"), "Library/Application Support", MacUpdateSource.idOf(bundle) ?: return null, "computers")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val computer = MacBotComputer(session, secrets, preferences, scope, MacBotComputerFiles(root, helper, apps = helperIn(bundle.toPath(), "nadi2-mac-apps")))
    // A bot asks while the person is mostly somewhere else.
    scope.launch { computer.state.map { it.question }.distinctUntilChanged().filterNotNull().collect { onQuestion() } }
    // Every way the app ends comes by here, also signing out of the Mac.
    Runtime.getRuntime().addShutdownHook(Thread(computer::quit))
    return computer
}

/** The Mac's own speech recognition, for dictation; null in an app without its helper, as above. */
internal fun macSpeech(): SystemSpeech? = MacUpdateSource.runningBundle()?.let { helperIn(it.toPath(), "nadi2-speech") }?.let(::MacSpeech)

/** Point and Ask; null while it is hidden, and in an app without the helper, as above. */
internal fun macPointAsk(preferences: LocalPreferences, start: () -> Unit): PointAsk? =
    MacUpdateSource.runningBundle()?.let { helperIn(it.toPath(), "nadi2-computer-helper") }?.let { MacPointAsk.orNull(preferences, start = start) }

private fun helperIn(bundle: Path, name: String): Path? = bundle.resolve("Contents/Helpers/$name").takeIf(Files::isExecutable)
