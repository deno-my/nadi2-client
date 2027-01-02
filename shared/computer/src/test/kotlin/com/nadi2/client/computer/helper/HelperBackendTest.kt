package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ComputerUsePermissions
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.LeftOut
import com.nadi2.client.computer.MouseButton
import com.nadi2.client.computer.PageText
import com.nadi2.client.computer.RefusalReason
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteIfExists
import kotlin.io.path.readLines
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The app's side of the helper: its messages, and what it does when the helper ends or hangs. */
class HelperBackendTest {
    private val log: Path = Files.createTempFile("computer-helper", ".log")
    private var running: HelperBackend? = null

    @AfterTest
    fun stop() = runBlocking {
        running?.close()
        log.deleteIfExists()
        Unit
    }

    private suspend fun start(behaviour: String = "normal", timeoutMillis: Long = 20_000): HelperBackend {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val main = "com.nadi2.client.computer.helper.FakeHelperMain"
        val command = listOf(java, "-XX:TieredStopAtLevel=1", "-cp", System.getProperty("java.class.path"), main, behaviour, log.toString())
        return HelperBackend.start(command, timeoutMillis).also { running = it }
    }

    private suspend fun opened(behaviour: String = "normal") = start(behaviour).also { it.open(it.windows().last()) }

    /** From now on a call may take only this long. Not from the start, as a busy computer can need longer to start the helper. */
    private fun HelperBackend.limitCalls(millis: Long) =
        HelperBackend::class.java.getDeclaredField("callTimeoutMillis").apply { isAccessible = true }.setLong(this, millis)

    private fun lines() = log.readLines().filter { it.startsWith("{") }.map { helperJson.parseToJsonElement(it).jsonObject }

    private fun methods() = lines().map { it.getValue("method").jsonPrimitive.content }

    private fun lastParams(): JsonObject = lines().last().getValue("params").jsonObject

    private fun control(name: String) =
        UiControl("11/0a1b2c3d", "AXButton", name, "", ControlBounds(10, 20, 81, 30), editable = false, focused = false)

    private fun alive(pid: Long) = ProcessHandle.of(pid).map { it.isAlive }.orElse(false)

    @Test
    fun theTextOfAPageAndWhatIsMissingAreUnderstood() {
        val answer = """{"revision":2,"full":true,"controls":[],"truncated":true,"texts":[{"text":"INV-1 | RM 1.50","row":true},{"text":"Hi"}],"left_out":["depth","unnamed","not known yet"]}"""
        val texts = listOf(PageText("INV-1 | RM 1.50", isRow = true), PageText("Hi", isRow = false))
        assertEquals(UiTree.Full(2, emptyList(), true, texts, setOf(LeftOut.Depth, LeftOut.Unnamed)), helperJson.decodeFromString<WireControls>(answer).toTree())
    }

    @Test
    fun aWindowIsOpenedByAllThreeOfItsNumbers() = runBlocking<Unit> {
        val backend = start()
        assertEquals(ComputerUsePermissions(screenRecording = true, accessibility = false), backend.permissions())
        val (menu, window) = backend.windows()
        assertTrue(menu.belongsToTarget && !window.belongsToTarget)
        assertEquals(ControlBounds(-5, 0, 30, 40), window.bounds)
        backend.open(window)
        assertEquals("""{"window":11,"pid":100,"started_ms":1700000000000}""", lastParams().toString())
        assertTrue(backend.limits.canLimitToOneApp)
    }

    @Test
    fun anActionNamesTheTargetAndWhatItIsBasedOn() = runBlocking<Unit> {
        val backend = opened()
        backend.setText(control("Name"), "Aminah")
        val seen = """"control":{"id":"11/0a1b2c3d","role":"AXButton","name":"Name","bounds":[10,20,81,30]}"""
        assertEquals("""{"target":7,$seen,"text":"Aminah"}""", lastParams().toString())
        backend.pick(control("Name"), "Green")
        assertEquals("""{"target":7,$seen,"item":"Green"}""", lastParams().toString())
        backend.click(ClickTarget.InImage(5.0, 6.0, 1280, 720, frame = 3), MouseButton.Right, double = true)
        val inImage = """{"target":7,"frame":3,"x":5.0,"y":6.0,"image":[1280,720],"button":"right","double":true}"""
        assertEquals(inImage, lastParams().toString())
        backend.click(ClickTarget.OnScreen(ScreenPoint(1.5, 2.0), frame = 4))
        assertEquals("""{"target":7,"frame":4,"x":1.5,"y":2.0,"button":"left","double":false}""", lastParams().toString())
    }

    @Test
    fun nothingIsSentWithoutAnOpenWindow() = runBlocking<Unit> {
        val backend = start()
        val refused = assertFailsWith<ComputerUseException.Refused> { backend.press(control("stale")) }
        assertEquals(RefusalReason.Other, refused.reason)
        assertEquals(listOf("status"), methods())
    }

