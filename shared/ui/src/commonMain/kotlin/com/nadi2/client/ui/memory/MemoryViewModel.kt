package com.nadi2.client.ui.memory

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.memory.MemoryApi
import com.nadi2.client.data.memory.MemoryDocument
import com.nadi2.client.data.memory.MemoryOwner
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.memory_conflict
import com.nadi2.client.ui.resources.memory_load_failed
import com.nadi2.client.ui.resources.memory_remove_failed
import com.nadi2.client.ui.resources.memory_save_failed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

data class MemoryState(
    /** Null until they are read. */
    val documents: List<MemoryDocument>? = null,
    val loadFailed: Boolean = false,
    /** How much no longer reaches the bot. */
    val lostKilobytes: Long = 0,
    /** The note that is open, as it was when it opened or was last saved. */
    val open: MemoryDocument? = null,
    val busy: Boolean = false,
    /** Why the last change did not go through. */
    val problem: StringResource? = null,
    /** The open note was changed elsewhere; what is typed cannot be saved over it. */
    val conflict: Boolean = false,
    val askingToRemove: Boolean = false,
    /** Memory was there once, so an emptied list stays in sight. */
    val shown: Boolean = false,
)

/** The notes of one [owner], one of them open to read and change in [draft]. It runs in the [scope] of its page's view model. */
class MemoryViewModel(
    private val api: MemoryApi,
    val owner: MemoryOwner,
    private val botId: String?,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(MemoryState())

    val state: StateFlow<MemoryState> = mutableState.asStateFlow()

    val draft = TextFieldState()

    /** Reads the notes again; bots write in them as they work. */
    fun load() {
        scope.launch { read() }
        if (owner == MemoryOwner.BOT && botId != null) scope.launch {
            api.budget(botId).getOrNull()?.let { budget -> mutableState.update { it.copy(lostKilobytes = budget.lostKilobytes) } }
        }
    }

    private suspend fun read() = when (val read = api.documents(owner, botId)) {
        is Nadi2Result.Success -> {
            mutableState.update { it.copy(documents = read.value, loadFailed = false, shown = it.shown || read.value.any { document -> !document.isEmpty }) }
            // The open note follows what was read while nothing was typed in it.
            val open = state.value.open
            val latest = read.value.firstOrNull { it.id == open?.id }
            if (open != null && latest != null && latest.revision != open.revision && !state.value.busy && !state.value.conflict && draft.text.toString() == open.content) open(latest)
            Unit
        }
        is Nadi2Result.Failure -> mutableState.update { it.copy(loadFailed = true) }
    }

    fun open(document: MemoryDocument) {
        draft.setTextAndPlaceCursorAtEnd(document.content)
        mutableState.update { it.copy(open = document, problem = null, conflict = false, askingToRemove = false) }
    }

    /** Leaves the note, without what was typed and not saved. */
    fun close() = mutableState.update { if (it.busy) it else it.copy(open = null, problem = null, conflict = false, askingToRemove = false) }

    fun save() {
        val document = state.value.open ?: return
        val content = draft.text.toString()
        if (state.value.busy || state.value.conflict || content == document.content) return
        change(Res.string.memory_save_failed) {
            when (val saved = api.save(document, content)) {
                is Nadi2Result.Success -> null.also {
                    mutableState.update { it.copy(open = null, documents = it.documents?.map { old -> if (old.id == saved.value.id) saved.value else old }) }
                }
                is Nadi2Result.Failure -> saved.error
            }
        }
    }

    fun askToRemove() = mutableState.update { it.copy(askingToRemove = true) }

    fun keep() = mutableState.update { it.copy(askingToRemove = false) }

    fun remove() {
        val document = state.value.open ?: return
        if (state.value.busy || document.isMain) return
        change(Res.string.memory_remove_failed) {
            when (val removed = api.remove(document.id)) {
                is Nadi2Result.Success -> null.also { mutableState.update { it.copy(open = null, documents = it.documents?.filter { old -> old.id != document.id }) } }
                is Nadi2Result.Failure -> removed.error
            }
        }
    }

    /** The note as the server has it now, to download. */
    suspend fun latest(document: MemoryDocument): MemoryDocument? {
        val found = api.documents(owner, botId).getOrNull()?.firstOrNull { it.id == document.id }
        if (found == null) mutableState.update { it.copy(problem = Res.string.memory_load_failed) }
        return found
    }

    private fun change(failed: StringResource, block: suspend () -> Nadi2Error?) {
        mutableState.update { it.copy(busy = true, problem = null, askingToRemove = false) }
        scope.launch {
            val refused = block()
            val conflict = (refused as? Nadi2Error.Http)?.status == CONFLICT
            mutableState.update {
                it.copy(busy = false, conflict = conflict || it.conflict, problem = if (conflict) Res.string.memory_conflict else if (refused != null) failed else null)
            }
            if (conflict) read() else if (refused == null) load()
        }
    }

    private companion object {
        const val CONFLICT = 409
    }
}
