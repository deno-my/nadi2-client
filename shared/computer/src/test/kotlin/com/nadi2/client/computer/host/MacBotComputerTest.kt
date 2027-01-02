package com.nadi2.client.computer.host

import com.nadi2.client.computer.apps.AppReply
import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.fakeHelper
import com.nadi2.client.computer.live.LiveWindows
import com.nadi2.client.computer.live.liveFake
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computer.ComputerProblem
import com.nadi2.client.data.computer.ComputerQuestion
import com.nadi2.client.data.live.LiveAnswer
import com.nadi2.client.data.live.LiveGrant
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The whole of it but the page: a person's session, a server on this computer, real commands in a temporary folder, and a helper that is not one. */
class MacBotComputerTest {
    private val server = FakeDeviceServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val base: Path = Files.createTempDirectory("nadi2-mac").toRealPath()
    private val config = Nadi2Config(server.address)
    private val secrets = InMemorySecureStore()
    private val preferences = Racing()

    /** Saved choices, where something else can happen in the moment before on is saved. */
    private class Racing(private val kept: LocalPreferences = InMemoryLocalPreferences()) : LocalPreferences by kept {
        @Volatile var beforeOn: (() -> Unit)? = null

        override fun setBoolean(key: String, value: Boolean) {
            if (value) beforeOn?.also { beforeOn = null }?.invoke()
            kept.setBoolean(key, value)
        }
    }

    /**
     * Runs [then] in the moment before on is saved, once [id] was answered or a second went by: an answer that
     * counts lets the bot's request through before anything is saved.
     */
    private fun beforeOnIsSaved(id: String, then: () -> Unit) {
        preferences.beforeOn = {
            val until = System.nanoTime() + 1_000_000_000L
            while (!server.ended(id) && System.nanoTime() < until) Thread.sleep(10)
            then()
        }
    }
    private val liveLog: Path = Files.createFile(base.resolve("live.log"))
    private val permissions = Permissions()
    private val helpers = CopyOnWriteArrayList<HelperBackend>()
    private val checks = CopyOnWriteArrayList<HelperBackend>()
    private val toldApps = CopyOnWriteArrayList<String>()
    private var botAccess = """[{"botId":"allowed","mode":"allow"},{"botId":"never","mode":"never"}]"""
    private val opened = CopyOnWriteArrayList<String>()
    private val asked = CopyOnWriteArrayList<Pair<String, JsonObject>>()
    private var userId = "user-1"
    private var pairs = 0
    private var refusal: String? = null

    /** Keys the server refuses for good, how many more it takes, and how many answers get lost on the way. */
    private val taken = CopyOnWriteArraySet<String>()
    private var takes = 0
    private var lostAnswers = 0
    private var signOutTakes = 0L

    /** Whether the server knows the app's own sign-in, and whether it lets it pair. */
    private var signInWorks = true
    private var pairingIsAllowed = true
    private val computers = mutableListOf<MacBotComputer>()

    private val engine = MockEngine { request ->
        val body = String(request.body.toByteArray())
        val path = request.url.encodedPath
        asked += path to (if (body.startsWith("{")) json(body).jsonObject else JsonObject(emptyMap()))
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        when {
            !signInWorks || !pairingIsAllowed && path == "/api/app/devices/pair" -> respond("""{"defined":false,"code":"UNAUTHORIZED","status":401,"message":"No"}""", HttpStatusCode.Unauthorized, json)
            path == "/api/app/me" -> respond("""{"userId":"$userId","email":"a@example.com","name":"Aminah","ticketBoardEnabled":false}""", headers = json)
            path == "/api/app/devices/d1/bots" -> respond("""{"bots":$botAccess}""", headers = json)
            path == "/api/app/devices/pair" -> {
                val key = asked.last().second.getValue("pairingKey").jsonPrimitive.content
                if (takes > 0 && taken.add(key)) takes--
                val no = if (key in taken) "PAIRING_KEY_TAKEN" else refusal
                when {
                    no != null -> respond("""{"defined":false,"code":"$no","status":409,"message":"No"}""", HttpStatusCode.Conflict, json)
                    lostAnswers > 0 -> {
                        lostAnswers--
                        throw IOException("the answer was lost")
                    }
                    else -> respond("""{"deviceId":"d${++pairs}","userId":"$userId","token":"computer-$pairs","reused":true}""", HttpStatusCode.Created, json)
                }
            }
            else -> {
                delay(signOutTakes)
                respond("{}", headers = json)
            }
        }
    }
    private val session = SessionManager(SessionTokenStore(secrets), { null }, config, engine)

    @AfterTest
    fun tearDown() {
        computers.forEach { it.quit() }
        scope.cancel()
        server.close()
        base.toFile().deleteRecursively()
    }

    private class Permissions : MacPermissions {
        @Volatile var screen = true
        @Volatile var accessibility = true
        val asked = CopyOnWriteArrayList<String>()
        override fun screenRecording() = screen
        override fun accessibility() = accessibility
        override fun askScreenRecording() { asked += "screen" }
        override fun askAccessibility() { asked += "accessibility" }
        override fun screenLocked() = false
    }

    private fun computer(store: SecureStore = secrets, helper: String = "works", times: ConnectionTimes = ConnectionTimes(20, 100, 30_000), session: SessionManager = this.session): MacBotComputer {
        val home = Files.createDirectories(base.resolve("home"))
        return MacBotComputer(
            session, store, preferences, scope, MacBotComputerFiles(base.resolve("computers"), Path.of("/none"), home), permissions,
            startHelper = { HelperBackend.start(fakeHelper(helper)).also { helpers += it } },
            startCheck = { HelperBackend.start(fakeHelper(helper)).also { checks += it } },
            openPage = { opened += it },
            ThisMac { command -> if ("ioreg" in command.first()) "\"IOPlatformUUID\" = \"ABC\"" else "Aminah's Mac\n" },
            times,
            mapOf("PATH" to "/usr/bin:/bin", "SHELL" to "/bin/sh", "HOME" to home.toString()),
            appHelper = { app, command, _ ->
                toldApps += "$app $command"
                AppReply.Ok(json("[]"))
            },
            startLive = { LiveWindows(liveFake(liveLog, """{"window":11,"pid":100,"started_ms":5,"app":"Notes","title":"Plan","bounds":[100,100,400,300]}""").also { helpers += it }) },
        ).also { computers += it }
    }

