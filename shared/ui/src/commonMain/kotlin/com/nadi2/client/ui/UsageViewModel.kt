package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.billing.BillingApi
import com.nadi2.client.data.billing.CreditCalls
import com.nadi2.client.data.billing.CreditCsv
import com.nadi2.client.data.billing.CreditFilter
import com.nadi2.client.data.billing.CreditPage
import com.nadi2.client.data.billing.CreditRow
import com.nadi2.client.data.billing.CreditType
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.billing.Usage
import com.nadi2.client.data.billing.UsageFilter
import com.nadi2.client.data.billing.validAt
import com.nadi2.client.data.billing.validUntil
import com.nadi2.client.data.bots.ModelCatalog
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

enum class UsagePage { ACTIVITY, CREDIT }

/** The months the credit list shows, in the person's own time. */
enum class CreditRange(private val monthsBack: Int, private val toNow: Boolean = true) {
    THIS_MONTH(0),
    LAST_MONTH(1, toNow = false),
    LAST_3_MONTHS(2),
    ;

    internal fun filter(now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): CreditFilter {
        val today = now.toLocalDateTime(zone).date
        val month = LocalDate(today.year, today.month, 1)
        return CreditFilter(
            from = month.minus(monthsBack, DateTimeUnit.MONTH).atStartOfDayIn(zone),
            to = if (toNow) null else month.atStartOfDayIn(zone),
        )
    }
}

@Immutable
data class UsageUiState(
    val page: UsagePage = UsagePage.ACTIVITY,
    /** The Space the activity is of: [catalog], [filter] and [usage]. The rest is the person's or the organization's. */
    val spaceId: String? = null,
    /** Null until it is loaded. */
    val catalog: ModelCatalog? = null,
    val filter: UsageFilter = UsageFilter(),
    /** What was used; the last answer stays while the next one loads, see [usageStale]. */
    val usage: Usage? = null,
    /** [usage] is for another filter, so its numbers are not to be shown. */
    val usageStale: Boolean = false,
    val usageError: Nadi2Error? = null,
    /** What is left of the linked subscriptions, without any number that is out of date. */
    val limits: List<PlanLimits> = emptyList(),
    /** Null where the credit cannot be read: the server has none, or the person is not an owner. */
    val balanceUsd: Double? = null,
    val range: CreditRange = CreditRange.THIS_MONTH,
    val botId: String? = null,
    val type: CreditType? = null,
    val credit: CreditPage? = null,
    val creditStale: Boolean = false,
    val creditError: Nadi2Error? = null,
    val loadingMore: Boolean = false,
    /** The open rows by key, with the calls of model use: null while those load, and for a computer. */
    val calls: Map<String, CreditCalls?> = emptyMap(),
    val exporting: Boolean = false,
    /** The file is ready to be saved or shared. */
    val export: CreditCsv? = null,
    val exportError: Nadi2Error? = null,
) {
    /** The server is older than the usage page. */
    val unavailable: Boolean get() = (usageError as? Nadi2Error.Http)?.status == 404

    /** This with the activity of [space]: nothing yet where it is of another one. */
    fun inSpace(space: String?): UsageUiState =
        if (space == spaceId) this else copy(spaceId = space, catalog = null, filter = filter.copy(botId = null, model = null), usage = null, usageStale = false, usageError = null)
}

/** While the app is in front, the limits are read this often. */
private val LIMITS_EVERY = 5.minutes

/** The app coming back to the front does not read limits again that were read this recently. */
private val LIMITS_FRESH = 1.minutes

/** How long after a reset the limits are read. The server repeats an answer for a minute, so the first may still be from before. */
private val AFTER_RESET = listOf(5.seconds, 65.seconds)

/** The longest wait between two looks at the clock, as a computer that sleeps stops the wait but not the clock. */
private val LONGEST_WAIT = 1.minutes

