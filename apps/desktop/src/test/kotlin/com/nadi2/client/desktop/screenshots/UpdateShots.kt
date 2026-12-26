package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.update.AppUpdates
import com.nadi2.client.data.update.UpdateException
import com.nadi2.client.data.update.UpdateProblem
import com.nadi2.client.data.update.UpdateSource
import com.nadi2.client.ui.updates.LocalAppUpdates
import com.nadi2.client.ui.updates.UpdateDialogs
import com.nadi2.client.ui.updates.UpdateMenuCheck
import com.nadi2.client.ui.updates.UpdateNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking

/** An update that stops at [at] percent; past 100 it is ready, and [problem] is what goes wrong. */
internal class ShownUpdate(private val version: String?, private val at: Int = 100, private val problem: UpdateProblem? = null, override val unsupported: UpdateProblem? = null) : UpdateSource {
    override suspend fun newest() = version
    override suspend fun download(onProgress: (Int) -> Unit) {
        onProgress(at)
        problem?.let { throw UpdateException(it) }
        if (at < 100) awaitCancellation()
    }
    override fun installedElsewhere() = false
    override fun installAfterQuit(reopen: Boolean) = Unit
    override fun openAfterQuit() = Unit
}

internal fun updates(source: ShownUpdate, checked: Boolean = true): UpdateMenuCheck {
    val scope = CoroutineScope(Dispatchers.Unconfined)
    val updates = AppUpdates(source, "2.0.0", scope, quit = {})
    if (checked) runBlocking { updates.check(asked = true) }
    return UpdateMenuCheck(updates, scope)
}

/** The updater's states on a Mac: its page in Settings, the note over a chat, and what the menu answers. */
internal fun updateShots(shot: (screen: String, updates: UpdateMenuCheck, settings: Boolean, interact: (ImageComposeScene) -> Unit, menu: Boolean) -> Unit) {
    fun page(name: String, updates: UpdateMenuCheck, then: (ImageComposeScene) -> Unit = {}) = shot(name, updates, true, { it.press("Updates"); it.settle(millis = 400); then(it) }, false)
    page("8b-updates", updates(ShownUpdate(null), checked = false)) { it.press("Check for updates") }
    page("8b-updates-downloading", updates(ShownUpdate("2.1.0", at = 42)))
    page("8b-updates-ready", updates(ShownUpdate("2.1.0")))
    page("8b-updates-off", updates(ShownUpdate(null, unsupported = UpdateProblem.TURNED_OFF), checked = false))
    shot("8b-update-note", updates(ShownUpdate("2.1.0")), false, {}, false)
    shot("8b-update-note-unverified", updates(ShownUpdate("2.1.0", problem = UpdateProblem.UNVERIFIED)), false, {}, false)
    shot("8b-update-asked-ready", updates(ShownUpdate("2.1.0"), checked = false), false, {}, true)
    shot("8b-update-asked-current", updates(ShownUpdate(null), checked = false), false, {}, true)
}

@Composable
internal fun WithUpdates(updates: UpdateMenuCheck, menu: Boolean, content: @Composable () -> Unit) = Box {
    CompositionLocalProvider(LocalAppUpdates provides updates.updates, content = content)
    if (menu) {
        androidx.compose.runtime.LaunchedEffect(updates) { updates.check() }
        UpdateDialogs(updates)
    } else {
        UpdateNote(updates.updates, Modifier.align(Alignment.TopEnd).padding(top = 56.dp, end = 16.dp))
    }
}