    /** What the person chose here before, for the account signed in; null for never. */
    private fun chose(value: Boolean?, user: String = userId) {
        val key = "computer.allowed:${config.baseUrl.trimEnd('/').lowercase()}:$user"
        // Each test has its own preferences, where nothing was chosen yet.
        if (value != null) preferences.setBoolean(key, value)
    }

    private fun choice(user: String = userId): Boolean? = preferences.boolean("computer.allowed:${config.baseUrl.trimEnd('/').lowercase()}:$user")

    /** Signed in with the switch off, as the tests of the switch begin; [chosen] null for a person who never chose. */
    private suspend fun signedIn(times: ConnectionTimes = ConnectionTimes(20, 100, 30_000), chosen: Boolean? = false): MacBotComputer {
        chose(chosen)
        SessionTokenStore(secrets).saveToken(config, "n2app_one")
        val computer = computer(times = times)
        session.restore()
        eventually("the account is known") { computer.state.value.on != null }
        return computer
    }

    private suspend fun turnedOn(): MacBotComputer = signedIn().also {
        it.turnOn()
        eventually("bots can reach it") { it.state.value.connected }
    }

    /** Starts a command that goes on, and answers the number of the program it started. */
    private suspend fun commandRuns(id: String = "run"): String {
        server.ask("ready", """{"method":"provision","botId":"bot"}""")
        eventually("the folder is ready") { server.ended("ready") }
        server.ask(id, execute("sleep 100 & echo \$!; wait"))
        eventually("the command runs") { server.answers(id).isNotEmpty() }
        return server.answers(id).first().getValue("value").jsonObject.getValue("data").jsonPrimitive.content
    }

    @Test
    fun aSavedOffNeverConnects() = runBlocking<Unit> {
        val computer = signedIn()
        assertEquals(false, computer.state.value.on)
        delay(200)
        assertEquals(0, pairs)
        assertTrue(server.lines.isEmpty())
        assertTrue(helpers.isEmpty() && checks.isEmpty())
    }

    @Test
    fun aNoFromTheFormerAddressStaysANo() = runBlocking<Unit> {
        // Should it ask to pair after all, it gets no further than that.
        refusal = "USER_DEVICE_LIMIT"
        preferences.setBoolean("computer.allowed:https://nadi2.com:$userId", false)
        val nadiBot = Nadi2Config()
        SessionTokenStore(secrets).saveToken(nadiBot, "n2app_one")
        val session = SessionManager(SessionTokenStore(secrets), { null }, nadiBot, engine)
        val computer = computer(session = session)
        session.restore()
        eventually("the account is known") { asked.any { it.first == "/api/app/me" } }
        delay(200)
        assertEquals(false, computer.state.value.on)
        assertFalse(asked.any { it.first.endsWith("/pair") })
    }

    @Test
    fun turnedOnABotCanRunACommand() = runBlocking<Unit> {
        val computer = turnedOn()
        assertEquals(listOf("computer-1"), server.lines.toList())
        val pair = asked.single { it.first.endsWith("/pair") }.second
        assertEquals("Aminah's Mac", pair.getValue("name").jsonPrimitive.content)
        assertEquals("darwin", pair.getValue("platform").jsonPrimitive.content)
        assertEquals(64, pair.getValue("pairingKey").jsonPrimitive.content.length)
        assertFalse("ABC" in pair.toString())
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        eventually("it is ready") { server.ended("a") }
        server.ask("b", execute("echo hello"))
        eventually("the command ended") { server.ended("b") }
        assertEquals(
            listOf("""{"value":{"type":"stdout","data":"hello\n"}}""", """{"value":{"type":"exit","code":0}}""", """{"done":true}"""),
            server.answers("b").map { it.toString() },
        )
        // The terminal needs neither the permissions nor the helper.
        assertTrue(helpers.isEmpty() && checks.isEmpty())
        assertNull(computer.state.value.problem)
    }

    private suspend fun liveAllowed(computer: MacBotComputer): LiveGrant {
        assertNull(computer.live.begin())
        val target = (computer.live.at(ScreenPlace(103.0, 104.0), emptyList()) as LiveLook.Seen).target
        return (computer.live.allow(LiveYes(target, "bot", "space", switching = false)) as LiveAnswer.Given).grant
    }

    private suspend fun askLive(id: String, method: String, grant: LiveGrant): JsonElement {
        server.ask(id, """{"method":"$method","botId":"bot","app":"Notes","liveGrant":"${grant.secret}","liveCall":{"callId":"${grant.callId}","spaceId":"space"}}""")
        eventually("$id is answered") { server.ended(id) }
        return server.answers(id).first().getValue("value")
    }

