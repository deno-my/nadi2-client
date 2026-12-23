package com.nadi2.client.ui.audit

import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.audit.ActivityLogApi
import com.nadi2.client.data.audit.AuditChoices
import com.nadi2.client.data.audit.AuditEvent
import com.nadi2.client.data.audit.AuditFilter
import com.nadi2.client.data.audit.AuditRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActivityLogState(
    val filter: AuditFilter = AuditFilter(),
    /** Null until it is read. */
    val events: List<AuditEvent>? = null,
    val cursor: String? = null,
    /** Stays from the last answer while another filter's events load. */
    val choices: AuditChoices? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
    /** The server no longer lets this person read it. */
    val refused: Boolean = false,
    val exporting: Boolean = false,
    val exportFailed: Boolean = false,
    /** The event opened, by its id. */
    val opened: String? = null,
) {
    val event: AuditEvent? get() = opened?.let { id -> events?.firstOrNull { it.id == id } }

    val filtered: Boolean get() = filter.actorId != null || filter.action != null || filter.range != AuditRange.ALL
}

/** Settings, Activity log: what people and bots did, newest first. */
class ActivityLogViewModel(
    private val api: ActivityLogApi,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(ActivityLogState())

    val state: StateFlow<ActivityLogState> = mutableState.asStateFlow()

    private var reading: Job? = null

    /** The filter whose events are shown, which is the one before while another's load. */
    private var shown: AuditFilter? = null

    /** The page that did not load, to try again; null for the first. */
    private var missed: String? = null

    /** Reads the newest events again; the ones shown stay until the answer comes. */
    fun load() = read(state.value.filter, cursor = null)

    fun more() {
        val cursor = state.value.cursor ?: return
        if (!state.value.loading) read(state.value.filter, cursor)
    }

    /** Tries again the page that did not load. */
    fun retry() = read(state.value.filter, missed)

    fun narrow(filter: AuditFilter) {
        if (filter == state.value.filter) return
        mutableState.update { it.copy(filter = filter, cursor = null, opened = null) }
        read(filter, cursor = null)
    }

    private fun read(filter: AuditFilter, cursor: String?) {
        reading?.cancel()
        mutableState.update { it.copy(loading = true, failed = false) }
        reading = scope.launch {
            val read = api.events(filter, cursor)
            missed = cursor
            if (read is Nadi2Result.Success) shown = filter
            mutableState.update {
                when (read) {
                    is Nadi2Result.Success -> it.copy(
                        events = if (cursor == null) read.value.events else it.events.orEmpty() + read.value.events,
                        cursor = read.value.nextCursor, choices = read.value.choices ?: it.choices, loading = false, refused = false,
                    )
                    is Nadi2Result.Failure ->
                        if (read.error.refuses) ActivityLogState(filter, refused = true, failed = true)
                        // Another filter's events must not stand for this one's.
                        else it.copy(loading = false, failed = true, events = it.events?.takeIf { _ -> shown == filter })
                }
            }
        }
    }

    fun export(save: (ByteArray) -> Unit) {
        if (state.value.exporting) return
        mutableState.update { it.copy(exporting = true, exportFailed = false) }
        scope.launch {
            val lines = api.export()
            mutableState.update { it.copy(exporting = false, exportFailed = lines is Nadi2Result.Failure) }
            when (lines) {
                is Nadi2Result.Success -> save(lines.value)
                // It may mean the log is no longer theirs to read, which reading it again shows.
                is Nadi2Result.Failure -> load()
            }
        }
    }

    fun open(event: AuditEvent) = mutableState.update { it.copy(opened = event.id) }

    fun back(): Boolean {
        if (state.value.event == null) return false
        mutableState.update { it.copy(opened = null) }
        return true
    }

    /** Events are not kept once the section closes; the filters start over with them. */
    fun leave() {
        reading?.cancel()
        shown = null
        mutableState.value = ActivityLogState()
    }

    private val Nadi2Error.refuses: Boolean get() = this is Nadi2Error.Http && (status == 401 || status == 403)
}
