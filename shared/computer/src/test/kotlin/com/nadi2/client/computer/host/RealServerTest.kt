package com.nadi2.client.computer.host

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AppApiAccountSettings
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.computer.ComputerProblem
import com.nadi2.client.data.computer.ComputerQuestion
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue

/**
 * The same classes against a real server that runs on this computer, see docs/development.md. Skipped unless
 * NADI2_TEST_SERVER and NADI2_TEST_SERVER_CONTROL are set. Nothing here reaches the Keychain, the screen or a
 * permission, and all commands and files are in a temporary folder.
 */
class RealServerTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val control = System.getenv("NADI2_TEST_SERVER_CONTROL")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val base: Path = Files.createTempDirectory("nadi2-real").toRealPath()
    private val home: Path = Files.createDirectory(base.resolve("home"))
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    private val email = "mac-${UUID.randomUUID()}@example.test"
    private val password = "test-${UUID.randomUUID()}"
    private val hardware = UUID.randomUUID().toString()
    private val secrets = InMemorySecureStore()
    private val preferences = InMemoryLocalPreferences()
    private val computers = mutableListOf<MacBotComputer>()
    private lateinit var relay: Relay
    private lateinit var config: Nadi2Config
    private lateinit var session: SessionManager
    private lateinit var userId: String

    @BeforeTest
    fun setUp() = runBlocking {
        assumeTrue("NADI2_TEST_SERVER is not set", address != null && control != null)
        for (server in listOf(address, control)) check(URI(server).host == "127.0.0.1") { "Only a server on this computer" }
        ask("start")
        relay = Relay(URI(address).port)
        config = Nadi2Config(relay.address)
        session = SessionManager(SessionTokenStore(secrets), { null }, config)
        assertTrue(session.signUp("Aminah", email, password) is Nadi2Result.Success)
        assertTrue(session.state.value is SessionState.SignedIn)
        userId = ask("verify", "email" to email).text("id")
    }

    @AfterTest
    fun tearDown() {
        computers.forEach { it.quit() }
        scope.cancel()
        if (::relay.isInitialized) relay.close()
        base.toFile().deleteRecursively()
    }

    @Test
    fun itPairsAndABotsCommandsAndFilesWork() = runBlocking<Unit> {
        turnedOn()
        val listed = devices().single()
        assertEquals("Aminah's Mac", listed.text("name"))
        assertEquals("darwin", listed.text("platform"))
        assertEquals("true", listed.text("connected"))

        work("provision")
        val environment = work("environment").single().jsonObject
        assertEquals("darwin", environment.text("platform"))
        assertEquals(home.toString(), environment.text("home"))

        val ran = shell("echo out; echo err >&2; printf '%s' 'é✓'; exit 3")
        assertEquals("out\né✓", ran.said("stdout"))
        assertEquals("err\n", ran.said("stderr"))
        assertEquals("3", ran.last().jsonObject.text("code"))

        work("writeFile", """"file":{"path":"notes/a.txt","content":"${"written é".base64()}"}""")
        assertEquals("written é", work("readFile", """"path":"notes/a.txt"""").single().fromBase64())
        assertEquals("written é", shell("cat notes/a.txt").said("stdout"))
        assertEquals(listOf("notes/a.txt"), work("listFiles", """"path":"notes"""").single().jsonArray.map { it.jsonObject.text("path") })
        assertEquals("computer file not found", refused("readFile", """"path":"none""""))
        assertEquals("Path escapes the computer workspace", refused("readFile", """"path":"../../x""""))

        // More than one message long, and byte for byte.
        val large = ByteArray(3_000_000) { (it * 31 + it / 251).toByte() }
        Files.write(home.resolve("large.bin"), large)
        val facts = work("statUserFile", """"path":"~/large.bin"""").single().jsonObject
        assertEquals(large.size.toString(), facts.text("size"))
        val read = work("readUserFile", """"path":"~/large.bin","realPath":${facts.getValue("path")},"version":${facts.getValue("version")},"offset":0,"length":${large.size},"maxBytes":${large.size}""").single()
        assertTrue(large.contentEquals(Base64.getDecoder().decode(read.jsonPrimitive.content)))
    }

    @Test
    fun aLostAnswerMakesOneComputer() = runBlocking<Unit> {
        relay.losesPairings.set(2)
        turnedOn()
        assertEquals(0, relay.losesPairings.get())
        assertTrue(relay.keys.size >= 3, "${relay.keys.size} requests")
        assertEquals(1, relay.keys.distinct().size)
        assertEquals(1, rows().size)
        assertEquals("ready\n", shell("echo ready", provision = true).said("stdout"))
    }

    @Test
    fun itComesBackAfterTheServerRestarts() = runBlocking<Unit> {
        val computer = turnedOn()
        val before = devices().single().text("deviceId")
        for (end in listOf("stop", "crash")) {
            work("provision")
            val pid = home.resolve("pid-$end")
            val running = async(Dispatchers.IO) { ask("run", "userId" to userId, request = execute("sleep 100 & echo \$! > '$pid'; wait")) }
            eventually("the command runs") { Files.exists(pid) && Files.size(pid) > 0 }
            ask(end)
            eventually("it says that the line is lost") { !computer.state.value.connected && computer.state.value.problem == ComputerProblem.OFFLINE }
            eventually("the command is gone") { !runs(Files.readString(pid)) }
            assertTrue("error" in running.await(), "$end: the bot is told")
            ask("start")
            slowly("it is back after $end") { computer.state.value.connected }
            assertNull(computer.state.value.problem)
            assertEquals(before, devices().single().text("deviceId"))
            assertEquals("back\n", shell("echo back").said("stdout"))
        }
        assertEquals(1, relay.keys.size)
    }

    @Test
    fun removingItOnTheServerTurnsItOff() = runBlocking<Unit> {
        val computer = turnedOn()
        val first = devices().single().text("deviceId")
        remove(first)
        eventually("it is off") { computer.state.value.on == false }
        assertFalse(computer.state.value.connected)
        delay(1_500)
        assertEquals(1, relay.keys.size)
        assertEquals("owner", rows().single().text("revokedBy"))

        // Only the person turns it on again, which is a new computer.
        computer.turnOn()
        slowly("it is on again") { computer.state.value.connected }
        assertEquals(2, rows().size)
        assertTrue(devices().single().text("deviceId") != first)
    }

    @Test
    fun oneRemovedWhileTheAppWasClosedIsOffWhenItOpens() = runBlocking<Unit> {
        turnedOn().quit()
        slowly("the server knows") { runBlocking { devices().single().text("connected") == "false" } }
        remove(devices().single().text("deviceId"))
        val opened = computer()
        eventually("it is off") { opened.state.value.on == false }
        delay(1_500)
        assertEquals(1, rows().size)
        assertEquals(false, opened.state.value.on)
    }

    @Test
    fun turnedOnAfterItWasRemovedWhileOffItPairsAfresh() = runBlocking<Unit> {
        val computer = turnedOn()
        computer.turnOff()
        remove(devices().single().text("deviceId"))
        computer.turnOn()
        slowly("it is on again") { computer.state.value.connected }
        assertEquals(2, rows().size)
    }

    @Test
    fun signingOutDisconnectsItAndTheNextSignInPairsAgain() = runBlocking<Unit> {
        val computer = turnedOn()
        val first = devices().single().text("deviceId")
        val pid = home.resolve("pid")
        work("provision")
        async(Dispatchers.IO) { ask("run", "userId" to userId, request = execute("sleep 100 & echo \$! > '$pid'; wait")) }
        eventually("the command runs") { Files.exists(pid) && Files.size(pid) > 0 }
        session.signOut()
        assertFalse(computer.state.value.connected)
        eventually("the command is gone") { !runs(Files.readString(pid)) }
        slowly("the server ended it") { runBlocking { rows().single()["revokedBy"] == JsonPrimitive("session") } }
        eventually("nothing is kept") { runBlocking { secrets.read("computer:${config.baseUrl}") == null } }
        assertEquals(0, devices().size)

        assertTrue(session.signIn(email, password) is Nadi2Result.Success)
        slowly("it is connected again") { computer.state.value.connected }
        assertEquals(2, relay.keys.distinct().size)
        assertTrue(devices().single().text("deviceId") != first)
        assertEquals("again\n", shell("echo again", provision = true).said("stdout"))
    }

    @Test
    fun aNewPasswordKeepsIt() = runBlocking<Unit> {
        val computer = turnedOn()
        val before = devices().single().text("deviceId")
        val token = (session.state.value as SessionState.SignedIn).token
        val answer = AppApiAccountSettings(session.appTransport()).changePassword(password, "new-$password")
        session.onPasswordChanged((answer as Nadi2Result.Success).value)
        assertTrue((session.state.value as SessionState.SignedIn).token != token)
        ask("crash")
        eventually("the line is lost") { !computer.state.value.connected }
        ask("start")
        slowly("it is back") { computer.state.value.connected }
        assertEquals(before, devices().single().text("deviceId"))
        assertEquals(1, relay.keys.size)
    }

    @Test
    fun anEndedSignInDisconnectsIt() = runBlocking<Unit> {
        val computer = turnedOn()
        val other = post("$address/api/app/auth/sign-in/email", """{"email":"$email","password":"$password"}""").json().text("token")
        val changed = post("$address/api/app/account/password", """{"currentPassword":"$password","newPassword":"new-$password"}""", "Authorization" to "Bearer $other")
        assertEquals(200, changed.statusCode())
        slowly("it is disconnected") { !computer.state.value.connected }
        // Nothing else of the app runs here that could notice it.
        slowly("the person is signed out") { session.state.value is SessionState.SignedOut }
        eventually("nobody is signed in") { computer.state.value.on == null }
        assertEquals(0, devices().size)
        assertEquals("session", rows().single().text("revokedBy"))
    }

    @Test
    fun aTakenKeyIsReplacedByANewOne() = runBlocking<Unit> {
        relay.losesPairings.set(1)
        // The pairing whose answer was lost ends before it is asked for again, so the server refuses its key for good.
        relay.onLost = { runBlocking { remove(devices().single().text("deviceId")) } }
        turnedOn()
        assertEquals(listOf("PAIRING_KEY_TAKEN"), relay.refusals.toList())
        assertEquals(3, relay.keys.size)
        assertEquals(relay.keys[0], relay.keys[1])
        assertTrue(relay.keys[2] != relay.keys[0])
        assertEquals(1, devices().size)
        assertEquals(2, rows().size)
    }

    @Test
    fun aKeyWhoseAnswerWasLostIsNotUsedByTheNextSignIn() = runBlocking<Unit> {
        relay.losesPairings.set(Int.MAX_VALUE)
        val computer = computer()
        eventually("the account is known") { computer.state.value.on != null }
        computer.turnOn()
        eventually("an answer was lost") { relay.keys.size >= 2 }
        session.signOut()
        val before = relay.keys.toSet()
        relay.losesPairings.set(0)
        assertTrue(session.signIn(email, password) is Nadi2Result.Success)
        slowly("it is connected") { computer.state.value.connected }
        assertEquals(1, before.size)
        assertFalse(relay.keys.last() in before)
        assertTrue(relay.refusals.isEmpty(), relay.refusals.toString())
        assertEquals(1, devices().size)
    }

    @Test
    fun atTheLimitItSaysSoAndPairsOnceThereIsRoom() = runBlocking<Unit> {
        val token = (session.state.value as SessionState.SignedIn).token
        val others = (1..10).map {
            val key = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "")
            post("$address/api/app/devices/pair", """{"name":"Other $it","platform":"darwin","pairingKey":"$key"}""", "Authorization" to "Bearer $token").also { answer -> assertEquals(201, answer.statusCode()) }.json().text("deviceId")
        }
        val computer = computer()
        eventually("the account is known") { computer.state.value.on != null }
        computer.turnOn()
        eventually("it says that there are too many") { computer.state.value.problem == ComputerProblem.TOO_MANY }
        assertEquals("USER_DEVICE_LIMIT", relay.refusals.first())
        remove(others.first())
        slowly("it is connected") { computer.state.value.connected }
        assertNull(computer.state.value.problem)
        assertEquals(1, relay.keys.distinct().size)
    }

    // A bot asks: the person never chose.

    private suspend fun undecided(): MacBotComputer = computer().also { computer ->
        slowly("the server lists it as connected") { runBlocking { devices().singleOrNull()?.text("connected") == "true" } }
        assertEquals(false, computer.state.value.on)
        assertFalse(computer.state.value.connected)
        assertNull(choice())
    }

    private suspend fun MacBotComputer.asked(): ComputerQuestion {
        slowly("a bot asks") { state.value.question != null }
        return checkNotNull(state.value.question)
    }

    @Test
    fun neverChosenItPairsAndABotsCommandWaitsUntilAllowed() = runBlocking<Unit> {
        val computer = undecided()
        assertEquals("Aminah's Mac", devices().single().text("name"))
        val ran = home.resolve("ran")
        val working = async(Dispatchers.IO) {
            val ready = ask("run", "userId" to userId, request = """{"method":"provision","botId":"bot"}""")
            ready to ask("run", "userId" to userId, request = execute("echo hello; touch '$ran'"))
        }
        val question = computer.asked()
        assertEquals("bot", question.botId)
        delay(1_500)
        assertFalse(working.isCompleted, "it did not wait")
        assertFalse(Files.exists(base.resolve("computers")), "something ran before Allow")
        computer.allow(question)
        val (ready, command) = working.await()
        assertNull(ready["error"], ready.toString())
        assertNull(command["error"], command.toString())
        assertEquals("hello\n", command.getValue("values").jsonArray.said("stdout"))
        assertTrue(Files.exists(ran))
        assertEquals(true, choice())
        assertEquals(true, computer.state.value.on)
        assertTrue(computer.state.value.connected)
        // The same pairing and line: one computer, one key.
        assertEquals(1, rows().size)
        assertEquals(1, relay.keys.size)
    }

    @Test
    fun cancelRefusesTheBotAndRemovesTheComputer() = runBlocking<Unit> {
        val computer = undecided()
        val ran = home.resolve("ran")
        val command = async(Dispatchers.IO) { ask("run", "userId" to userId, request = execute("touch '$ran'")) }
        computer.refuse(computer.asked())
        assertEquals(REFUSED, command.await().text("error"))
        assertFalse(Files.exists(ran))
        assertEquals(false, choice())
        slowly("the server removed it") { runBlocking { devices().isEmpty() } }
        assertEquals("device", rows().single().text("revokedBy"))
        assertNull(secrets.read("computer:${config.baseUrl}"))
        // Bots cannot ask again: no line, also after the app opens again.
        computer.quit()
        val next = computer()
        slowly("the account is known") { next.state.value.on != null }
        delay(1_500)
        assertEquals(1, rows().size)
        assertEquals(1, relay.keys.size)
    }

    @Test
    fun aQuestionClosedWithoutAnAnswerRefusesOnlyWhatWaited() = runBlocking<Unit> {
        val computer = undecided()
        val command = async(Dispatchers.IO) { ask("run", "userId" to userId, request = """{"method":"provision","botId":"bot"}""") }
        computer.putOff(computer.asked())
        assertEquals(NOT_ANSWERED, command.await().text("error"))
        assertNull(choice())
        assertEquals("true", devices().single().text("connected"))
    }

    @Test
    fun aStoppedRunEndsWhileItWaitsAndAllowLetsOnlyTheOtherThrough() = runBlocking<Unit> {
        val computer = undecided()
        val ran = home.resolve("ran")
        // Two runs wait: a command of r1, and r2 making the bot's folder.
        val stopped = async(Dispatchers.IO) { ask("run", "userId" to userId, request = execute("touch '$ran'", run = "r1")) }
        val other = async(Dispatchers.IO) { ask("run", "userId" to userId, request = """{"method":"provision","botId":"bot","runId":"r2"}""") }
        val question = computer.asked()
        slowly("both wait") { runBlocking { delay(200) }; !stopped.isCompleted && !other.isCompleted }
        val cancel = ask("run", "userId" to userId, request = """{"method":"cancelRunWork","botId":"bot","runId":"r1","targetRunId":"r1"}""")
        assertNull(cancel["error"], cancel.toString())
        assertEquals(STOPPED, stopped.await().text("error"))
        assertFalse(other.isCompleted, "the other run waits on")
        assertEquals(question, computer.state.value.question)
        computer.allow(question)
        assertNull(other.await()["error"])
        val after = ask("run", "userId" to userId, request = execute("echo still", run = "r2"))
        assertEquals("still\n", after.getValue("values").jsonArray.said("stdout"))
        assertFalse(Files.exists(ran), "the stopped run ran")
        assertEquals(true, choice())
    }

    @Test
    fun aStoppedBotEndsWhileItWaitsAndAnotherBotGoesOn() = runBlocking<Unit> {
        val computer = undecided()
        val stopped = async(Dispatchers.IO) { ask("run", "userId" to userId, request = """{"method":"provision","botId":"bot","runId":"r1"}""") }
        val other = async(Dispatchers.IO) { ask("run", "userId" to userId, request = """{"method":"provision","botId":"other","runId":"r2"}""") }
        val question = computer.asked()
        slowly("both wait") { runBlocking { delay(200) }; !stopped.isCompleted && !other.isCompleted }
        assertNull(ask("run", "userId" to userId, request = """{"method":"stop","botId":"bot","runId":"r1"}""")["error"])
        assertEquals(STOPPED, stopped.await().text("error"))
        assertFalse(other.isCompleted)
        computer.allow(question)
        assertNull(other.await()["error"])
        // The other bot's folder alone.
        val folders = Files.list(base.resolve("computers").resolve("desktop-computers")).use { all -> all.filter(Files::isDirectory).count() }
        assertEquals(1L, folders)
    }

    /**
     * How long the server waits for a request that waits for the person, before it gives up by itself, with
     * the heartbeats this app sends meanwhile. Set NADI2_TEST_SERVER_WAIT to run it: it takes over ten minutes.
     */
    @Test
    fun howLongTheServerWaits() = runBlocking<Unit> {
        assumeTrue("NADI2_TEST_SERVER_WAIT is not set", System.getenv("NADI2_TEST_SERVER_WAIT") != null)
        val computer = undecided()
        val waits = mapOf(
            "execute, 1 ms" to execute("true", ""","timeoutMs":1"""),
            "execute, 20 s" to execute("true", ""","timeoutMs":20000"""),
            "provision" to """{"method":"provision","botId":"bot"}""",
        ).map { (what, request) -> what to async(Dispatchers.IO) { ask("runOwn", "userId" to userId, request = request) } }
        val question = computer.asked()
        for ((what, answer) in waits) {
            val got = withTimeout(15 * 60_000) { answer.await() }
            System.err.println("SERVER WAIT $what: ${got.text("millis")} ms, ${got["error"]}")
        }
        assertEquals(question, computer.state.value.question)
        assertEquals(null, choice())
    }

    private fun computer() = MacBotComputer(
        session, secrets, preferences, scope, MacBotComputerFiles(base.resolve("computers"), Path.of("/none"), home), NoPermissions,
        startHelper = { throw ComputerUseException.StaleTarget("No helper in this test") },
        startCheck = { throw ComputerUseException.StaleTarget("No helper in this test") },
        openPage = { throw AssertionError("No page is opened here") },
        ThisMac { command -> if ("ioreg" in command.first()) "\"IOPlatformUUID\" = \"$hardware\"" else "Aminah's Mac\n" },
        ConnectionTimes(200, 1_000, 30_000),
        mapOf("PATH" to "/usr/bin:/bin", "SHELL" to "/bin/sh", "HOME" to home.toString()),
        startLive = { throw ComputerUseException.StaleTarget("No helper in this test") },
    ).also { computers += it }

    private fun choice(): Boolean? = preferences.boolean("computer.allowed:${config.baseUrl.trimEnd('/').lowercase()}:$userId")

    /** From a saved off, as the tests of the switch begin. */
    private suspend fun turnedOn(): MacBotComputer = computer().also {
        preferences.setBoolean("computer.allowed:${config.baseUrl.trimEnd('/').lowercase()}:$userId", false)
        eventually("the account is known") { it.state.value.on != null }
        it.turnOn()
        slowly("bots can reach it") { it.state.value.connected }
    }

    /** What the server got for one request to this computer, sent the way its worker sends a bot's. */
    private suspend fun work(method: String, more: String = ""): List<JsonElement> =
        ran("""{"method":"$method","botId":"bot"${if (more.isEmpty()) "" else ",$more"}}""")

    private suspend fun shell(script: String, provision: Boolean = false): List<JsonElement> {
        if (provision) work("provision")
        return ran(execute(script))
    }

    private suspend fun ran(request: String): List<JsonElement> {
        val answer = ask("run", "userId" to userId, request = request)
        assertNull(answer["error"])
        return answer.getValue("values").jsonArray
    }

    private suspend fun refused(method: String, more: String): String = ask("run", "userId" to userId, request = """{"method":"$method","botId":"bot",$more}""").text("error")

    private fun List<JsonElement>.said(type: String) = map { it.jsonObject }.filter { it.text("type") == type }.joinToString("") { it.text("data") }

    private suspend fun devices() = ask("list", "userId" to userId).getValue("devices").jsonArray.map { it.jsonObject }

    private suspend fun rows() = ask("rows", "userId" to userId).getValue("rows").jsonArray.map { it.jsonObject }

    /** As the person does it on the website, signed in there. */
    private suspend fun remove(deviceId: String) {
        val signedIn = post("$address/api/auth/sign-in/email", """{"email":"$email","password":"$password"}""", "Origin" to address)
        assertEquals(200, signedIn.statusCode())
        val cookies = signedIn.headers().allValues("set-cookie").joinToString("; ") { it.substringBefore(';') }
        val request = HttpRequest.newBuilder(URI("$address/api/devices/$deviceId")).header("Cookie", cookies).header("Origin", address).DELETE().build()
        assertEquals(204, http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode())
    }

    private fun post(url: String, body: String, vararg headers: Pair<String, String>): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(if (url.endsWith("/runOwn")) 20 * 60L else 90)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body))
        headers.forEach { (name, value) -> request.header(name, value) }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    /** Asks the program that runs the server: `start`, `stop`, `crash`, `verify`, `list`, `rows` and `run`. */
    private fun ask(what: String, vararg fields: Pair<String, String>, request: String? = null): JsonObject {
        val body = buildJsonObject {
            fields.forEach { (name, value) -> put(name, value) }
            if (request != null) put("request", json(request))
        }
        val answer = post("$control/$what", body.toString())
        check(answer.statusCode() == 200) { "$what: ${answer.body()}" }
        return answer.json()
    }

    private fun HttpResponse<String>.json() = json(body()).jsonObject

    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

    /** For what waits for the server to start or for a pause between tries. */
    private suspend fun slowly(what: String, check: () -> Boolean) = try {
        withTimeout(60_000) { while (!check()) delay(50) }
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        throw AssertionError("Waited too long until $what", e)
    }

    private object NoPermissions : MacPermissions {
        override fun screenRecording() = false
        override fun accessibility() = false
        override fun askScreenRecording() = throw AssertionError("macOS is not asked here")
        override fun askAccessibility() = throw AssertionError("macOS is not asked here")
        override fun screenLocked() = false
    }

    /** Stands between the app and the server and passes everything on, but can lose the answers to a pairing. */
    private class Relay(private val port: Int) : AutoCloseable {
        private val listening = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val address = "http://127.0.0.1:${listening.localPort}"
        val losesPairings = AtomicInteger()
        val keys = CopyOnWriteArrayList<String>()
        val refusals = CopyOnWriteArrayList<String>()

        @Volatile
        var onLost: () -> Unit = {}

        init {
            thread(isDaemon = true) { while (!listening.isClosed) runCatching { listening.accept().let { thread(isDaemon = true) { runCatching { pass(it) } } } } }
        }

        override fun close() = listening.close()

        private fun pass(app: Socket) = app.use {
            Socket(InetAddress.getByName("127.0.0.1"), port).use { server ->
                val pairs = AtomicBoolean()
                thread(isDaemon = true) {
                    runCatching {
                        val asked = StringBuilder()
                        copy(app, server) { chunk ->
                            if (chunk.startsWith("POST ") || chunk.startsWith("GET ")) asked.setLength(0)
                            if (asked.length < 8_192) asked.append(chunk)
                            if (asked.startsWith("POST /api/app/devices/pair ")) {
                                pairs.set(true)
                                KEY.find(asked)?.let {
                                    keys += it.groupValues[1]
                                    asked.setLength(0)
                                }
                            }
                            true
                        }
                    }
                    runCatching { server.close() }
                }
                copy(server, app) { chunk ->
                    if (!pairs.get()) return@copy true
                    if (losesPairings.getAndUpdate { maxOf(it - 1, 0) } > 0) {
                        onLost()
                        return@copy false
                    }
                    CODE.find(chunk)?.let { refusals += it.groupValues[1] }
                    pairs.set(false)
                    true
                }
            }
        }

        private fun copy(from: Socket, to: Socket, look: (String) -> Boolean) {
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = from.getInputStream().read(buffer)
                if (read < 0 || !look(String(buffer, 0, read, Charsets.ISO_8859_1))) return
                to.getOutputStream().write(buffer, 0, read)
            }
        }

        private companion object {
            val KEY = Regex("\"pairingKey\":\"([a-f0-9]{64})\"")
            val CODE = Regex("\"code\":\"([A-Z_]+)\"")
        }
    }
}