    @Test
    fun aLiveSessionEndsWithTheLineTheSwitchAndTheSignIn() = runBlocking<Unit> {
        val computer = signedIn()
        assertEquals(LiveRefusal.NotConnected, computer.live.begin(), "off")
        computer.turnOn()
        eventually("bots can reach it") { computer.state.value.connected }
        val ways = mapOf<String, suspend () -> Unit>(
            "line" to {
                val before = server.lines.size
                server.drop()
                eventually("there is another line") { server.lines.size > before && computer.state.value.connected }
            },
            "switch" to {
                computer.turnOff()
                assertEquals(LiveRefusal.NotConnected, computer.live.begin())
                computer.turnOn()
                eventually("bots can reach it again") { computer.state.value.connected }
            },
        )
        for ((way, end) in ways) {
            val grant = liveAllowed(computer)
            assertEquals("session", askLive("$way-start", "screenSession", grant).jsonObject.getValue("permission").jsonPrimitive.content)
            assertEquals(JsonPrimitive(true), askLive("$way-check", "screenCheck", grant))
            end()
            assertEquals(JsonPrimitive(false), askLive("$way-after", "screenCheck", grant), way)
            assertEquals(JsonNull, askLive("$way-again", "screenSession", grant), way)
        }
        val grant = liveAllowed(computer)
        val saved = preferences.toString() + Files.walk(base).use { all -> all.filter { Files.isRegularFile(it) && it != liveLog }.map { Files.readString(it) }.toList() }
        assertFalse(grant.secret in saved || grant.hash in saved, "nothing of it is on disk")
        session.signOut()
        eventually("signed out") { computer.state.value.on == null }
        assertEquals(LiveRefusal.NotConnected, computer.live.begin())
        assertEquals(LiveRefusal.Stopped, (computer.live.inFront() as LiveLook.Refused).why)
    }

    @Test
    fun whileThePersonAnswersTheBotsCommandsWait() = runBlocking<Unit> {
        val computer = turnedOn()
        server.ask("ready", """{"method":"provision","botId":"bot"}""")
        eventually("the folder is ready") { server.ended("ready") }
        val question = computer.hold.take()
        server.ask("held", execute("echo hello"))
        delay(400)
        assertTrue(server.answers("held").isEmpty())
        question.close()
        eventually("it ran") { server.ended("held") }
        assertEquals("hello\n", server.answers("held").first().getValue("value").jsonObject.getValue("data").jsonPrimitive.content)
    }

    @Test
    fun turningItOffWhileACommandRunsStopsItAtOnce() = runBlocking<Unit> {
        val computer = turnedOn()
        val pid = commandRuns()
        assertTrue(computer.working)
        computer.turnOff()
        assertEquals(false, computer.state.value.on)
        assertFalse(computer.state.value.connected)
        eventually("the command is gone") { !runs(pid) }
        eventually("the server is told") { server.error("run") == STOPPED }
        eventually("the line is closed") { !server.isOpen }
        delay(200)
        assertEquals(1, server.lines.size)
    }

    @Test
    fun offAndOnAgainStartsAfreshWithTheSameComputer() = runBlocking<Unit> {
        val computer = turnedOn()
        commandRuns()
        computer.turnOff()
        computer.turnOn()
        eventually("it is back") { server.lines.size == 2 && computer.state.value.connected }
        assertEquals(listOf("computer-1", "computer-1"), server.lines.toList())
        server.ask("b", execute("echo again"))
        eventually("a command runs again") { server.ended("b") }
        assertNull(server.error("b"))
    }

    @Test
    fun turningItOffEndsTheHelper() = runBlocking<Unit> {
        val computer = turnedOn()
        server.ask("a", """{"method":"screenObserve","botId":"bot","app":"No such app"}""")
        eventually("the helper runs") { helpers.isNotEmpty() && server.ended("a") }
        assertTrue(runs(helpers.single().processId.toString()))
        computer.turnOff()
        eventually("the helper is gone") { !runs(helpers.single().processId.toString()) }
    }

    @Test
    fun aHelperThatCrashesLeavesTheTerminalWorking() = runBlocking<Unit> {
        chose(false)
        SessionTokenStore(secrets).saveToken(config, "n2app_one")
        val computer = computer(helper = "crash")
        session.restore()
        eventually("the account is known") { computer.state.value.on != null }
        computer.turnOn()
        eventually("it is on") { computer.state.value.connected }
        server.ask("a", """{"method":"screenObserve","botId":"bot","app":"Notes"}""")
        eventually("the bot is told") { server.ended("a") }
        assertEquals("Screen control stopped responding. Try again.", server.error("a"))
        server.ask("ready", """{"method":"provision","botId":"bot"}""")
        eventually("it is ready") { server.ended("ready") }
        server.ask("b", execute("echo hello"))
        eventually("the command ended") { server.ended("b") }
        assertNull(server.error("b"))
        assertTrue(computer.state.value.connected)
    }

    @Test
    fun signingOutStopsItBeforeTheServerAnswers() = runBlocking<Unit> {
        val computer = turnedOn()
        val pid = commandRuns()
        signOutTakes = 3_000
        val leaving = scope.launch { session.signOut() }
        val since = System.nanoTime()
        eventually("the command is gone") { !runs(pid) }
        assertTrue(System.nanoTime() - since < 1_500_000_000, "it waited for the server")
        assertFalse(computer.state.value.connected)
        leaving.join()
        eventually("nobody's choice counts") { computer.state.value.on == null }
        assertNull(secrets.read("computer:${server.address}"))
        delay(200)
        assertEquals(1, server.lines.size)
    }

    @Test
    fun theChoiceIsKeptForEachAccountOnThisDevice() = runBlocking<Unit> {
        val computer = turnedOn()
        session.signOut()
        eventually("signed out") { computer.state.value.on == null }
        userId = "user-2"
        chose(false)
        SessionTokenStore(secrets).saveToken(config, "n2app_two")
        session.restore()
        eventually("the other account is known") { computer.state.value.on != null }
        assertEquals(false, computer.state.value.on)
        session.signOut()
        eventually("signed out") { computer.state.value.on == null }
        userId = "user-1"
        SessionTokenStore(secrets).saveToken(config, "n2app_three")
        session.restore()
        eventually("the first account's choice is back") { computer.state.value.connected }
        assertEquals("computer-2", server.lines.last())
    }

