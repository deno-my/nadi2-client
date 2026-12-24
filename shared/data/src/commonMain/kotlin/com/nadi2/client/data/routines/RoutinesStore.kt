package com.nadi2.client.data.routines

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.random.Random

data class RoutinesState(
    /** Soonest next run first. */
    val routines: List<Routine> = emptyList(),
    /** True once the server has answered. */
    val loaded: Boolean = false,
    /** Why the list could not be read, while it shows nothing. */
    val error: String? = null,
    /** Why the last change did not work, until it is dismissed. */
    val notice: String? = null,
)

/** What a save came to. */
sealed interface SaveResult {
    data class Saved(val routine: Routine) : SaveResult

    /** The server said no, in a sentence to show. */
    data class Refused(val message: String) : SaveResult

    /** Someone changed it meanwhile: [latest] is the routine now, to save the edits on again. */
    data class Changed(val latest: Routine?, val message: String) : SaveResult
}

/**
 * One bot's routines. The list is read on open, on return to the app and when the server signals a
 * change. A switch shows its new place at once; presses on one routine go to the server in turn and
 * only the last one counts, and a refusal puts the switch back with the server's reason.
 */
class RoutinesStore(val api: RoutinesApi, val botId: String) {
    private val mutableState = MutableStateFlow(RoutinesState())
    val state: StateFlow<RoutinesState> = mutableState.asStateFlow()

    private val switchLocks = HashMap<String, Mutex>()
    private val wanted = HashMap<String, Boolean>()

    /** The routines as the server last said, to go back to when a switch is refused. */
    private var confirmed: Map<String, Routine> = emptyMap()

    fun routine(id: String): Routine? = state.value.routines.firstOrNull { it.id == id }

    suspend fun refresh() {
        when (val result = api.list(botId)) {
            is Nadi2Result.Success -> {
                confirmed = result.value.associateBy { it.id }
                // A switch still on its way keeps the place it was pressed to.
                val shown = result.value.map { r -> wanted[r.id]?.let { r.copy(active = it) } ?: r }
                mutableState.update { it.copy(routines = keepPlaces(it.routines, shown), loaded = true, error = null) }
            }
            // A server without routines for the app never loads, so the profile shows no section.
            is Nadi2Result.Failure -> mutableState.update { it.copy(error = if (it.routines.isEmpty()) result.error.said else null) }
        }
    }

    /** Switches a routine on or off. Returns whether the server took it. */
    suspend fun setActive(id: String, on: Boolean): Boolean {
        wanted[id] = on
        replace(id) { it.copy(active = on) }
        val lock = switchLocks.getOrPut(id) { Mutex() }
        return lock.withLock {
            // A later press is waiting: it says where the switch ends up.
            if (wanted[id] != on) return@withLock true
            if (confirmed[id]?.active == on) {
                wanted.remove(id)
                return@withLock true
            }
            when (val result = api.update(id, buildJsonObject { put("active", JsonPrimitive(on)) })) {
                is Nadi2Result.Success -> {
                    confirmed = confirmed + (id to result.value)
                    if (wanted[id] == on) {
                        wanted.remove(id)
                        replace(id) { result.value }
                    }
                    true
                }
                is Nadi2Result.Failure -> {
                    if (wanted[id] == on) {
                        wanted.remove(id)
                        confirmed[id]?.let { before -> replace(id) { before } }
                    }
                    mutableState.update { it.copy(notice = result.error.said) }
                    false
                }
            }
        }
    }

    /** Stops the routine's run that is going now. */
    suspend fun stop(id: String): Boolean {
        val runId = routine(id)?.activeRunId ?: return false
        return when (val result = api.stop(id, botId, runId)) {
            is Nadi2Result.Success -> {
                replace(id) { it.copy(activeRunId = null) }
                true
            }
            is Nadi2Result.Failure -> {
                mutableState.update { it.copy(notice = result.error.said) }
                false
            }
        }
    }

    suspend fun remove(id: String): Boolean = when (val result = api.remove(id)) {
        is Nadi2Result.Success -> {
            confirmed = confirmed - id
            mutableState.update { s -> s.copy(routines = s.routines.filterNot { it.id == id }) }
            true
        }
        is Nadi2Result.Failure -> {
            mutableState.update { it.copy(notice = result.error.said) }
            false
        }
    }

