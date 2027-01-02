package com.nadi2.client.computer.host

import com.nadi2.client.computer.ComputerUseBackend
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.apps.AppHelper
import com.nadi2.client.computer.apps.MacAppHelper
import com.nadi2.client.computer.apps.MacBotApps
import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.SharedHelper
import com.nadi2.client.computer.live.LiveHome
import com.nadi2.client.computer.live.LivePermissions
import com.nadi2.client.computer.live.LiveWindows
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.computer.ComputerApps
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computer.ComputerProblem
import com.nadi2.client.data.computer.ComputerQuestion
import com.nadi2.client.data.computers.BotAccessMode
import com.nadi2.client.data.computers.PairedDevicesApi
import com.nadi2.client.data.live.LiveSession
import com.nadi2.client.data.live.LiveStart
import com.nadi2.client.data.point.OwnPanels
import com.nadi2.client.data.prefs.LocalPreferences
import java.io.IOException
import java.nio.channels.FileChannel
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

/** Where this computer keeps the bots' folders, and where its helpers are. Without [apps] bots get none of the Mac's own apps. */
class MacBotComputerFiles(val root: Path, val helper: Path, val home: Path = Path.of(System.getProperty("user.home")), val apps: Path? = null)

/**
 * This Mac for the bots of the person signed in, with its own apps ([MacBotApps]). While it is on there is a line to the server, over which the
 * bots' work arrives, and the helper runs once one needs the screen. While it is off there is neither.
 *
 * Before the person chose either way there is the line, so that a bot can ask, but nothing runs: a bot's work
 * waits for their answer to one question, see [AskFirst]. Allow lets it through on the same line, Cancel turns
 * it off for good and gives the pairing back, and closing the question refuses only what waits.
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
    /** Only for asking what the system allows. */
    private val startCheck: suspend () -> ComputerUseBackend,
    private val openPage: (String) -> Unit,
    mac: ThisMac,
    private val times: ConnectionTimes,
    private val environment: Map<String, String>,
    appHelper: AppHelper? = files.apps?.let { MacAppHelper(it) },
    startLive: suspend () -> LiveWindows,
    isPersons: (maker: Long) -> Boolean = { it == 0L },
) : BotComputer {
    constructor(session: SessionManager, secrets: SecureStore, preferences: LocalPreferences, scope: CoroutineScope, files: MacBotComputerFiles, /** What the rest of the app uses too. */ helper: SharedHelper, /** Whether a click or key that this process made is the person's. */ isPersons: (maker: Long) -> Boolean) : this(
        session, secrets, preferences, scope, files, MacSystem, { HelperBackend.start(helper) }, { HelperBackend.start(files.helper) },
        openPage = { ProcessBuilder("/usr/bin/open", it).start() },
        ThisMac(), ConnectionTimes(), System.getenv(), startLive = { LiveWindows.start(helper) }, isPersons = isPersons,
    )

    @Serializable
    private class Me(val userId: String)

    private data class Account(val config: Nadi2Config, val userId: String)

    /** One time that it is on, or that a bot can ask: what runs, and the way to stop it. */
    private class Serving(val account: Account, val runner: HostRunner, val screen: HostScreen, val shellPath: ShellPath, val gate: AskFirst?) {
        val answers: HostAnswers get() = gate ?: runner

        /** Whether bots use it, rather than only ask. */
        val allowed: Boolean get() = gate?.allowed ?: true

        /** What the server calls this computer; null until it is paired. */
        @Volatile var deviceId: String? = null

        /** What the line says, which is shown only once bots use it. */
        @Volatile var connected = false

        @Volatile var problem: ComputerProblem? = null

        @Volatile private var stopped = false

        /** Cancel was pressed: the pairing goes back to the server once the line is closed. */
        @Volatile var givesBack = false

        /** What a live session is for here; null while bots cannot use it. */
        val home: LiveHome? get() = deviceId?.takeIf { connected && allowed && !stopped }?.let { LiveHome(account.userId, it) }

        /** Commands and copies end before this returns, and nothing that waits starts. */
        fun stop() {
            stopped = true
            gate?.close()
            runner.close()
        }
    }

    private val mutableState = MutableStateFlow(BotComputerState())
    override val state: StateFlow<BotComputerState> = mutableState.asStateFlow()
    override val systemVersion: Int = System.getProperty("os.version").substringBefore('.').toIntOrNull() ?: 0

    override val apps: ComputerApps? = appHelper?.let { helper -> MacBotApps(helper, isOn = { state.value.on == true }, messagesOn = { state.value.messages }, accessOf = ::accessOf) }

    /** Keeps the bots off this Mac while the person answers what only they may. */
    val hold = BotHold()

    /** The app's own panels over other apps, which make way for a bot. */
    @Volatile var panels: OwnPanels = OwnPanels.None

    private val livePermissions = LivePermissions(scope, startLive, permissions::screenLocked, hold, isPersons = isPersons, panels = { panels })

    /** Live Assist, which works while bots can use this computer and there is a line to the server. */
    val live: LiveStart get() = livePermissions

    /** The session that came of it, for its bar. */
    val liveSession: LiveSession get() = livePermissions

    private val account = MutableStateFlow<Account?>(null)

    /** Which time it is on, as each one starts afresh; null while it is off. */
    private val on = MutableStateFlow<Int?>(null)
    private val turns = AtomicInteger()
    private val questions = AtomicInteger()

    /** The person's choices, each decided and saved before the next, so the one saved last is the one that counts. */
    private val choosing = Any()
    private val pairing = Pairing(secrets, mac)
    override val serverId: String? get() = pairing.deviceId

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

    override fun turnOn(): Unit = synchronized(choosing) {
        val account = account.value ?: return
        // A bot could ask: on is saved only once this yes counts, not after a Cancel, a sign out or a closed line.
        val asking = serving?.takeIf { it.account == account && on.value != null && it.gate?.allowed == false }
        if (asking != null) {
            if (letThrough(asking)) preferences.setBoolean(choice(account), true)
            return
        }
        preferences.setBoolean(choice(account), true)
        turnedOnNow = true
        mutableState.update { it.copy(on = true, connected = false, problem = null) }
        on.value = turns.incrementAndGet()
    }

    override fun allow(question: ComputerQuestion): Unit = synchronized(choosing) {
        val serving = asked(question) ?: return
        // Saved once the gate let it through, so a lost race leaves nothing saved.
        if (letThrough(serving)) preferences.setBoolean(choice(serving.account), true)
    }

    override fun refuse(question: ComputerQuestion): Unit = synchronized(choosing) {
        val serving = asked(question) ?: return
        // Decided first, so that nothing that waits can still run.
        if (serving.gate?.refuse() != true) return
        preferences.setBoolean(choice(serving.account), false)
        serving.givesBack = true
        stopNow()
        mutableState.update { it.copy(on = false, question = null) }
    }

    override fun putOff(question: ComputerQuestion) {
        val serving = asked(question) ?: return
        serving.gate?.putOff()
        mutableState.update { if (it.question == question) it.copy(question = null) else it }
    }

    /** The time that serves the account whose bot asked [question], while it is still the one asked. */
    private fun asked(question: ComputerQuestion): Serving? = serving?.takeIf { state.value.question == question && it.account == account.value && it.gate?.undecided == true }

    /**
     * Allowed while a bot could ask: what waits goes ahead on the same pairing and line, which stay as they are.
     * False when the gate was decided otherwise first.
     */
    private fun letThrough(serving: Serving): Boolean {
        if (serving.gate?.allow() != true) return false
        serving.shellPath.refresh()
        mutableState.update { it.copy(on = true, question = null, connected = serving.connected, problem = serving.problem) }
        livePermissions.home = serving.home
        return true
    }

    /** The first bot that waits opens the question, of the account it asked. */
    private fun ask(serving: Serving, botId: String) = mutableState.update {
        if (this.serving === serving && it.question == null && serving.gate?.undecided == true) it.copy(question = ComputerQuestion(botId, questions.incrementAndGet())) else it
    }

    override fun turnOff(): Unit = synchronized(choosing) {
        account.value?.let {
            preferences.setBoolean(choice(it), false)
            preferences.setBoolean(messagesChoice(it), false)
        }
        stopNow()
        mutableState.update { if (it.on == null) it else it.copy(on = false, messages = false) }
    }

    override fun letMessages(on: Boolean): Unit = synchronized(choosing) {
        val account = account.value ?: return
        if (state.value.on != true) return
        preferences.setBoolean(messagesChoice(account), on)
        mutableState.update { it.copy(messages = on) }
    }

    /** What the person chose for a bot and this computer. A bot the server does not name gets nothing. */
    private suspend fun accessOf(botId: String): BotAccessMode? {
        val deviceId = serving?.deviceId ?: return null
        val bots = PairedDevicesApi(session.appTransport()).bots(deviceId) as? Nadi2Result.Success ?: return null
        return bots.value.firstOrNull { it.botId == botId }?.mode ?: BotAccessMode.NEVER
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
        livePermissions.home = null
        livePermissions.leave()
        mutableState.update { it.copy(connected = false, problem = null, question = null) }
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
                // So that a question asked here says where, also while it is off.
                pairing.saved(account.config, userId)
                // Never chosen, a bot can ask; a choice of off, also one the web made, is kept.
                val chosen = preferences.boolean(choice(account)) ?: false.takeIf { saidNoBefore(account) }
                this.account.value = account
                on.value = if (chosen != false) turns.incrementAndGet() else null
                mutableState.update { it.copy(on = chosen == true, messages = chosen == true && preferences.boolean(messagesChoice(account)) == true) }
                return
            }
            delay(pause.milliseconds)
            pause = minOf(pause * 2, times.lastRetryMillis)
        }
    }

    private suspend fun serve(account: Account, turn: Int) {
        val userHome = files.home
        val shellPath = ShellPath(scope, userHome, environment["SHELL"]?.takeIf { it.isNotEmpty() } ?: "/bin/zsh", environment)
        val screen = HelperScreen(scope, MacApps(userHome), permissions, startHelper, hold = hold, panels = { panels })
        var made: Serving? = null
        val runner = HostRunner(files.root, userHome, Terminal(userHome, shellPath, environment, hold), UserFiles(userHome), FolderFacts(userHome) { environment }, screen, live = livePermissions, home = { made?.home })
        val gate = if (preferences.boolean(choice(account)) == null) AskFirst(runner, asks = { botId -> made?.let { ask(it, botId) } }) else null
        val serving = Serving(account, runner, screen, shellPath, gate).also { made = it }
        this.serving = serving
        try {
            // Turned off in the moment before.
            if (on.value != turn) return
            // Not even the login shell is asked for its path before the person allows it.
            if (gate == null) shellPath.refresh()
            var pause = times.firstRetryMillis
            while (true) {
                val known = pairing.saved(account.config, account.userId)
                val token = (session.state.value as? SessionState.SignedIn)?.token
                val answer = if (known != null) PairAnswer.Ok(known) else pairing.pair(session.appTransport(), account.userId)
                if (answer !is PairAnswer.Ok) {
                    // Signs the person out if the account is refused as well, which ends this too.
                    if (answer is PairAnswer.SignInRefused && token != null) session.onSessionRefused(token)
                    show(serving, connected = false, problem = (answer as? PairAnswer.Refused)?.problem ?: ComputerProblem.OFFLINE)
                    delay(pause.milliseconds)
                    pause = minOf(pause * 2, times.lastRetryMillis)
                    continue
                }
                val paired = answer.paired
                serving.deviceId = paired.deviceId
                var reached = false
                val line = ServerConnection(account.config, paired.token, serving.answers, times) { connected ->
                    if (connected) {
                        reached = true
                        turnedOnNow = false
                    }
                    show(serving, connected, ComputerProblem.OFFLINE.takeIf { !connected })
                }
                val end = line.run()
                serving.deviceId = null
                pairing.forget(account.config)
                // Removed by the person, from the web or another device: this app does not add it again by itself.
                if (end == Revoked.REMOVED && !(turnedOnNow && known != null && !reached)) {
                    scope.launch { if (on.value == turn) turnOff() }
                    return
                }
                if (reached) pause = times.firstRetryMillis
                show(serving, connected = false, problem = null)
                delay(pause.milliseconds)
                pause = minOf(pause * 2, times.lastRetryMillis)
            }
        } finally {
            serving.stop()
            if (this.serving === serving) livePermissions.home = null
            withContext(NonCancellable) {
                screen.close()
                // Once the refusals went out over the line, so that the server takes no more requests for it.
                if (serving.givesBack) pairing.giveBack(account.config, account.userId)
            }
            if (this.serving === serving) this.serving = null
        }
    }

    /**
     * What an earlier time says after it ended is not shown, and nothing is said before the person allowed it:
     * the switch is off, and a refused pairing is not their concern then.
     */
    private fun show(from: Serving, connected: Boolean, problem: ComputerProblem?) {
        from.connected = connected
        from.problem = problem
        if (serving === from) livePermissions.home = from.home.takeIf { on.value != null }
        mutableState.update { if (serving === from && on.value != null && from.allowed) it.copy(connected = connected, problem = problem) else it }
    }

    override fun openSettings(permission: ComputerPermission) {
        scope.launch(Dispatchers.IO) {
            val page = when (permission) {
                ComputerPermission.SCREEN_RECORDING -> "Privacy_ScreenCapture".also { permissions.askScreenRecording() }
                ComputerPermission.ACCESSIBILITY -> "Privacy_Accessibility".also { permissions.askAccessibility() }
                // macOS asks nobody for this one. An app it once refused is in the list by itself.
                ComputerPermission.FULL_DISK_ACCESS -> "Privacy_AllFiles".also { readsMessages() }
            }
            openPage("x-apple.systempreferences:com.apple.preference.security?$page")
        }
    }

    override suspend fun watchPermissions(screen: Boolean) {
        var look = 0
        while (true) {
            val allowed = withContext(Dispatchers.IO) { allowed(askHelper = screen && look++ % LOOKS_PER_HELPER == 0) }
            mutableState.update { it.copy(allowed = allowed) }
            delay(LOOK_MILLIS.milliseconds)
        }
    }

    /**
     * macOS tells an app that runs that it may record the screen only once it was opened again. A program that
     * starts now is told at once, so a new helper is asked. Point and Ask needs it too, so also while this is off.
     * It takes no picture, so it blocks no other.
     */
    private suspend fun allowed(askHelper: Boolean): Set<ComputerPermission> {
        val accessibility = permissions.accessibility()
        var screen = permissions.screenRecording() || state.value.allowed.orEmpty().contains(ComputerPermission.SCREEN_RECORDING)
        if (!screen && askHelper) {
            screen = try {
                val helper = startCheck()
                try {
                    helper.permissions().screenRecording
                } finally {
                    helper.close()
                }
            } catch (_: ComputerUseException) {
                false
            }
        }
        return setOfNotNull(
            ComputerPermission.SCREEN_RECORDING.takeIf { screen },
            ComputerPermission.ACCESSIBILITY.takeIf { accessibility },
            // Not looked at before the person lets bots use Messages.
            ComputerPermission.FULL_DISK_ACCESS.takeIf { state.value.messages && readsMessages() },
        )
    }

    /** Whether macOS lets the app open the file Messages keeps its texts in. Nothing of it is read. */
    private fun readsMessages(): Boolean = try {
        FileChannel.open(files.home.resolve("Library/Messages/chat.db")).close()
        true
    } catch (_: IOException) {
        false
    }

    /** Off, chosen while the server had its former address. A yes from then is asked for again. */
    private fun saidNoBefore(account: Account) = account.config.baseUrl == Nadi2Config.DEFAULT_BASE_URL &&
        Nadi2Config.FORMER_BASE_URLS.any { preferences.boolean(choice(Account(Nadi2Config(it), account.userId))) == false }

    private fun choice(account: Account) = "computer.allowed:${account.config.baseUrl.trimEnd('/').lowercase()}:${account.userId}"

    private fun messagesChoice(account: Account) = "computer.messages:${account.config.baseUrl.trimEnd('/').lowercase()}:${account.userId}"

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