    @Test
    fun quittingEndsWhatRunsBeforeItReturns() = runBlocking<Unit> {
        val computer = turnedOn()
        val pid = commandRuns()
        server.ask("a", """{"method":"screenObserve","botId":"bot","app":"No such app"}""")
        eventually("the helper runs") { helpers.isNotEmpty() && server.ended("a") }
        computer.quit()
        assertFalse(runs(helpers.single().processId.toString()))
        eventually("the command is gone") { !runs(pid) }
        // The next start of the app goes on as before.
        val next = computer()
        eventually("it is on again") { next.state.value.connected }
        assertEquals(1, pairs)
    }

    @Test
    fun aLostLineStopsTheWorkAndComesBack() = runBlocking<Unit> {
        val computer = turnedOn()
        val pid = commandRuns()
        server.drop()
        eventually("the command is gone") { !runs(pid) }
        eventually("the line is back") { server.lines.size == 2 && computer.state.value.connected }
        assertFalse(server.ended("run"))
    }

    @Test
    fun aSilentNetworkIsNoticed() = runBlocking<Unit> {
        chose(false)
        SessionTokenStore(secrets).saveToken(config, "n2app_one")
        val computer = computer(times = ConnectionTimes(20, 100, pingMillis = 100))
        session.restore()
        eventually("the account is known") { computer.state.value.on != null }
        server.answersPings = false
        computer.turnOn()
        eventually("it connected again") { server.lines.size >= 2 }
    }

    @Test
    fun removedOnTheWebTurnsItOff() = runBlocking<Unit> {
        val computer = turnedOn()
        server.send("""{"type":"revoked"}""")
        eventually("it is off") { computer.state.value.on == false }
        delay(200)
        assertEquals(1, pairs)
        // Turned on again, it is a new computer, also when the server still refuses the old one.
        computer.turnOn()
        eventually("it is on") { computer.state.value.connected }
        assertEquals(listOf("computer-1", "computer-2"), server.lines.toList())
    }

    @Test
    fun removedWhileItWasOffIsNoticedOnlyByTheServer() = runBlocking<Unit> {
        val computer = turnedOn()
        computer.turnOff()
        eventually("the line is closed") { !server.isOpen }
        server.refused["computer-1"] = null
        computer.turnOn()
        eventually("it is on as a new computer") { computer.state.value.connected }
        assertEquals("computer-2", server.lines.last())
    }

    @Test
    fun theServersNameForItStaysWhileItIsOffAndGoesWithThePairing() = runBlocking<Unit> {
        val computer = turnedOn()
        assertEquals("d1", computer.serverId)
        computer.turnOff()
        assertEquals("d1", computer.serverId)
        // Also when the app opens again with it off, but only for the account it was paired for.
        computer.quit()
        val next = computer()
        eventually("the account is known") { next.state.value.on == false }
        assertEquals("d1", next.serverId)
        session.signOut()
        eventually("nobody is signed in") { next.state.value.on == null }
        eventually("it is forgotten") { next.serverId == null }
    }

    @Test
    fun removedOnTheWebItHasNoNameOnTheServer() = runBlocking<Unit> {
        val computer = turnedOn()
        server.send("""{"type":"revoked"}""")
        eventually("it is off") { computer.state.value.on == false }
        assertNull(computer.serverId)
    }

    @Test
    fun aPairingThatEndedWithAnEarlierSignInIsMadeAgain() = runBlocking<Unit> {
        val computer = turnedOn()
        server.refused["computer-1"] = "session-ended"
        server.send("""{"type":"revoked","reason":"session-ended"}""")
        eventually("it is back") { server.lines.lastOrNull() == "computer-2" && computer.state.value.connected }
        assertEquals(true, computer.state.value.on)
    }

    @Test
    fun aRefusedPairingSaysWhy() = runBlocking<Unit> {
        refusal = "UNVERIFIED_USER_DEVICE_LIMIT"
        val computer = signedIn()
        computer.turnOn()
        eventually("it says why") { computer.state.value.problem == ComputerProblem.VERIFY_EMAIL }
        assertFalse(computer.state.value.connected)
        refusal = "USER_DEVICE_LIMIT"
        eventually("it says the other reason") { computer.state.value.problem == ComputerProblem.TOO_MANY }
        refusal = null
        eventually("it connects by itself") { computer.state.value.connected }
        assertNull(computer.state.value.problem)
        assertEquals(1, asked.filter { it.first.endsWith("/pair") }.map { it.second.getValue("pairingKey") }.distinct().size)
    }

    private fun keys() = asked.filter { it.first.endsWith("/pair") }.map { it.second.getValue("pairingKey").jsonPrimitive.content }

    @Test
    fun whatItSendsToPairIsWhatTheServerTakes() = runBlocking<Unit> {
        turnedOn()
        val pair = asked.single { it.first == "/api/app/devices/pair" }.second
        assertEquals(setOf("name", "platform", "pairingKey", "machineIdHash"), pair.keys)
        for (key in listOf("pairingKey", "machineIdHash")) assertTrue(Regex("[a-f0-9]{64}").matches(pair.getValue(key).jsonPrimitive.content), key)
    }

    @Test
    fun aSignInThatEndedElsewhereSignsThePersonOut() = runBlocking<Unit> {
        val computer = turnedOn()
        signInWorks = false
        server.send("""{"type":"revoked","reason":"session-ended"}""")
        eventually("the person is signed out") { session.state.value is SessionState.SignedOut }
        eventually("nobody is signed in") { computer.state.value.on == null }
        delay(300)
        assertEquals(2, keys().size)
        assertNull(SessionTokenStore(secrets).token(config))
    }

    @Test
    fun aRefusedPairingAloneSignsNobodyOut() = runBlocking<Unit> {
        pairingIsAllowed = false
        val computer = signedIn()
        computer.turnOn()
        eventually("it tried again") { keys().size >= 3 }
        assertEquals(ComputerProblem.OFFLINE, computer.state.value.problem)
        assertTrue(session.state.value is SessionState.SignedIn)
        pairingIsAllowed = true
        eventually("it is connected") { computer.state.value.connected }
    }

