package com.nadi2.client.data.artifacts

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** How far back the list goes: all of it, today, this week or this month, by the calendar. */
enum class ArtifactDates { ALL, TODAY, WEEK, MONTH }

/**
 * What narrows the list. The server filters by [botId] and [madeByBots]; [query] and [dates] are
 * applied here, over the pages loaded so far.
 */
data class ArtifactFilters(
    val query: String = "",
    val botId: String? = null,
    val dates: ArtifactDates = ArtifactDates.ALL,
    /** Leaves out files people uploaded. */
    val madeByBots: Boolean = false,
) {
    val any: Boolean get() = query.isNotBlank() || botId != null || dates != ArtifactDates.ALL || madeByBots

    internal val onClient: Boolean get() = query.isNotBlank() || dates != ArtifactDates.ALL
}

data class ArtifactsState(
    /** Every file loaded so far for the server's filters, newest first. */
    val loaded: List<Artifact> = emptyList(),
    val filters: ArtifactFilters = ArtifactFilters(),
    /** What the list shows: [loaded] narrowed by the filters. */
    val shown: List<Artifact> = emptyList(),
    /** True once the server has answered for these filters. */
    val ready: Boolean = false,
    val loading: Boolean = false,
    /** There are older pages to load. */
    val more: Boolean = false,
    /** Why the list could not be read, while it shows nothing. */
    val error: String? = null,
    /** Why the last change did not work, until it is dismissed. */
    val notice: String? = null,
    /** The server refused the last delete: this person may not change the file's bot. Until dismissed. */
    val removeRefused: Boolean = false,
    /** Some of the files just deleted together stayed, as the person may only read them. Until dismissed. */
    val someKept: Boolean = false,
)

/**
 * The Space's files, a page of [ArtifactsApi.PAGE] at a time. Search and the date filter run over
 * the pages loaded so far; when nothing loaded matches, the next pages load until something does
 * or there are no more, as the web does. Read on open and on return to the app.
 */
