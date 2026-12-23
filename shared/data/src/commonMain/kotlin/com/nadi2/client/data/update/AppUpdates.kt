package com.nadi2.client.data.update

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class UpdatePhase {
    /** This copy cannot update itself; [UpdateState.problem] says why. */
    UNSUPPORTED,
    IDLE,
    CHECKING,

    /** There is a newer version, which is not here yet. */
    AVAILABLE,
    DOWNLOADING,

    /** Downloaded and verified; it takes this version's place on a restart. */
    READY,
    INSTALLING,
    ERROR,
}

/** Why the app did not update. */
enum class UpdateProblem {
    /** This build has no updates of its own, such as a test build. */
    TURNED_OFF,

    /** The app does not run from an installed copy. */
    NOT_INSTALLED,
    NO_RELEASES,
    MOVE_TO_APPLICATIONS,
    DISK_FULL,

    /** What was downloaded is not from who made this app. */
    UNVERIFIED,
    FAILED,
    UNREACHABLE,
}

class UpdateException(val problem: UpdateProblem, cause: Throwable? = null) : Exception(problem.name, cause)

data class UpdateState(
    val phase: UpdatePhase,
    val currentVersion: String,
    val availableVersion: String? = null,
    /** How much is downloaded, from 0 to 100. */
    val percent: Int? = null,
    val problem: UpdateProblem? = null,
    val checkedAt: Instant? = null,
    val autoUpdate: Boolean = true,
    val restartWhenIdle: Boolean = false,
) {
    val downloading: Boolean get() = phase == UpdatePhase.AVAILABLE || phase == UpdatePhase.DOWNLOADING
}

/** How a platform finds, fetches and installs a newer version. Each may throw an [UpdateException]. */
interface UpdateSource {
    /** Why this copy cannot update itself; null when it can. */
    val unsupported: UpdateProblem?

    /** The newest version there is, when it is newer than this one. */
    suspend fun newest(): String?

    /** Fetches the version [newest] found and verifies it. [onProgress] hears how much is there, from 0 to 100. */
    suspend fun download(onProgress: (Int) -> Unit)

    /** Another copy has taken this one's place on the disk while it runs. */
    fun installedElsewhere(): Boolean

    /** Puts the downloaded version in this one's place once this process has ended, and opens it when [reopen]. */
    fun installAfterQuit(reopen: Boolean)

    /** Opens what is on the disk now, once this process has ended. */
    fun openAfterQuit()
}

/**
 * The app's own updater. It looks for a newer version soon after the start and then every hour,
 * downloads it, and asks before restarting into it. Turning automatic updates off stops that; a
 * check the person asks for still downloads.
 */