    @Test
    fun aLostAnswerIsAskedForAgainWithTheSameKey() = runBlocking<Unit> {
        lostAnswers = 2
        turnedOn()
        assertEquals(3, keys().size)
        assertEquals(1, keys().distinct().size)
    }

    @Test
    fun aTakenKeyIsReplacedAtOnceAndNeverSentAgain() = runBlocking<Unit> {
        val computer = signedIn(ConnectionTimes(firstRetryMillis = 60_000, lastRetryMillis = 60_000, pingMillis = 30_000))
        takes = 1
        computer.turnOn()
        // The pause between tries is a minute, so only the retry at once gets there.
        eventually("it is connected") { computer.state.value.connected }
        assertEquals(2, keys().size)
        assertEquals(2, keys().distinct().size)
        assertNull(computer.state.value.problem)
    }

    @Test
    fun aSecondTakenKeyIsNotFollowedByAThirdAtOnce() = runBlocking<Unit> {
        val computer = signedIn(ConnectionTimes(firstRetryMillis = 60_000, lastRetryMillis = 60_000, pingMillis = 30_000))
        takes = Int.MAX_VALUE
        computer.turnOn()
        eventually("it says that it cannot connect") { computer.state.value.problem == ComputerProblem.OFFLINE }
        delay(300)
        assertEquals(2, keys().size)
        assertEquals(2, keys().distinct().size)
    }

    @Test
    fun laterTriesWaitTheirTurnAndNeverSendATakenKey() = runBlocking<Unit> {
        val computer = signedIn(ConnectionTimes(firstRetryMillis = 200, lastRetryMillis = 400, pingMillis = 30_000))
        takes = Int.MAX_VALUE
        computer.turnOn()
        eventually("it tried again") { keys().size >= 4 }
        // One retry at once and one key for each try after that, 200, 400 and 400 ms apart.
        delay(900)
        assertTrue(keys().size <= 8, "${keys().size} requests")
        assertEquals(keys().size, keys().distinct().size)
        takes = 0
        eventually("it is connected") { computer.state.value.connected }
    }

    @Test
    fun anotherSignInHasAKeyOfItsOwn() = runBlocking<Unit> {
        val computer = signedIn()
        lostAnswers = Int.MAX_VALUE
        computer.turnOn()
        eventually("an answer was lost") { keys().size >= 2 }
        session.signOut()
        eventually("signed out") { computer.state.value.on == null }
        val before = keys().toSet()
        val sent = keys().size
        taken += before
        lostAnswers = 0
        SessionTokenStore(secrets).saveToken(config, "n2app_two")
        session.restore()
        eventually("it is connected") { computer.state.value.connected }
        assertEquals(1, before.size)
        // The old key is not even tried: it was first sent with a sign-in that is over.
        assertEquals(1, keys().size - sent)
        assertFalse(keys().last() in before)
    }

    @Test
    fun aPairingThatCannotBeKeptIsGivenBack() = runBlocking<Unit> {
        SessionTokenStore(secrets).saveToken(config, "n2app_one")
        val full = object : SecureStore by secrets {
            override suspend fun write(key: String, value: String): Unit = error("the Keychain is locked")
        }
        val computer = computer(store = full)
        session.restore()
        eventually("the account is known") { computer.state.value.on != null }
        computer.turnOn()
        eventually("it is given back") { "computer-1" in server.deleted }
        assertTrue(server.lines.isEmpty())
        assertEquals(ComputerProblem.OFFLINE, computer.state.value.problem)
    }

    @Test
    fun aCancelledRequestIsStoppedWithoutAnAnswer() = runBlocking<Unit> {
        turnedOn()
        val pid = commandRuns()
        val said = server.answers("run").size
        server.send("""{"type":"cancel","id":"run"}""")
        eventually("the command is gone") { !runs(pid) }
        server.ask("b", execute("echo next"))
        eventually("the next one ended") { server.ended("b") }
        assertEquals(said, server.answers("run").size)
    }

    @Test
    fun aLargeFileGoesBothWays() = runBlocking<Unit> {
        turnedOn()
        val text = "abcdefgh".repeat(1024 * 1024)
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        server.ask("w", """{"method":"writeFile","botId":"bot","file":{"path":"big","content":"${text.base64()}"}}""")
        eventually("it is written") { server.ended("w") }
        server.ask("r", """{"method":"readFile","botId":"bot","path":"big"}""")
        eventually("it is read") { server.ended("r") }
        assertEquals(text, server.answers("r").first().getValue("value").fromBase64())
    }

    @Test
    fun theStatusOfThePermissionsFollowsTheSystem() = runBlocking<Unit> {
        permissions.screen = false
        permissions.accessibility = false
        val computer = signedIn()
        val watching = scope.launch { computer.watchPermissions(screen = false) }
        eventually("it is known") { computer.state.value.allowed == emptySet<ComputerPermission>() }
        permissions.accessibility = true
        eventually("one is allowed") { computer.state.value.allowed == setOf(ComputerPermission.ACCESSIBILITY) }
        permissions.screen = true
        eventually("both are") { computer.state.value.allowed == setOf(ComputerPermission.SCREEN_RECORDING, ComputerPermission.ACCESSIBILITY) }
        assertTrue(helpers.isEmpty() && checks.isEmpty(), "a helper was asked about the screen, which nobody wanted to know")
        watching.cancel()
    }

    @Test
    fun aFreshHelperTellsOfTheScreenAlsoWhileItIsOff() = runBlocking<Unit> {
        // As in an app that runs since before the person allowed it.
        permissions.screen = false
        permissions.accessibility = false
        val computer = signedIn()
        val watching = scope.launch { computer.watchPermissions() }
        eventually("the helper told") { computer.state.value.allowed == setOf(ComputerPermission.SCREEN_RECORDING) }
        eventually("the helper is gone again") { checks.isNotEmpty() && checks.none { it.running } }
        assertTrue(helpers.isEmpty(), "the one that also takes pictures is not started for it")
        assertEquals(false, computer.state.value.on)
        assertFalse(server.isOpen)
        watching.cancel()
    }

