package com.nadi2.client.computer.host

import com.nadi2.client.computer.ComputerUseBackend
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computer.ComputerProblem
import com.nadi2.client.data.prefs.LocalPreferences
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/** Where this computer keeps the bots' folders, and where its helper is. */
class MacBotComputerFiles(val root: Path, val helper: Path, val home: Path = Path.of(System.getProperty("user.home")))

/**
 * This Mac for the bots of the person signed in. While it is on there is a line to the server, over which the
 * bots' work arrives, and the helper runs once one needs the screen. While it is off there is neither.
 *
 * Off, signing out and quitting are the same stop, and it does not wait for the server or for anything else.
 */
class MacBotComputer internal constructor(
    private val session: SessionManager,
    private val secrets: SecureStore,
    private val preferences: LocalPreferences,
    private val scope: CoroutineScope,
    private val files: MacBotComputerFiles,
    private val permissions: MacPermissions,
    private val startHelper: suspend () -> ComputerUseBackend,
    private val openPage: (String) -> Unit,
    mac: ThisMac,
    private val times: ConnectionTimes,
    private val environment: Map<String, String>,
) : BotComputer {
    constructor(session: SessionManager, secrets: SecureStore, preferences: LocalPreferences, scope: CoroutineScope, files: MacBotComputerFiles) : this(
        session, secrets, preferences, scope, files, MacSystem, { HelperBackend.start(files.helper) },
        openPage = { ProcessBuilder("/usr/bin/open", it).start() },
        ThisMac(), ConnectionTimes(), System.getenv(),
    )

    @Serializable
    private class Me(val userId: String)

    private data class Account(val config: Nadi2Config, val userId: String)

    /** One time that it is on: what runs, and the way to stop it. */
    private class Serving(val runner: HostRunner, val screen: HostScreen) {
        /** Commands and copies end before this returns. */
        fun stop() = runner.close()
    }

    private val mutableState = MutableStateFlow(BotComputerState())
    override val state: StateFlow<BotComputerState> = mutableState.asStateFlow()
    override val systemVersion: Int = System.getProperty("os.version").substringBefore('.').toIntOrNull() ?: 0

    private val account = MutableStateFlow<Account?>(null)

    /** Which time it is on, as each one starts afresh; null while it is off. */
    private val on = MutableStateFlow<Int?>(null)
    private val turns = AtomicInteger()
    private val pairing = Pairing(secrets, mac)

    @Volatile
    private var serving: Serving? = null

    /** Whether the person turned it on just now, so a pairing from an earlier time may be out of date. */
    @Volatile
    private var turnedOnNow = false

    /** Whether a bot's work runs here, which a restart of the app would cut off. */
    val working: Boolean get() = serving?.runner?.working == true

    init {
        session.onSigningOut = ::stopNow
        scope.launch { session.state.collectLatest(::follow) }
        scope.launch {
            combine(account, on) { account, on -> if (account != null && on != null) account to on else null }.distinctUntilChanged().collectLatest { if (it != null) serve(it.first, it.second) }
        }
    }

    override fun turnOn() {
        val account = account.value ?: return
        preferences.setBoolean(choice(account), true)
        turnedOnNow = true
        mutableState.update { it.copy(on = true, connected = false, problem = null) }
        on.value = turns.incrementAndGet()
    }

    override fun turnOff() {
        account.value?.let { preferences.setBoolean(choice(it), false) }
        stopNow()
        mutableState.update { if (it.on == null) it else it.copy(on = false) }
    }

    /** Ends everything for good, for when the app ends. Returns once keys and mouse are let go of. */
    fun quit() {
        val screen = serving?.screen
        stopNow()
        if (screen != null) runBlocking { withTimeoutOrNull(QUIT_MILLIS) { screen.close() } }
    }

    /** The one stop. What the person chose is not changed by it. */
    private fun stopNow() {
        serving?.stop()
        on.value = null
        mutableState.update { it.copy(connected = false, problem = null) }
    }

    /** Learns whose choice counts. The server is asked only the first time after a sign-in. */
    private suspend fun follow(state: SessionState) {
        if (state !is SessionState.SignedIn) {
            val before = account.value
            stopNow()
            account.value = null
            mutableState.update { BotComputerState(allowed = it.allowed) }
            // The server ended this pairing with the sign-in it came from.
            before?.let { pairing.forget(it.config) }
            return
        }
        // Another token for the same person, as after a new password, changes nothing here.
        if (account.value?.config == state.config) return remember(state, checkNotNull(account.value).userId)
        var pause = times.firstRetryMillis
        while (true) {
            val userId = remembered(state) ?: (session.appTransport().get("/me", emptyList(), Me.serializer()) as? Nadi2Result.Success)?.value?.userId
            if (userId != null) {
                remember(state, userId)
                val account = Account(state.config, userId)
                val chosen = preferences.boolean(choice(account)) == true
                this.account.value = account
                on.value = if (chosen) turns.incrementAndGet() else null
                mutableState.update { it.copy(on = chosen) }
                return
            }
            delay(pause.milliseconds)
            pause = minOf(pause * 2, times.lastRetryMillis)
        }
    }

    private suspend fun serve(account: Account, turn: Int) {
        val userHome = files.home
        val shellPath = ShellPath(scope, userHome, environment["SHELL"]?.takeIf { it.isNotEmpty() } ?: "/bin/zsh", environment)
        val screen = HelperScreen(scope, MacApps(userHome), permissions, startHelper)
        val runner = HostRunner(files.root, userHome, Terminal(userHome, shellPath, environment), UserFiles(userHome), FolderFacts(userHome) { environment }, screen)
        val serving = Serving(runner, screen)
        this.serving = serving
        try {
            // Turned off in the moment before.
            if (on.value != turn) return
            shellPath.refresh()
            var pause = times.firstRetryMillis
            while (true) {
                val known = pairing.saved(account.config, account.userId)
                val token = (session.state.value as? SessionState.SignedIn)?.token
                val answer = if (known != null) PairAnswer.Ok(known) else pairing.pair(session.appTransport(), account.userId)
                if (answer !is PairAnswer.Ok) {
                    // Signs the person out if the account is refused as well, which ends this too.
                    if (answer is PairAnswer.SignInRefused && token != null) session.onSessionRefused(token)
                    show(serving) { it.copy(problem = (answer as? PairAnswer.Refused)?.problem ?: ComputerProblem.OFFLINE) }
                    delay(pause.milliseconds)
                    pause = minOf(pause * 2, times.lastRetryMillis)
                    continue
                }
                val paired = answer.paired
                var reached = false
                val line = ServerConnection(account.config, paired.token, runner, times) { connected ->
                    if (connected) {
                        reached = true
                        turnedOnNow = false
                    }
                    show(serving) { it.copy(connected = connected, problem = ComputerProblem.OFFLINE.takeIf { !connected }) }
                }
                val end = line.run()
                pairing.forget(account.config)
                // Removed by the person, from the web or another device: this app does not add it again by itself.
                if (end == Revoked.REMOVED && !(turnedOnNow && known != null && !reached)) {
                    scope.launch { if (on.value == turn) turnOff() }
                    return
                }
                if (reached) pause = times.firstRetryMillis
                show(serving) { it.copy(connected = false, problem = null) }
                delay(pause.milliseconds)
                pause = minOf(pause * 2, times.lastRetryMillis)
            }
        } finally {
            serving.stop()
            withContext(NonCancellable) { screen.close() }
            if (this.serving === serving) this.serving = null
        }
    }

    /** What an earlier time says after it ended is not shown. */
    private fun show(from: Serving, change: (BotComputerState) -> BotComputerState) = mutableState.update { if (serving === from && on.value != null) change(it) else it }

    override fun openSettings(permission: ComputerPermission) {
        scope.launch(Dispatchers.IO) {
            val page = when (permission) {
                ComputerPermission.SCREEN_RECORDING -> "Privacy_ScreenCapture".also { permissions.askScreenRecording() }
                ComputerPermission.ACCESSIBILITY -> "Privacy_Accessibility".also { permissions.askAccessibility() }
            }
            openPage("x-apple.systempreferences:com.apple.preference.security?$page")
        }
    }

    override suspend fun watchPermissions() {
        var look = 0
        while (true) {
            val allowed = withContext(Dispatchers.IO) { allowed(askHelper = look++ % LOOKS_PER_HELPER == 0) }
            mutableState.update { it.copy(allowed = allowed) }
            delay(LOOK_MILLIS.milliseconds)
        }
    }

    /**
     * macOS tells an app that runs that it may record the screen only once it was opened again. A program that
     * starts now is told at once, so a new helper is asked, while this is on.
     */
    private suspend fun allowed(askHelper: Boolean): Set<ComputerPermission> {
        val accessibility = permissions.accessibility()
        var screen = permissions.screenRecording() || state.value.allowed.orEmpty().contains(ComputerPermission.SCREEN_RECORDING)
        if (!screen && askHelper && state.value.on == true) {
            screen = try {
                val helper = startHelper()
                try {
                    helper.permissions().screenRecording
                } finally {
                    helper.close()
                }
            } catch (_: ComputerUseException) {
                false
            }
        }
        return setOfNotNull(ComputerPermission.SCREEN_RECORDING.takeIf { screen }, ComputerPermission.ACCESSIBILITY.takeIf { accessibility })
    }

    private fun choice(account: Account) = "computer.allowed:${account.config.baseUrl.trimEnd('/').lowercase()}:${account.userId}"

    private fun remembered(state: SessionState.SignedIn): String? = preferences.string(ACCOUNT)?.split(' ')?.takeIf { it.size == 2 && it[0] == mark(state) }?.get(1)

    private fun remember(state: SessionState.SignedIn, userId: String) = preferences.setString(ACCOUNT, "${mark(state)} $userId")

    /** Names a sign-in without telling its token. */
    private fun mark(state: SessionState.SignedIn) = MessageDigest.getInstance("SHA-256").digest("${state.config.baseUrl} ${state.token}".toByteArray()).hex().take(32)

    private companion object {
        const val ACCOUNT = "computer.account"
        const val LOOK_MILLIS = 1_000L

        /** Starting a helper costs more than asking the system. */
        const val LOOKS_PER_HELPER = 3

        /** Longer than the helper has to let go of everything. */
        const val QUIT_MILLIS = 5_000L
    }
}