class AppUpdates(
    private val source: UpdateSource,
    version: String,
    private val scope: CoroutineScope,
    /** Ends the app, so that the update can take its place. */
    private val quit: () -> Unit,
    private val preferences: LocalPreferences = InMemoryLocalPreferences(),
    /** How long nobody has touched the keyboard or the mouse. */
    private val idle: () -> Duration = { Duration.ZERO },
    /** Whether a restart would cut something off. */
    private val busy: () -> Boolean = { false },
    private val now: () -> Instant = { Clock.System.now() },
) {
    private val mutableState = MutableStateFlow(
        UpdateState(
            phase = if (source.unsupported == null) UpdatePhase.IDLE else UpdatePhase.UNSUPPORTED,
            currentVersion = version,
            problem = source.unsupported,
            autoUpdate = preferences.boolean(AUTO) ?: true,
            restartWhenIdle = preferences.boolean(WHEN_IDLE) ?: false,
        ),
    )
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()

    private var checking: Deferred<UpdateState>? = null
    private var download: Job? = null
    private var background: Job? = null
    private var idleWatch: Job? = null
    private var idleRestartTried = false
    private var started = false
    private var lastCheck: Instant? = null
    private var lastWasOffline = false

    /** The check under way is one the person asked for. */
    private var asked = false

    /** Whether this copy updates itself at all, whatever went wrong last. */
    val supported: Boolean get() = source.unsupported == null

    /** Looks for updates in the background from now on, while automatic updates are on. */
    fun start() {
        started = true
        if (supported && state.value.autoUpdate) checkInBackground(LAUNCH_CHECK_DELAY)
    }

    private fun checkInBackground(first: Duration) {
        background?.cancel()
        background = scope.launch {
            delay(first)
            while (true) {
                check(asked = false)
                delay(CHECK_INTERVAL)
            }
        }
    }

    fun setAutoUpdate(on: Boolean) {
        if (on == state.value.autoUpdate) return
        preferences.setBoolean(AUTO, on)
        idleRestartTried = false
        mutableState.update { it.copy(autoUpdate = on) }
        background?.cancel()
        if (on && started && supported) checkInBackground(Duration.ZERO)
        watchForIdle()
    }

    fun setRestartWhenIdle(on: Boolean) {
        if (on == state.value.restartWhenIdle) return
        preferences.setBoolean(WHEN_IDLE, on)
        idleRestartTried = false
        mutableState.update { it.copy(restartWhenIdle = on) }
        watchForIdle()
    }

    /**
     * Looks for a newer version, and starts downloading one it finds. A version that is on its way
     * or ready is never replaced. The answer to a person who [asked] says when the server could not be reached.
     */
    suspend fun check(asked: Boolean): UpdateState {
        if (!asked && !state.value.autoUpdate) return state.value
        checking?.takeIf { it.isActive }?.let { running ->
            if (asked) this.asked = true
            return running.await()
        }
        // Found while automatic updates were being turned off, so nothing fetched it.
        if (asked) download()
        if (!mayCheck(asked)) {
            val current = state.value
            return if (asked && current.phase == UpdatePhase.IDLE && lastWasOffline) current.copy(problem = UpdateProblem.UNREACHABLE) else current
        }
        this.asked = asked
        lastCheck = now()
        lastWasOffline = false
        mutableState.update { it.copy(phase = UpdatePhase.CHECKING, availableVersion = null, percent = null, problem = null) }
        return scope.async { runCheck() }.also { checking = it }.await()
    }

    private fun mayCheck(asked: Boolean): Boolean {
        val current = state.value
        return when (current.phase) {
            // Without any release the background checks stop, but the person may try again.
            UpdatePhase.UNSUPPORTED -> asked && supported
            UpdatePhase.IDLE, UpdatePhase.ERROR -> lastCheck?.let { now() - it >= MIN_INTERVAL } ?: true
            else -> false
        }
    }

    private suspend fun runCheck(): UpdateState {
        try {
            val version = source.newest()
            mutableState.update {
                it.copy(phase = if (version == null) UpdatePhase.IDLE else UpdatePhase.AVAILABLE, availableVersion = version, checkedAt = now())
            }
            if (version != null && (state.value.autoUpdate || asked)) download()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
        }
        return state.value
    }

    /** Downloads the version a check found, if it is not on its way already. */
    fun download() {
        if (state.value.phase != UpdatePhase.AVAILABLE) return
        mutableState.update { it.copy(phase = UpdatePhase.DOWNLOADING, percent = 0, problem = null) }
        download = scope.launch {
            try {
                source.download { percent -> mutableState.update { if (it.phase == UpdatePhase.DOWNLOADING) it.copy(percent = percent.coerceIn(0, 100)) else it } }
                idleRestartTried = false
                mutableState.update { it.copy(phase = UpdatePhase.READY, percent = 100, problem = null) }
                watchForIdle()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed(e)
            }
        }
    }

    /** Waits for the download under way. */
    suspend fun downloaded(): UpdateState {
        download?.join()
        return state.value
    }

    private fun failed(error: Exception) {
        val problem = (error as? UpdateException)?.problem ?: UpdateProblem.FAILED
        val duringCheck = state.value.phase == UpdatePhase.CHECKING
        lastWasOffline = problem == UpdateProblem.UNREACHABLE
        mutableState.update {
            val failed = it.copy(percent = null, problem = problem, checkedAt = now())
            when {
                // Being offline passes by itself, so only a person who asked hears of it.
                problem == UpdateProblem.UNREACHABLE -> failed.copy(phase = UpdatePhase.IDLE, problem = problem.takeIf { asked })
                problem == UpdateProblem.MOVE_TO_APPLICATIONS || problem == UpdateProblem.NO_RELEASES && duringCheck -> failed.copy(phase = UpdatePhase.UNSUPPORTED, availableVersion = null)
                problem == UpdateProblem.NO_RELEASES -> failed.copy(phase = UpdatePhase.ERROR, problem = UpdateProblem.FAILED)
                else -> failed.copy(phase = UpdatePhase.ERROR)
            }
        }
    }

    /** Restarts into the downloaded version. When that fails it stays ready, to try again. */
    fun restart() {
        if (state.value.phase != UpdatePhase.READY) return
        mutableState.update { it.copy(phase = UpdatePhase.INSTALLING, problem = null) }
        try {
            // Another copy already took this one's place: open that one, not what was downloaded.
            if (source.installedElsewhere()) source.openAfterQuit() else source.installAfterQuit(reopen = true)
        } catch (e: Exception) {
            idleRestartTried = true
            mutableState.update { it.copy(phase = UpdatePhase.READY, problem = (e as? UpdateException)?.problem ?: UpdateProblem.FAILED) }
            return
        }
        quit()
    }

    /** The person quits: a downloaded version takes this one's place without opening again. */
    fun quitting() {
        if (state.value.phase != UpdatePhase.READY) return
        mutableState.update { it.copy(phase = UpdatePhase.INSTALLING) }
        // What was downloaded stays, for the next start.
        runCatching { if (!source.installedElsewhere()) source.installAfterQuit(reopen = false) }
    }

    /** Waits for a quiet moment to restart in, if the person chose that. */
    private fun watchForIdle() {
        val current = state.value
        val wanted = current.autoUpdate && current.restartWhenIdle && current.phase == UpdatePhase.READY && !idleRestartTried
        idleWatch?.cancel()
        if (!wanted) return
        idleWatch = scope.launch {
            while (true) {
                delay(IDLE_POLL)
                if (state.value.phase != UpdatePhase.READY) return@launch
                if (idle() < IDLE_AFTER || busy()) continue
                // One try: after a failed one the person restarts the app.
                idleRestartTried = true
                restart()
                return@launch
            }
        }
    }

    companion object {
        /** So that a cold start does not share the network with a check. */
        val LAUNCH_CHECK_DELAY = 8.seconds
        val CHECK_INTERVAL = 1.hours
        val MIN_INTERVAL = 60.seconds
        val IDLE_POLL = 60.seconds
        val IDLE_AFTER = 30.minutes
        private const val AUTO = "updates.auto"
        private const val WHEN_IDLE = "updates.restartWhenIdle"
    }
}

/** Whether [version] comes after [current]. Only plain versions like 2.1.0 are ever offered. */
fun isNewerVersion(version: String, current: String): Boolean {
    val new = parts(version) ?: return false
    val old = parts(current.substringBefore('-')) ?: return false
    for (i in 0 until maxOf(new.size, old.size)) {
        val order = new.getOrElse(i) { 0 }.compareTo(old.getOrElse(i) { 0 })
        if (order != 0) return order > 0
    }
    return false
}

private fun parts(version: String): List<Int>? =
    version.takeIf { VERSION.matches(it) }?.split('.')?.map { it.toInt() }

private val VERSION = Regex("\\d{1,6}(\\.\\d{1,6}){0,3}")