    /** The one the bots use may have started before, and is not ended for a question. */
    @Test
    fun aPermissionIsAskedOfAHelperThatDoesNothingElse() = runBlocking<Unit> {
        permissions.screen = false
        val computer = turnedOn()
        val watching = scope.launch { computer.watchPermissions() }
        eventually("a new helper knows it") { ComputerPermission.SCREEN_RECORDING in computer.state.value.allowed.orEmpty() }
        watching.cancel()
        assertTrue(checks.isNotEmpty())
        eventually("none stays") { checks.none { it.running } }
        assertTrue(helpers.isEmpty())
    }

    @Test
    fun theAppsFollowTheSwitchAndTheAccessOfEachBot() = runBlocking<Unit> {
        val computer = signedIn()
        val apps = assertNotNull(computer.apps)
        assertFalse(apps.open("allowed", accessServed = true))
        computer.turnOn()
        eventually("bots can reach it") { computer.state.value.connected }
        assertTrue(apps.open("allowed", accessServed = true))
        assertFalse(apps.open("never", accessServed = true))
        // One the server says nothing of.
        assertFalse(apps.open("other", accessServed = true))
        computer.turnOff()
        assertFalse(apps.open("allowed", accessServed = true))
        assertTrue(toldApps.isEmpty())
    }

    @Test
    fun messagesHaveASwitchThatStartsOffAndGoesOffWithTheComputer() = runBlocking<Unit> {
        val key = "computer.messages:${config.baseUrl.trimEnd('/').lowercase()}:$userId"
        val computer = signedIn()
        computer.letMessages(true)
        assertFalse(computer.state.value.messages, "on while bots may not use the computer")
        computer.turnOn()
        eventually("bots can reach it") { computer.state.value.connected }
        assertFalse(computer.state.value.messages)
        val watching = scope.launch { computer.watchPermissions() }
        eventually("the two are known") { computer.state.value.allowed?.size == 2 }
        computer.letMessages(true)
        assertEquals(true, preferences.boolean(key))
        delay(1_500)
        assertFalse(ComputerPermission.FULL_DISK_ACCESS in computer.state.value.allowed.orEmpty())
        // Made up, in the temporary home: with it the app can read what Messages keeps.
        Files.createFile(Files.createDirectories(base.resolve("home/Library/Messages")).resolve("chat.db"))
        eventually("the access is seen") { ComputerPermission.FULL_DISK_ACCESS in computer.state.value.allowed.orEmpty() }
        computer.openSettings(ComputerPermission.FULL_DISK_ACCESS)
        eventually("its page is open") { opened.size == 1 }
        assertTrue(opened.single().endsWith("Privacy_AllFiles"))
        computer.turnOff()
        assertFalse(computer.state.value.messages)
        assertEquals(false, preferences.boolean(key))
        watching.cancel()
    }

    @Test
    fun openLeadsToTheRightPage() = runBlocking<Unit> {
        val computer = signedIn()
        computer.openSettings(ComputerPermission.SCREEN_RECORDING)
        eventually("the first page is open") { opened.size == 1 }
        computer.openSettings(ComputerPermission.ACCESSIBILITY)
        eventually("both pages were opened") { opened.size == 2 }
        assertEquals(listOf("x-apple.systempreferences:com.apple.preference.security?Privacy_ScreenCapture", "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility"), opened.toList())
        assertEquals(listOf("screen", "accessibility"), permissions.asked.toList())
        assertNotNull(computer.systemVersion)
    }

    // A bot asks: the person never chose.

    private suspend fun undecided(): MacBotComputer = signedIn(chosen = null).also { eventually("the line is open") { server.isOpen } }

    private suspend fun MacBotComputer.asked(): ComputerQuestion {
        eventually("a bot asks") { state.value.question != null }
        return checkNotNull(state.value.question)
    }

    /**
     * How many requests wait for the person's answer. The question is there with the first of them, when a later one
     * may still be on its way, and a line that closes answers only what it has read. The app itself needs no such number.
     */
    private val MacBotComputer.waiting: Int get() {
        fun Any.field(name: String): Any? = javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(this)
        return (field("serving")?.field("gate") as AskFirst?)?.waitingCount ?: 0
    }

    private val made: Boolean get() = Files.exists(base.resolve("computers"))

    @Test
    fun neverChosenItPairsAndKeepsTheLineButRunsNothing() = runBlocking<Unit> {
        val computer = undecided()
        delay(200)
        assertEquals(1, pairs)
        assertEquals(listOf("computer-1"), server.lines.toList())
        assertEquals(false, computer.state.value.on)
        assertFalse(computer.state.value.connected)
        assertNull(computer.state.value.problem)
        assertNull(computer.state.value.question)
        assertNull(choice())
        assertTrue(helpers.isEmpty() && checks.isEmpty())
        assertTrue(permissions.asked.isEmpty())
        assertFalse(made)
    }

    @Test
    fun aRefusedPairingSaysNothingBeforeThePersonChose() = runBlocking<Unit> {
        for (no in listOf("USER_DEVICE_LIMIT", "UNVERIFIED_USER_DEVICE_LIMIT")) {
            refusal = no
            val computer = signedIn(chosen = null)
            eventually("it tried") { keys().size >= 2 }
            assertNull(computer.state.value.problem)
            assertEquals(false, computer.state.value.on)
            assertNull(computer.state.value.question)
            computer.quit()
            session.signOut()
        }
    }