    @Test
    fun eachKindOfRefusalIsToldApart() = runBlocking<Unit> {
        val backend = opened()
        assertFailsWith<ComputerUseException.StaleTarget> { backend.press(control("stale")) }
        for (code in listOf("not_found", "busy")) assertFailsWith<ComputerUseException.Failed>(code) { backend.press(control(code)) }
        val reasons = mapOf(
            "not_in_front" to RefusalReason.NotInFront,
            "covered" to RefusalReason.Covered,
            "outside_window" to RefusalReason.OutsideWindow,
            "window_gone" to RefusalReason.WindowGone,
            "window_changed" to RefusalReason.WindowGone,
            "user_took_over" to RefusalReason.UserTookOver,
            "no_permission" to RefusalReason.NoPermission,
            "dropped" to RefusalReason.Cancelled,
            "something_new" to RefusalReason.Other,
        )
        for ((code, reason) in reasons) {
            assertEquals(reason, assertFailsWith<ComputerUseException.Refused>(code) { backend.press(control(code)) }.reason, code)
        }
    }

    @Test
    fun cancellingStopsTheHelperBeforeItReturns() = runBlocking<Unit> {
        val backend = opened()
        val call = async { backend.type("hello") }
        while ("type" !in methods()) delay(5)
        call.cancel()
        assertFailsWith<CancellationException> { call.await() }
        assertEquals("cancel", methods().last())
        backend.releaseAll()
    }

    @Test
    fun releaseAllStopsACallThatRuns() = runBlocking<Unit> {
        val backend = opened()
        val call = async { runCatching { backend.type("hello") }.exceptionOrNull() }
        while ("type" !in methods()) delay(5)
        backend.releaseAll()
        assertEquals(RefusalReason.Cancelled, assertIs<ComputerUseException.Refused>(call.await()).reason)
    }

    @Test
    fun aCallThatTakesTooLongIsStopped() = runBlocking<Unit> {
        val backend = opened()
        backend.limitCalls(700)
        assertFailsWith<ComputerUseException.TimedOut> { backend.type("hello") }
        assertEquals("cancel", methods().last())
        assertTrue(backend.running)
    }

    @Test
    fun aHelperThatDoesNotStopItsCallIsEnded() = runBlocking<Unit> {
        val backend = opened("deaf")
        backend.limitCalls(700)
        assertFailsWith<ComputerUseException.TimedOut> { backend.type("hello") }
        assertFalse(alive(backend.processId))
        assertFalse(backend.running)
        assertFailsWith<ComputerUseException.NotRunning> { backend.type("again") }
    }

    @Test
    fun aHelperThatStopsByItselfIsNamedAsTheReason() = runBlocking<Unit> {
        val backend = opened()
        val failure = assertFailsWith<ComputerUseException.NotRunning> { backend.hotkey(listOf("cmd", "k")) }
        assertTrue("stopped by itself (code 9)" in failure.message.orEmpty(), failure.message)
        assertFalse(backend.running)
        assertFailsWith<ComputerUseException.NotRunning> { backend.permissions() }
    }

    @Test
    fun aHelperThatEndsWhileStartingSaysWhy() = runBlocking<Unit> {
        val failure = assertFailsWith<ComputerUseException.NotRunning> { start("crash") }
        assertTrue("(code 3). no window server" in failure.message.orEmpty(), failure.message)
        assertFailsWith<ComputerUseException.NotRunning> { HelperBackend.start(listOf("/does/not/exist")) }
    }

    @Test
    fun aHelperThatNeverAnswersOrSpeaksAnotherVersionIsEnded() = runBlocking<Unit> {
        val before = ProcessHandle.current().children().map { it.pid() }.toList().toSet()
        assertFailsWith<ComputerUseException> { start("silent", timeoutMillis = 500) }
        assertFailsWith<ComputerUseException.NotRunning> { start("newer") }
        assertEquals(before, ProcessHandle.current().children().map { it.pid() }.toList().toSet())
    }

    @Test
    fun closingClosesItsStdinAndEndsOneThatStaysByForce() = runBlocking<Unit> {
        val backend = opened("stubborn")
        backend.close()
        backend.close()
        assertEquals("closed", log.readLines().last())
        assertFalse(alive(backend.processId))
        assertFailsWith<ComputerUseException.NotRunning> { backend.press(control("stale")) }
    }

    @Test
    fun anAnswerThatIsNotUnderstoodIsNotRepeated() = runBlocking<Unit> {
        val backend = opened()
        val failure = assertFailsWith<ComputerUseException.Failed> { backend.readControls() }
        assertFalse("secret" in failure.stackTraceToString())
        // One that cannot even be told whose answer it is: nothing after it can be trusted.
        val ended = assertFailsWith<ComputerUseException.NotRunning> { backend.scroll(ScreenPoint(1.0, 1.0), 1) }
        assertFalse("secret" in ended.stackTraceToString())
        assertFalse(alive(backend.processId))
    }

    @Test
    fun aHelperThatIsNotThereIsSaid() = runBlocking<Unit> {
        assertFailsWith<ComputerUseException.NotRunning> { HelperBackend.start(Path.of("/does/not/exist")) }
    }
}