/** What the bots used, and every change of the credit. */
class UsageViewModel(
    private val api: BillingApi,
    /** Null where the person may not see the credit. */
    private val loadBalance: suspend () -> Double?,
    /** The models of a Space, for their names. */
    private val loadCatalog: suspend (spaceId: String?) -> ModelCatalog?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** The space the limits are asked in. What was read in one never shows in another. */
    private val home: StateFlow<String?> = MutableStateFlow(null),
    private val clock: Clock = Clock.System,
    /** Where the activity of a Space is asked for. */
    private val activityIn: (spaceId: String?) -> BillingApi = { api },
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(UsageUiState())

    val state: StateFlow<UsageUiState> = mutableState.asStateFlow()

    private var readingUsage: Job? = null
    private var readingCredit: Job? = null

    /** The last answer about the limits, whole, and where and when it came. */
    private class LimitsAnswer(val home: String?, val at: Instant, val limits: List<PlanLimits>)

    private var limitsAnswer: LimitsAnswer? = null
    private var readingLimits: Job? = null
    private var limitsAskedIn: String? = null
    private var limitsAskedAt: Instant? = null

    init {
        scope.launch { home.drop(1).collect { showLimits() } }
    }

    /** The page to show when Usage opens next. */
    fun turnTo(page: UsagePage) = mutableState.update { it.copy(page = page) }

    /** What is left of the credit and the linked subscriptions, for the account menu. */
    fun readLimits() {
        readPlanLimits()
        scope.launch { loadBalance().let { balance -> mutableState.update { it.copy(balanceUsd = balance) } } }
    }

    /** Reads the linked subscriptions, or goes on with the reading under way. A failed one changes nothing. */
    fun readPlanLimits(): Job {
        val askedIn = home.value
        val before = readingLimits
        if (before?.isActive == true && limitsAskedIn == askedIn) return before
        limitsAskedIn = askedIn
        limitsAskedAt = clock.now()
        return scope.launch {
            before?.cancelAndJoin()
            val limits = api.planLimits().getOrNull() ?: return@launch
            if (home.value != askedIn) return@launch
            val now = clock.now()
            limitsAnswer = LimitsAnswer(askedIn, now, limits.map { it.copy(fetchedAt = minOf(it.fetchedAt ?: now, now)) })
            showLimits()
        }.also { readingLimits = it }
    }

    private fun answerHere() = limitsAnswer?.takeIf { it.home == home.value }

    private fun showLimits() {
        val limits = answerHere()?.limits.orEmpty().validAt(clock.now())
        mutableState.update { it.copy(limits = limits) }
    }

    /** Keeps the limits up to date for as long as it runs, which is while the app is in front. */
    suspend fun followLimits(): Unit = home.collectLatest { here ->
        showLimits()
        // One from before the app was left.
        readingLimits?.takeIf { limitsAskedIn == here }?.join()
        val age = answerHere()?.let { clock.now() - it.at }
        if (age == null || age !in Duration.ZERO..<LIMITS_FRESH) readPlanLimits().join()
        while (true) {
            val wait = nextReading() - clock.now()
            if (wait > Duration.ZERO) delay(wait.coerceAtMost(LONGEST_WAIT)) else readPlanLimits().join()
        }
    }

    private fun nextReading(): Instant {
        val now = clock.now()
        // The clock was set back.
        val asked = limitsAskedAt?.takeIf { it <= now } ?: return now
        val resets = answerHere()?.limits.orEmpty().flatMap { plan -> plan.windows.mapNotNull { it.resetsAt } }
        val afterResets = resets.flatMap { reset -> AFTER_RESET.map { reset + it } }.filter { it > asked }
        return (afterResets + (asked + LIMITS_EVERY)).min()
    }

    /** Takes numbers away as they go out of date, for as long as it runs, which is while the app can be seen. */
    suspend fun dropOldLimits(): Unit = state.map { it.limits }.distinctUntilChanged().collectLatest { shown ->
        while (shown.isNotEmpty()) {
            showLimits()
            val wait = shown.validUntil()?.let { it - clock.now() } ?: LONGEST_WAIT
            delay(wait.coerceIn(1.milliseconds, LONGEST_WAIT))
        }
    }

    /** Shows [page] and reads everything again. */
    fun open(page: UsagePage = state.value.page) {
        mutableState.update { it.copy(page = page) }
        val space = state.value.spaceId
        scope.launch { loadCatalog(space)?.let { catalog -> mutableState.update { if (it.spaceId == space) it.copy(catalog = catalog) else it } } }
        readLimits()
        readUsage()
        if (page == UsagePage.CREDIT) readCredit()
    }

    /** Turns to the activity of [spaceId], with nothing left of another Space's. [open] or [readUsage] reads it. */
    fun showSpace(spaceId: String?) {
        if (spaceId == state.value.spaceId) return
        readingUsage?.cancel()
        mutableState.update { it.inSpace(spaceId) }
    }

    /** Back from the credit to the activity. False when it is not open. */
    fun back(): Boolean {
        if (state.value.page != UsagePage.CREDIT) return false
        mutableState.update { it.copy(page = UsagePage.ACTIVITY) }
        return true
    }

    fun narrow(filter: UsageFilter) {
        mutableState.update { it.copy(filter = filter) }
        readUsage()
    }

    fun readUsage() {
        val (space, filter) = state.value.let { it.spaceId to it.filter }
        mutableState.update { it.copy(usageStale = true, usageError = null) }
        readingUsage?.cancel()
        readingUsage = scope.launch {
            val answer = activityIn(space).usage(filter)
            if (state.value.spaceId != space) return@launch
            when (answer) {
                is Nadi2Result.Failure -> mutableState.update { it.copy(usageError = answer.error) }
                is Nadi2Result.Success -> {
                    mutableState.update { it.copy(usage = answer.value, usageStale = false) }
                    // Another range may not have the chosen bot or model: then all of them show.
                    val kept = filter.copy(
                        botId = filter.botId?.takeIf { id -> answer.value.bots.any { it.id == id } },
                        model = filter.model?.takeIf { it in answer.value.modelOptions },
                    )
                    if (kept != filter) narrow(kept)
                }
            }
        }
    }

    fun narrowCredit(range: CreditRange = state.value.range, botId: String? = state.value.botId, type: CreditType? = state.value.type) {
        mutableState.update { it.copy(range = range, botId = botId, type = type) }
        readCredit()
    }

    private fun creditFilter() = state.value.let { it.range.filter().copy(botId = it.botId, type = it.type) }

    fun readCredit() {
        val filter = creditFilter()
        mutableState.update { it.copy(creditStale = true, creditError = null, calls = emptyMap(), loadingMore = false, exportError = null) }
        readingCredit?.cancel()
        readingCredit = scope.launch {
            when (val answer = api.credit(filter)) {
                is Nadi2Result.Failure -> mutableState.update { it.copy(creditError = answer.error) }
                is Nadi2Result.Success -> mutableState.update { it.copy(credit = answer.value, creditStale = false) }
            }
        }
    }

    fun loadMore() {
        val cursor = state.value.credit?.nextCursor ?: return
        if (state.value.loadingMore || state.value.creditStale) return
        val filter = creditFilter()
        mutableState.update { it.copy(loadingMore = true, creditError = null) }
        // With the list's own job, so another filter ends it.
        readingCredit = scope.launch {
            val answer = api.credit(filter, cursor)
            mutableState.update {
                when (answer) {
                    is Nadi2Result.Failure -> it.copy(loadingMore = false, creditError = answer.error)
                    is Nadi2Result.Success -> it.copy(loadingMore = false, credit = it.credit?.copy(rows = it.credit.rows + answer.value.rows, nextCursor = answer.value.nextCursor))
                }
            }
        }
    }

    /** Opens what is behind a row, or closes it: the calls of model use, or who started the computer the bots share. */
    fun toggle(row: CreditRow) {
        val key = row.key
        if (key in state.value.calls) return mutableState.update { it.copy(calls = it.calls - key) }
        mutableState.update { it.copy(calls = it.calls + (key to null), creditError = null) }
        // The row itself says who started a computer.
        if (row.kind != "model") return
        scope.launch {
            val answer = api.creditCalls(key)
            mutableState.update {
                when {
                    key !in it.calls -> it
                    answer is Nadi2Result.Success -> it.copy(calls = it.calls + (key to answer.value))
                    else -> it.copy(calls = it.calls - key, creditError = (answer as Nadi2Result.Failure).error)
                }
            }
        }
    }

    fun exportCredit() {
        if (state.value.exporting) return
        mutableState.update { it.copy(exporting = true, exportError = null) }
        scope.launch {
            val answer = api.creditCsv(creditFilter())
            mutableState.update { it.copy(exporting = false, export = answer.getOrNull(), exportError = (answer as? Nadi2Result.Failure)?.error) }
        }
    }

    /** The exported file was handed over. */
    fun exported() = mutableState.update { it.copy(export = null) }
}
