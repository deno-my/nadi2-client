package com.nadi2.client.ui.updates

import com.nadi2.client.data.update.AppUpdates
import com.nadi2.client.data.update.UpdatePhase
import com.nadi2.client.data.update.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the app says to a person who chose "Check for Updates…" in its menu. */
sealed interface UpdateAnswer {
    data class Downloading(val version: String) : UpdateAnswer

    data class Ready(val version: String) : UpdateAnswer

    /** Neither a newer version nor a problem: [UpdateState.currentVersion] is the newest. */
    data class Current(val version: String) : UpdateAnswer

    data class Failed(val state: UpdateState) : UpdateAnswer
}

/** The menu's check, which works before anyone signs in and answers in a dialog. */
class UpdateMenuCheck(val updates: AppUpdates, private val scope: CoroutineScope) {
    private val mutableAnswer = MutableStateFlow<UpdateAnswer?>(null)
    val answer: StateFlow<UpdateAnswer?> = mutableAnswer.asStateFlow()

    private var running: Job? = null

    /** One check at a time, so more clicks do not pile up answers. */
    fun check() {
        if (running?.isActive == true || mutableAnswer.value != null) return
        running = scope.launch {
            var state = updates.check(asked = true)
            if (state.downloading) {
                // A download can take minutes, and the click has no other answer until then.
                val telling = UpdateAnswer.Downloading(state.availableVersion.orEmpty())
                mutableAnswer.value = telling
                state = updates.downloaded()
            }
            mutableAnswer.value = when {
                state.phase == UpdatePhase.READY -> UpdateAnswer.Ready(state.availableVersion.orEmpty())
                state.problem != null -> UpdateAnswer.Failed(state)
                state.phase == UpdatePhase.IDLE -> UpdateAnswer.Current(state.currentVersion)
                else -> null
            }
        }
    }

    fun dismiss() {
        mutableAnswer.value = null
    }

    fun restart() {
        dismiss()
        updates.restart()
    }
}
