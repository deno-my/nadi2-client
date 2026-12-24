package com.nadi2.client.computer.axp

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

class AxpCuBackendTest {
    private val server = FakeAxpServer("boot")
    private val client = AxpCuClient(server.port, "boot", jobTimeoutMillis = 700)
    private var exit: String? = null
    private var stopped = 0
    private val backend = AxpCuBackend(client, { exit }, { stopped++ })
    private val button = UiControl("0a1b2c3d", "AXButton", "Go", "", ControlBounds(10, 20, 81, 30), editable = false, focused = false)

    @AfterTest
    fun stop() {
        client.close()
        server.close()
    }

    @Test
    fun opensOneSessionWithTheTokenAndOnlyTheToolsItNeeds() = runBlocking<Unit> {
        backend.press(button)
        backend.type("hello")

        val asked = server.opened.single()
        assertEquals("1.0.0", asked.getValue("protocol_version").jsonPrimitive.content)
        assertEquals(setOf("capabilities", "protocol_version", "resources", "profiles", "sandbox_tier"), asked.keys)
        val tools = asked.getValue("capabilities").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(AXP_CAPABILITIES, tools)
        assertTrue(tools.none { "shell" in it || "resource" in it || "browser" in it || "voice" in it || "down" in it })
        assertEquals("keys", server.jobs.last().params.getValue("mode").jsonPrimitive.content)
    }

    @Test
    fun aWrongTokenIsRefused() = runBlocking<Unit> {
        AxpCuClient(server.port, "wrong").use { other ->
            val refused = assertFailsWith<ComputerUseException.Refused> { other.open() }
            assertFalse("wrong" in refused.message.orEmpty())
        }
    }

    @Test
    fun aToolOutsideTheSessionIsRefused() = runBlocking<Unit> {
        assertFailsWith<ComputerUseException.Refused> { client.run("shell_exec") }
        assertTrue(server.jobs.isEmpty())
    }

    @Test
    fun readsTheControlsAndThenOnlyTheChanges() = runBlocking<Unit> {
        server.states["desktop://a11y/compact"] =
            """{"seq":4,"nodes":[{"id":"0a1b2c3d","role":"AXButton","name":"Go","bounds":[10,20,81,30]}],"total_nodes":1,"truncated":true,"gen":9}"""
        server.states["desktop://a11y/delta?since=4"] =
            """{"seq":5,"since_seq":4,"unchanged":false,"changed":[{"id":"0a1b2c3d","role":"AXButton","name":"Go","bounds":[10,20,81,30],"focused":true}],"removed":["ff"],"total_nodes":1}"""
        server.states["desktop://a11y/delta?since=1"] =
            """{"seq":5,"since_seq":1,"unchanged":false,"full_reset":true,"added":[{"id":"a","role":"AXTextField","text":"x","bounds":[0,0,1,1],"editable":true}],"total_nodes":1}"""

        assertEquals(UiTree.Full(4, listOf(button), truncated = true), backend.readControls())
        assertEquals(UiTree.Changes(5, emptyList(), listOf(button.copy(focused = true)), listOf("ff")), backend.readControls(since = 4))
        assertIs<UiTree.Full>(backend.readControls(since = 1), "a forgotten tree comes back whole")
    }

    @Test
    fun aFailedReadIsAFailureAndNotAnEmptyScreen() = runBlocking<Unit> {
        server.states["desktop://a11y/compact"] = """{"error":"macOS Accessibility permission denied","nodes":[]}"""
        val failure = assertFailsWith<ComputerUseException.Failed> { backend.readControls() }
        assertTrue("permission denied" in failure.message.orEmpty())
    }

    @Test
    fun anUnchangedScreenshotIsNotSentAgain() = runBlocking<Unit> {
        val first = assertIs<Screenshot.Image>(backend.screenshot())
        assertContentEquals("picture 1".toByteArray(), first.jpeg)
        assertEquals(1280 to 720, first.width to first.height)
        assertEquals(Screenshot.Unchanged(1), backend.screenshot(since = first.frame))
    }

    @Test
    fun aScreenThatChangedByItselfIsNotCalledUnchanged() = runBlocking<Unit> {
        val first = backend.screenshot()
        server.screen = 2
        // The server on its own still answers 304, which is why the backend makes it look again.
        assertEquals(Screenshot.Unchanged(1), client.screenshot(1280, 75, first.frame))
        assertEquals(2, assertIs<Screenshot.Image>(backend.screenshot(since = first.frame)).frame)
    }