class ArtifactsStore(
    val api: ArtifactsApi,
    filters: ArtifactFilters = ArtifactFilters(),
    private val now: () -> Instant = { Clock.System.now() },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** The first day of the week where the person lives, for "This week". */
    private val weekStart: () -> DayOfWeek = { DayOfWeek.MONDAY },
) {
    private val mutableState = MutableStateFlow(ArtifactsState(filters = filters))
    val state: StateFlow<ArtifactsState> = mutableState.asStateFlow()

    private val lock = Mutex()
    private var cursor: String? = null

    /** The server's filters [ArtifactsState.loaded] was read with; null before the first page. */
    private var loadedFor: Pair<String?, Boolean>? = null

    private val ArtifactFilters.serverKey get() = botId to madeByBots

    /** Reads the first page again, and more while nothing matches. */
    suspend fun refresh() = lock.withLock {
        firstPage()
        fill()
    }

    /** Loads the next page, at the end of the list. */
    suspend fun loadMore() = lock.withLock {
        if (loadedFor == state.value.filters.serverKey) nextPage() else firstPage()
        fill()
    }

    /** Narrows the list. A new bot or "Made by bots" reads the list again from the server. */
    suspend fun filter(filters: ArtifactFilters) {
        mutableState.update { it.copy(filters = filters, shown = it.loaded.matching(filters)) }
        lock.withLock {
            if (loadedFor != state.value.filters.serverKey) firstPage()
            fill()
        }
    }

    /** Deletes every version of the file [familyId]. Returns whether the server did. */
    suspend fun remove(familyId: String): Boolean = when (val result = api.remove(familyId)) {
        is Nadi2Result.Success -> {
            mutableState.update { s -> s.copy(loaded = s.loaded.filterNot { it.id == familyId }, shown = s.shown.filterNot { it.id == familyId }) }
            true
        }
        is Nadi2Result.Failure -> {
            if ((result.error as? Nadi2Error.Http)?.status == 403) {
                // Rights changed since the list was read: say so, and Delete leaves the file.
                fun List<Artifact>.locked() = map { if (it.id == familyId) it.copy(canRemove = false) else it }
                mutableState.update { s -> s.copy(loaded = s.loaded.locked(), shown = s.shown.locked(), removeRefused = true) }
            } else {
                mutableState.update { it.copy(notice = result.error.said) }
            }
            false
        }
    }

    /** Deletes every version of the files [familyIds]; those the person may only read stay. Returns whether the server did. */
    suspend fun removeMany(familyIds: Set<String>): Boolean {
        if (familyIds.isEmpty() || familyIds.size > ArtifactsApi.MAX_REMOVED) return false
        return when (val result = api.removeMany(familyIds.toList())) {
            is Nadi2Result.Success -> {
                val kept = result.value.toSet()
                val gone = familyIds - kept
                fun List<Artifact>.left() = filterNot { it.id in gone }.map { if (it.id in kept) it.copy(canRemove = false) else it }
                mutableState.update { s -> s.copy(loaded = s.loaded.left(), shown = s.shown.left(), someKept = kept.isNotEmpty(), notice = null) }
                // The files after the ones deleted take their place.
                lock.withLock { if (state.value.shown.isEmpty() && cursor != null && nextPage()) fill() }
                true
            }
            is Nadi2Result.Failure -> {
                // Some of them may be gone all the same.
                refresh()
                mutableState.update { it.copy(notice = result.error.said) }
                false
            }
        }
    }

    suspend fun versions(familyId: String): Nadi2Result<List<ArtifactVersion>> = api.versions(familyId)

    fun artifact(id: String): Artifact? = state.value.loaded.firstOrNull { it.id == id }

    fun dismissNotice() = mutableState.update { it.copy(notice = null, removeRefused = false, someKept = false) }

    private suspend fun firstPage() {
        val filters = state.value.filters
        mutableState.update { it.copy(loading = true) }
        when (val result = api.list(filters.botId, filters.madeByBots, cursor = null)) {
            is Nadi2Result.Success -> {
                cursor = result.value.nextCursor
                loadedFor = filters.serverKey
                val items = result.value.items
                mutableState.update { it.copy(loaded = items, shown = items.matching(it.filters), ready = true, loading = false, more = cursor != null, error = null) }
            }
            is Nadi2Result.Failure -> mutableState.update {
                it.copy(ready = true, loading = false, error = if (it.loaded.isEmpty()) result.error.said else null, notice = if (it.loaded.isEmpty()) null else result.error.said)
            }
        }
    }

    /** Appends the next page; false when there is none or it could not be read. */
    private suspend fun nextPage(): Boolean {
        val from = cursor ?: return false
        val filters = state.value.filters
        mutableState.update { it.copy(loading = true) }
        return when (val result = api.list(filters.botId, filters.madeByBots, from)) {
            is Nadi2Result.Success -> {
                cursor = result.value.nextCursor
                mutableState.update { s ->
                    val known = s.loaded.map { it.id }.toSet()
                    val loaded = s.loaded + result.value.items.filterNot { it.id in known }
                    s.copy(loaded = loaded, shown = loaded.matching(s.filters), loading = false, more = cursor != null)
                }
                true
            }
            is Nadi2Result.Failure -> {
                mutableState.update { it.copy(loading = false, notice = result.error.said) }
                false
            }
        }
    }

    /** Loads more pages while the search or the dates match nothing loaded. */
    private suspend fun fill() {
        while (true) {
            val s = state.value
            if (!s.filters.onClient || s.shown.isNotEmpty() || cursor == null || loadedFor != s.filters.serverKey) return
            if (!nextPage()) return
        }
    }

    private fun List<Artifact>.matching(filters: ArtifactFilters): List<Artifact> {
        val words = filters.query.trim()
        val at = now()
        val zone = zone()
        val weekStart = weekStart()
        return filter { a ->
            (filters.botId == null || a.botId == filters.botId) &&
                (words.isEmpty() || a.name.contains(words, ignoreCase = true) || a.description?.contains(words, ignoreCase = true) == true) &&
                (filters.dates == ArtifactDates.ALL || parse(a.createdAt)?.let { filters.dates.includes(it, at, zone, weekStart) } == true)
        }
    }

    private fun parse(iso: String): Instant? = runCatching { Instant.parse(iso) }.getOrNull()
}

/**
 * Whether [at] falls in this range at [now], by the calendar in [zone]: the same day, the week
 * since its last [weekStart], or the same month.
 */
fun ArtifactDates.includes(at: Instant, now: Instant, zone: TimeZone, weekStart: DayOfWeek): Boolean {
    val today = now.toLocalDateTime(zone).date
    val day = at.toLocalDateTime(zone).date
    return when (this) {
        ArtifactDates.ALL -> true
        ArtifactDates.TODAY -> day >= today
        ArtifactDates.WEEK -> day >= today.minus((today.dayOfWeek.isoDayNumber - weekStart.isoDayNumber + 7) % 7, DateTimeUnit.DAY)
        ArtifactDates.MONTH -> day.year > today.year || (day.year == today.year && day.month >= today.month)
    }
}