    @Test
    fun aBotsRequestsWaitOnOneQuestion() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"rexi"}""")
        val question = computer.asked()
        assertEquals("rexi", question.botId)
        server.ask("b", execute("echo hello"))
        server.ask("c", """{"method":"listFiles","botId":"other","path":"."}""")
        eventually("all wait") { computer.waiting == 3 }
        delay(300)
        assertEquals(question, computer.state.value.question)
        for (id in listOf("a", "b", "c")) assertFalse(server.ended(id), id)
        assertFalse(made)
        assertTrue(helpers.isEmpty() && checks.isEmpty())
    }

    @Test
    fun whatCannotExistYetAndWhatTheServerAsksByItselfIsAnsweredAtOnce() = runBlocking<Unit> {
        val computer = undecided()
        val asked = mapOf(
            "running" to """{"method":"isRunning","botId":"bot"}""",
            "stop" to """{"method":"stop","botId":"bot"}""",
            "destroy" to """{"method":"destroy","botId":"bot"}""",
            "cancel" to """{"method":"cancelRunWork","botId":"bot","targetRunId":"r"}""",
            "probe" to """{"method":"factProbe","botId":"bot","probe":{"kind":"git","folder":"~"}}""",
            "route" to """{"method":"browserEgressStatus","botId":"bot"}""",
            "egress" to """{"method":"browserEgress","botId":"bot"}""",
            "check" to """{"method":"screenCheck","botId":"bot"}""",
            "session" to """{"method":"screenSession","botId":"bot"}""",
            "watch" to """{"method":"screenWatch","botId":"bot"}""",
        )
        asked.forEach { (id, request) -> server.ask(id, request) }
        eventually("all are answered") { asked.keys.all(server::ended) }
        assertEquals(listOf("""{"value":false}""", """{"done":true}"""), server.answers("running").map { it.toString() })
        assertEquals(listOf("""{"value":false}""", """{"done":true}"""), server.answers("check").map { it.toString() })
        for (id in listOf("stop", "destroy", "cancel", "route", "session")) assertEquals(listOf("""{"value":null}""", """{"done":true}"""), server.answers(id).map { it.toString() }, id)
        assertEquals(listOf("""{"done":true}"""), server.answers("watch").map { it.toString() })
        assertEquals(NOT_ALLOWED, server.error("probe"))
        assertEquals(NOT_ALLOWED, server.error("egress"))
        delay(200)
        assertNull(computer.state.value.question)
        assertFalse(made)
    }

    @Test
    fun allowLetsWhatWaitsThroughOnTheSameLine() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        eventually("it waits") { computer.state.value.question != null }
        computer.allow(computer.asked())
        eventually("it is ready") { server.ended("a") }
        assertNull(server.error("a"))
        server.ask("b", execute("echo hello"))
        eventually("the command ended") { server.ended("b") }
        assertEquals("""{"value":{"type":"stdout","data":"hello\n"}}""", server.answers("b").first().toString())
        assertEquals(true, choice())
        assertEquals(true, computer.state.value.on)
        assertTrue(computer.state.value.connected)
        assertNull(computer.state.value.question)
        assertEquals(1, pairs)
        assertEquals(listOf("computer-1"), server.lines.toList())
    }

    @Test
    fun theSwitchLetsWhatWaitsThroughToo() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        computer.asked()
        computer.turnOn()
        eventually("it is ready") { server.ended("a") }
        assertNull(server.error("a"))
        assertNull(computer.state.value.question)
        assertEquals(true, choice())
        assertEquals(listOf("computer-1"), server.lines.toList())
    }

    @Test
    fun cancelRefusesAllSavesOffAndGivesThePairingBack() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        server.ask("b", execute("touch '${base.resolve("ran")}'"))
        val question = computer.asked()
        eventually("both wait") { computer.waiting == 2 }
        computer.refuse(question)
        eventually("the bot is told") { server.error("a") == REFUSED && server.error("b") == REFUSED }
        assertEquals(false, choice())
        assertEquals(false, computer.state.value.on)
        assertNull(computer.state.value.question)
        eventually("the pairing is given back") { "computer-1" in server.deleted }
        eventually("the line is closed") { !server.isOpen }
        eventually("nothing is kept") { runBlocking { secrets.read("computer:${server.address}") == null } }
        assertFalse(Files.exists(base.resolve("ran")))
        // Bots cannot ask again, also after the app opens again.
        computer.quit()
        val next = computer()
        eventually("the account is known") { next.state.value.on != null }
        delay(300)
        assertEquals(1, server.lines.size)
        assertEquals(1, pairs)
    }

    @Test
    fun closingTheQuestionRefusesWhatWaitsAndKeepsNothing() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", execute("echo a", run = "r1"))
        val question = computer.asked()
        computer.putOff(question)
        eventually("the bot is told") { server.error("a") == NOT_ANSWERED }
        assertNull(computer.state.value.question)
        assertNull(choice())
        assertTrue(server.isOpen)
        // The same run is not asked about again.
        server.ask("b", execute("echo b", run = "r1"))
        eventually("it is refused at once") { server.error("b") == NOT_ANSWERED }
        delay(200)
        assertNull(computer.state.value.question)
        // A later run may ask.
        server.ask("c", """{"method":"provision","botId":"bot","runId":"r2"}""")
        val again = computer.asked()
        assertTrue(again != question)
        assertFalse(server.ended("c"))
        computer.allow(again)
        eventually("it ran") { server.ended("c") }
        assertNull(server.error("c"))
    }

    @Test
    fun aQuestionWhoseRequestsEndedStaysAndAllowStillWorks() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        server.send("""{"type":"cancel","id":"a"}""")
        eventually("nothing waits") { computer.waiting == 0 }
        delay(300)
        assertEquals(question, computer.state.value.question)
        assertTrue(server.answers("a").isEmpty())
        computer.allow(question)
        eventually("it is on") { computer.state.value.on == true && computer.state.value.connected }
        server.ask("b", """{"method":"provision","botId":"bot"}""")
        eventually("it ran") { server.ended("b") }
        assertNull(server.error("b"))
        assertTrue(server.answers("a").isEmpty())
    }

    @Test
    fun aQuestionWhoseRequestsEndedStaysAndCancelStillWorks() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        server.send("""{"type":"cancel","id":"a"}""")
        eventually("nothing waits") { computer.waiting == 0 }
        delay(300)
        computer.refuse(question)
        assertEquals(false, choice())
        eventually("the pairing is given back") { "computer-1" in server.deleted }
        assertTrue(server.answers("a").isEmpty())
    }

    @Test
    fun signingOutEndsWhatWaitsAndKeepsNothing() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        session.signOut()
        eventually("nobody's choice counts") { computer.state.value.on == null }
        assertNull(computer.state.value.question)
        computer.allow(question)
        computer.refuse(question)
        assertNull(choice())
        // The next sign-in has not chosen either, so a bot can ask again.
        SessionTokenStore(secrets).saveToken(config, "n2app_two")
        session.restore()
        eventually("it is connected again") { server.lines.size == 2 && server.isOpen }
        assertEquals(false, computer.state.value.on)
        assertNull(choice())
        assertFalse(made)
    }

    @Test
    fun quittingEndsWhatWaitsAndKeepsNothing() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        computer.asked()
        computer.quit()
        eventually("the line is closed") { !server.isOpen }
        assertNull(choice())
        val next = computer()
        eventually("a bot can ask again") { server.lines.size == 2 && server.isOpen }
        assertEquals(listOf("computer-1", "computer-1"), server.lines.toList())
        assertEquals(false, next.state.value.on)
    }

    @Test
    fun aLostLineEndsWhatWaitsAndKeepsTheQuestion() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        server.drop()
        eventually("the line is back") { server.lines.size == 2 && server.isOpen }
        assertEquals(question, computer.state.value.question)
        computer.allow(question)
        server.ask("b", """{"method":"provision","botId":"bot"}""")
        eventually("it ran") { server.ended("b") }
        assertNull(server.error("b"))
        assertEquals(1, pairs)
    }

    @Test
    fun removedOnTheWebWhileABotWaitsTurnsItOff() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        computer.asked()
        server.send("""{"type":"revoked"}""")
        eventually("it is off") { choice() == false }
        eventually("the question is gone") { computer.state.value.question == null }
        assertEquals(false, computer.state.value.on)
        delay(200)
        assertEquals(1, server.lines.size)
    }

    @Test
    fun oneAccountsAnswerChangesNothingForAnother() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val first = computer.asked()
        session.signOut()
        eventually("signed out") { computer.state.value.on == null }
        userId = "user-2"
        SessionTokenStore(secrets).saveToken(config, "n2app_two")
        session.restore()
        eventually("the other account's line is open") { server.lines.size == 2 && server.isOpen }
        // What the first account was asked counts for nobody now.
        computer.allow(first)
        computer.refuse(first)
        computer.putOff(first)
        assertNull(choice("user-1"))
        assertNull(choice("user-2"))
        server.ask("b", """{"method":"provision","botId":"bot2"}""")
        val second = computer.asked()
        assertTrue(second != first)
        assertEquals("bot2", second.botId)
        computer.allow(second)
        eventually("it ran") { server.ended("b") }
        assertEquals(true, choice("user-2"))
        assertNull(choice("user-1"))
    }

    @Test
    fun allowAndCancelAtOnceNeverRunWhatWasRefused() = runBlocking<Unit> {
        val computer = undecided()
        val ran = base.resolve("ran")
        server.ask("ready", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        val both = listOf(scope.launch { computer.allow(question) }, scope.launch { computer.refuse(question) })
        both.forEach { it.join() }
        eventually("the first ends") { server.ended("ready") }
        if (server.error("ready") == REFUSED) {
            assertEquals(false, choice())
            eventually("the line is closed") { !server.isOpen }
        } else {
            assertNull(server.error("ready"))
            assertEquals(true, choice())
            server.ask("b", execute("touch '$ran'"))
            eventually("it ran") { server.ended("b") }
            assertTrue(Files.exists(ran))
        }
    }

    @Test
    fun aCancelThatComesAsAllowSavesLeavesOnlyWhatCounted() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        beforeOnIsSaved("a") { computer.refuse(question) }
        computer.allow(question)
        eventually("it ended") { server.ended("a") }
        // Allow counted first: on is saved, and the bot got through.
        assertNull(server.error("a"))
        assertEquals(true, choice())
        assertEquals(true, computer.state.value.on)
    }

    @Test
    fun aSignOutAsAllowSavesLeavesNothingThatDidNotCount() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        beforeOnIsSaved("a") { runBlocking { session.signOut() } }
        computer.allow(question)
        eventually("it ended") { server.ended("a") }
        // On is saved only for an answer that let the bot through before the sign out.
        assertEquals(server.error("a") == null, choice() == true, "${server.error("a")}, saved ${choice()}")
        assertNull(server.error("a"))
    }

    @Test
    fun aClosedLineAsAllowSavesLeavesNothingThatDidNotCount() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        beforeOnIsSaved("a") { computer.quit() }
        computer.allow(question)
        eventually("it ended") { server.ended("a") }
        assertEquals(server.error("a") == null, choice() == true, "${server.error("a")}, saved ${choice()}")
        assertNull(server.error("a"))
    }

    @Test
    fun aCancelThatComesAsTheSwitchSavesLeavesOnlyWhatCounted() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        beforeOnIsSaved("a") { computer.refuse(question) }
        computer.turnOn()
        eventually("it ended") { server.ended("a") }
        assertNull(server.error("a"))
        assertEquals(true, choice())
        assertEquals(listOf("computer-1"), server.lines.toList())
    }

    @Test
    fun aQuestionThatNoLongerCountsSavesNothing() = runBlocking<Unit> {
        val computer = undecided()
        server.ask("a", """{"method":"provision","botId":"bot"}""")
        val question = computer.asked()
        computer.quit()
        computer.allow(question)
        delay(300)
        assertNull(choice())
        assertEquals(STOPPED, server.error("a"))
    }
}