    @Test
    fun aClickOnAPlaceThatChangedIsRefused() = runBlocking<Unit> {
        val frame = backend.screenshot().frame
        val target = ClickTarget.InImage(5.0, 6.0, 1280, 720, frame)
        backend.click(target)
        server.screen = 2
        assertFailsWith<ComputerUseException.StaleTarget> { backend.click(target) }

        val sent = server.jobs.first { it.name == "ui_click" }.params
        assertEquals(frame.toString(), sent.getValue("frame_seq").jsonPrimitive.content)
        assertEquals("true", sent.getValue("verify_visual").jsonPrimitive.content)
        assertEquals("image", sent.getValue("coord_space").jsonPrimitive.content)
    }

    @Test
    fun theMiddleOfAControlIsWhereToClick() {
        assertEquals(ScreenPoint(50.5, 35.0), button.bounds.center)
        assertEquals(ScreenPoint(-95.0, -40.0), ControlBounds(-100, -50, 10, 20).center, "a screen to the left of the main one")
        assertNull(ControlBounds(10, 20, 0, 30).center)
    }

    @Test
    fun cancellingStopsTheJobAndLetsGoOfEverything() = runBlocking<Unit> {
        server.hanging += "ui_hotkey"
        val call = async { backend.hotkey(listOf("cmd", "k")) }
        while (server.jobs.isEmpty()) delay(5)
        call.cancel()
        assertFailsWith<CancellationException> { call.await() }

        assertEquals(1, server.cancelled.size)
        assertEquals(listOf("ui_hotkey", "ui_release_all"), server.jobNames())
    }

    @Test
    fun aLongTextIsTypedInPiecesSoThatCancellingStopsIt() = runBlocking<Unit> {
        val text = "a".repeat(39) + "😀" + "b".repeat(50)
        backend.type(text)
        val typed = server.jobs.map { it.params.getValue("text").jsonPrimitive.content }
        assertEquals(text, typed.joinToString(""))
        assertEquals(listOf(41, 40, 10), typed.map { it.length })
        assertTrue(AxpCuBackend.pieces("").isEmpty())

        server.jobs.clear()
        val call = async { backend.type("x".repeat(100_000)) }
        while (server.jobs.size < 3) delay(1)
        call.cancel()
        assertFailsWith<CancellationException> { call.await() }
        assertTrue(server.jobs.size < 2_000, "typed ${server.jobs.size} pieces after being cancelled")
        assertEquals("ui_release_all", server.jobNames().last())
    }

    @Test
    fun aJobThatNeverEndsIsStoppedAndStartedOnlyOnce() = runBlocking<Unit> {
        server.hanging += "ui_type"
        assertFailsWith<ComputerUseException.Failed> { backend.type("x") }
        assertEquals(1, server.cancelled.size)
        assertEquals(listOf("ui_type", "ui_release_all"), server.jobNames())
    }

    @Test
    fun aFailureLetsGoOfEverything() = runBlocking<Unit> {
        server.failing["ui_scroll"] = "no such window"
        val failure = assertFailsWith<ComputerUseException.Failed> { backend.scroll(ScreenPoint(1.0, 1.0), -3) }
        assertTrue("no such window" in failure.message.orEmpty())
        assertEquals(listOf("ui_scroll", "ui_release_all"), server.jobNames())
    }

    @Test
    fun closingLetsGoClosesTheSessionAndStopsTheServerOnce() = runBlocking<Unit> {
        backend.press(button)
        backend.close()
        backend.close()
        assertEquals("ui_release_all", server.jobNames().last())
        assertEquals(1, server.closedSessions.get())
        assertEquals(1, stopped)
        assertFailsWith<ComputerUseException.NotRunning> { backend.press(button) }
    }

    @Test
    fun aServerThatStoppedIsNamedAsTheReason() = runBlocking<Unit> {
        backend.press(button)
        server.close()
        exit = "The driver stopped by itself (code 9)."
        val failure = assertFailsWith<ComputerUseException.NotRunning> { backend.press(button) }
        assertEquals(exit, failure.message)
        backend.close()
        assertEquals(1, stopped)
    }

    @Test
    fun aNewSessionIsOpenedBeforeTheServerRunsOutOfJobKeys() = runBlocking<Unit> {
        repeat(1_001) { client.run("ui_release_all") }
        assertEquals(2, server.opened.size)
        assertEquals(1, server.closedSessions.get())
        assertEquals(1_001, server.jobs.mapNotNull { it.key }.toSet().size)
    }

    @Test
    fun itPromisesNoLimitToOneApp() = assertFalse(backend.limits.canLimitToOneApp)

    @Test
    fun nothingStartsWithoutTheDevFlag() = runBlocking<Unit> {
        System.clearProperty(AxpCuBackend.DEV_FLAG)
        val stateDir = Files.createTempDirectory("axp-off")
        assertNull(AxpCuBackend.startIfEnabled(Path.of("/does/not/exist"), stateDir.resolve("state")))
        assertFalse(Files.exists(stateDir.resolve("state")))
        Files.delete(stateDir)
    }
}
