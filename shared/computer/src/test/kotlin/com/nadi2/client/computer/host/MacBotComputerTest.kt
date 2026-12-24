package com.nadi2.client.computer.host

import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.fakeHelper
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computer.ComputerProblem
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The whole of it but the page: a person's session, a server on this computer, real commands in a temporary folder, and a helper that is not one. */
class MacBotComputerTest {
    private val server = FakeDeviceServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val base: Path = Files.createTempDirectory("nadi2-mac").toRealPath()
    private val config = Nadi2Config(server.address)
    private val secrets = InMemorySecureStore()
    private val preferences = InMemoryLocalPreferences()
    private val permissions = Permissions()
    private val helpers = CopyOnWriteArrayList<HelperBackend>()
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

    private fun computer(store: SecureStore = secrets, helper: String = "works", times: ConnectionTimes = ConnectionTimes(20, 100, 30_000)): MacBotComputer {
        val home = Files.createDirectories(base.resolve("home"))
        return MacBotComputer(
            session, store, preferences, scope, MacBotComputerFiles(base.resolve("computers"), Path.of("/none"), home), permissions,
            startHelper = { HelperBackend.start(fakeHelper(helper)).also { helpers += it } },
            openPage = { opened += it },
            ThisMac { command -> if ("ioreg" in command.first()) "\"IOPlatformUUID\" = \"ABC\"" else "Aminah's Mac\n" },
            times,
            mapOf("PATH" to "/usr/bin:/bin", "SHELL" to "/bin/sh", "HOME" to home.toString()),
        ).also { computers += it }
    }

    private suspend fun signedIn(times: ConnectionTimes = ConnectionTimes(20, 100, 30_000)): MacBotComputer {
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
    fun itIsOffUntilThePersonTurnsItOn() = runBlocking<Unit> {
        val computer = signedIn()
        assertEquals(false, computer.state.value.on)
        delay(200)
        assertEquals(0, pairs)
        assertTrue(server.lines.isEmpty())
        assertTrue(helpers.isEmpty())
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
        assertTrue(helpers.isEmpty())
        assertNull(computer.state.value.problem)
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
        val watching = scope.launch { computer.watchPermissions() }
        eventually("it is known") { computer.state.value.allowed == emptySet<ComputerPermission>() }
        // No helper while it is off, not even to ask.
        assertTrue(helpers.isEmpty())
        permissions.accessibility = true
        eventually("one is allowed") { computer.state.value.allowed == setOf(ComputerPermission.ACCESSIBILITY) }
        permissions.screen = true
        eventually("both are") { computer.state.value.allowed == ComputerPermission.entries.toSet() }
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
}