    /** Runs it now. One press is one run, even when the request is sent again. */
    suspend fun runNow(id: String, nonce: String = newNonce()): Nadi2Result<StartedRun> {
        val result = api.run(id, nonce)
        if (result is Nadi2Result.Success) replace(id) { it.copy(activeRunId = result.value.runId) }
        return result
    }

    /** Makes [draft] a routine, or saves its changes to [original] (as it was opened). */
    suspend fun save(original: Routine?, draft: RoutineDraft): SaveResult {
        val result = if (original == null) {
            api.create(botId, draft.createBody())
        } else {
            val body = draft.updateBody(RoutineDraft.from(original))
            if (body.isEmpty()) return SaveResult.Saved(original)
            api.update(original.id, body)
        }
        return when (result) {
            is Nadi2Result.Success -> {
                val saved = result.value
                confirmed = confirmed + (saved.id to saved)
                mutableState.update { s ->
                    s.copy(routines = if (s.routines.any { it.id == saved.id }) s.routines.map { if (it.id == saved.id) saved else it } else keepPlaces(s.routines, s.routines + saved))
                }
                SaveResult.Saved(saved)
            }
            is Nadi2Result.Failure -> {
                val error = result.error
                if (original != null && error is Nadi2Error.Http && error.status == 409) {
                    refresh()
                    SaveResult.Changed(routine(original.id), error.said)
                } else {
                    SaveResult.Refused(error.said)
                }
            }
        }
    }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

    fun showNotice(text: String) = mutableState.update { it.copy(notice = text) }

    private fun replace(id: String, change: (Routine) -> Routine) =
        mutableState.update { s -> s.copy(routines = s.routines.map { if (it.id == id) change(it) else it }) }

    companion object {
        /**
         * [fresh] in the order [shown] had them, so a row does not jump away while the person is at
         * the list (a paused routine has no next run and would sort last); new ones go in soonest
         * first. The first load is soonest first.
         */
        internal fun keepPlaces(shown: List<Routine>, fresh: List<Routine>): List<Routine> {
            if (shown.isEmpty()) return fresh.upcomingFirst()
            val place = shown.withIndex().associate { (i, r) -> r.id to i }
            val (known, added) = fresh.partition { it.id in place }
            val result = known.sortedBy { place.getValue(it.id) }.toMutableList()
            for (routine in added.upcomingFirst()) {
                val at = result.indexOfFirst { it.active && routine.active && it.nextRunAt != null && routine.nextRunAt != null && it.nextRunAt > routine.nextRunAt }
                if (at >= 0) result.add(at, routine) else result.add(routine)
            }
            return result
        }

        fun newNonce(): String = "app-run-" + Random.nextLong().toULong().toString(36)
    }
}

data class HistoryState(
    val runs: List<RoutineRun> = emptyList(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    /** Set while there are older runs to load. */
    val nextCursor: RunCursor? = null,
    val error: String? = null,
)

/** A routine's runs, newest first, a page at a time. [firstPage] is shorter where the editor shows them. */
class RunHistoryStore(private val api: RoutinesApi, val routineId: String, private val firstPage: Int = RoutinesApi.HISTORY_PAGE) {
    private val mutableState = MutableStateFlow(HistoryState())
    val state: StateFlow<HistoryState> = mutableState.asStateFlow()
    private val lock = Mutex()

    /** Reads the newest runs again, in place of what was shown. */
    suspend fun load() = lock.withLock {
        mutableState.update { it.copy(loading = true) }
        when (val result = api.history(routineId, limit = firstPage)) {
            is Nadi2Result.Success -> mutableState.value = HistoryState(result.value.runs, loaded = true, nextCursor = result.value.nextCursor)
            is Nadi2Result.Failure -> mutableState.update { it.copy(loaded = true, loading = false, error = result.error.said) }
        }
    }

    suspend fun loadOlder() = lock.withLock {
        val cursor = state.value.nextCursor ?: return@withLock
        mutableState.update { it.copy(loading = true) }
        when (val result = api.history(routineId, cursor)) {
            is Nadi2Result.Success -> mutableState.update { s ->
                val known = s.runs.map { it.id }.toSet()
                s.copy(runs = s.runs + result.value.runs.filterNot { it.id in known }, nextCursor = result.value.nextCursor, loading = false, error = null)
            }
            is Nadi2Result.Failure -> mutableState.update { it.copy(loading = false, error = result.error.said) }
        }
    }
}
