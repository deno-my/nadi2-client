package com.nadi2.client.computer.live

import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.helperJson
import com.nadi2.client.data.live.LiveRefusal
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteIfExists
import kotlin.io.path.readLines
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue

class LiveWindowTest {
    private val log: Path = Files.createTempFile("live-helper", ".log")
    private var running: HelperBackend? = null

    @AfterTest
    fun stop() = runBlocking {
        running?.close()
        log.deleteIfExists()
        Unit
    }

    private fun listed(id: Int, process: Int = 100, started: Int = 5, belongsAs: String? = null) =
        """{"window":$id,"pid":$process,"started_ms":$started,"app":"Notes","title":"Plan","bounds":[100,100,400,300],"belongs_as":${belongsAs?.let { "\"$it\"" }}}"""

    private suspend fun fake(vararg windows: String, process: Long = 100) = LiveWindows(liveFake(log, windows.joinToString(","), process).also { running = it })

    private fun requests() = log.readLines().map { helperJson.parseToJsonElement(it).jsonObject }

    private fun methods() = requests().map { it.getValue("method").jsonPrimitive.content }

    private fun control(id: String, name: String = "Send") = UiControl(id, "AXButton", name, "", ControlBounds(120, 120, 80, 30), editable = false, focused = false)

    private val chosen = ChosenWindow(11, 100, 5, "Notes", "Plan", ControlBounds(100, 100, 400, 300), ScreenPoint(3.0, 4.0))

    private suspend fun refusal(step: suspend () -> Unit) = assertFailsWith<LiveRefused> { step() }.why

    @Test
    fun theChosenWindowIsOpenedByAllThatNamesItAndBroughtToTheFront() = runBlocking<Unit> {
        val windows = fake(listed(11))
        assertEquals(chosen, windows.at(ScreenPoint(103.0, 104.0), layers = listOf(5)))
        assertEquals("""{"x":103.0,"y":104.0,"layers":[5]}""", requests().last()["params"].toString())
        windows.open(chosen)
        val (open, forward) = requests().takeLast(2)
        assertEquals("""{"window":11,"pid":100,"started_ms":5,"live":true}""", open["params"].toString())
        assertEquals("forward" to """{"target":7}""", forward.getValue("method").jsonPrimitive.content to forward["params"].toString())
    }

    @Test
    fun aWindowThatDoesNotComeToTheFrontIsLetGo() = runBlocking<Unit> {
        val windows = fake()
        assertEquals(LiveRefusal.NotInFront, refusal { windows.open(chosen) })
        assertEquals(listOf("open", "forward", "close"), methods().takeLast(3))
    }

    /** The helper here checks nothing, so these are the app's own checks. */
    @Test
    fun withoutTheHelpersChecksAnotherWindowIsStillNeverUsed() = runBlocking<Unit> {
        val cases = mapOf(
            // One with the same title and place.
            listed(12) to LiveRefusal.Closed,
            listed(11, started = 6) to LiveRefusal.Restarted,
            listed(11, process = 101) to LiveRefusal.Restarted,
        )
        for ((windows, why) in cases) {
            val window = fake(windows).open(chosen)
            val steps = listOf<suspend () -> Unit>(
                { window.read() },
                { window.picture() },
                { window.press(control("11/1")) },
                { window.fill(control("11/1"), "x") },
                { window.pick(control("11/1"), "x") },
                { window.scroll(ScreenPoint(150.0, 150.0), 1) },
                { window.type("x") },
                { window.keys(listOf("return")) },
            )
            for (step in steps) assertEquals(why, refusal(step))
            assertEquals(emptySet(), methods().toSet() - setOf("status", "open", "forward", "windows"))
            running?.close()
        }
    }

    @Test
    fun whatIsOutsideTheWindowIsRefusedByTheAppToo() = runBlocking<Unit> {
        val window = fake(listed(12), listed(13, belongsAs = "attached"), listed(11)).open(chosen)
        assertEquals(LiveRefusal.Outside, refusal { window.press(control("12/1")) })
        assertEquals(LiveRefusal.Outside, refusal { window.fill(control("nonsense"), "x") })
        assertEquals(LiveRefusal.Outside, refusal { window.scroll(ScreenPoint(99.0, 150.0), 1) })
        val picture = window.picture()
        assertEquals(LiveRefusal.Outside, refusal { window.click(picture, 200.0, 10.0) })
        assertEquals(LiveRefusal.Outside, refusal { window.click(picture, -1.0, 10.0) })
        // The helper gave a control of a window that is not listed.
        assertEquals(LiveRefusal.Outside, refusal { window.read() })
        assertFalse(methods().any { it in setOf("press", "fill", "scroll", "click") })
        window.fill(control("13/1"), "x")
        assertContains(methods(), "fill")
    }

    @Test
    fun ourOwnWindowIsNeverChosenNorOpened() = runBlocking<Unit> {
        val own = ProcessHandle.current().pid()
        val windows = fake(listed(11), process = own)
        assertEquals(LiveRefusal.OwnWindow, refusal { windows.at(ScreenPoint(1.0, 1.0), emptyList()) })
        assertEquals(LiveRefusal.OwnWindow, refusal { windows.open(chosen.copy(processId = own)) })
        assertFalse("open" in methods())
    }

    @Test
    fun eachRefusalOfTheHelperIsToldApart() = runBlocking<Unit> {
        val window = fake(listed(11)).open(chosen)
        val codes = mapOf(
            "window_gone" to LiveRefusal.Closed, "window_changed" to LiveRefusal.Restarted, "not_in_front" to LiveRefusal.NotInFront,
            "covered" to LiveRefusal.NotInFront, "outside_window" to LiveRefusal.Outside, "wrong_target" to LiveRefusal.Outside,
            "stale" to LiveRefusal.Changed, "not_found" to LiveRefusal.Changed, "ambiguous" to LiveRefusal.Unclear,
            "private" to LiveRefusal.Private, "protected" to LiveRefusal.Password, "own_window" to LiveRefusal.OwnWindow,
            "locked" to LiveRefusal.Locked, "blocked" to LiveRefusal.Command, "not_allowed" to LiveRefusal.NotAllowed,
            "no_permission" to LiveRefusal.NoPermission, "user_took_over" to LiveRefusal.Person, "cancelled" to LiveRefusal.Stopped,
            "dropped" to LiveRefusal.Stopped, "failed" to LiveRefusal.Failed, "something_new" to LiveRefusal.Failed,
        )
        for ((code, why) in codes) assertEquals(why, refusal { window.press(control("11/1", code)) }, code)
    }

    @Test
    fun whatThePersonDoesIsHeardFromTheStart() = runBlocking<Unit> {
        val window = fake(listed(11)).open(chosen)
        window.type("x")
        val heard = withTimeout(5.seconds) { window.person.take(6).toList() }
        assertEquals(listOf(PersonInput.Move, PersonInput.Click, PersonInput.Scroll, PersonInput.Key, PersonInput.Move, PersonInput.Click), heard)
    }

    @Test
    fun thePlaceOfAnActionIsTheHelpers() = runBlocking<Unit> {
        val window = fake(listed(11)).open(chosen)
        val expected = ActedAt(ScreenPoint(5.0, 6.0), ControlBounds(1, 2, 3, 4))
        assertEquals(expected, window.type("x"))
        assertEquals(expected, window.click(window.picture(), 10.0, 10.0))
    }

    /** The whole way with the real helper on its made-up desktop. Skipped unless NADI2_HELPER_DEMO names one built with `--features demo`. */
    @Test
    fun theHelperItselfKeepsToTheWindow() = runBlocking<Unit> {
        val binary = System.getenv("NADI2_HELPER_DEMO")
        assumeTrue("NADI2_HELPER_DEMO is not set", binary != null)
        val backend = HelperBackend.start(listOf(binary, "--demo")).also { running = it }
        val windows = LiveWindows(backend)
        val chosen = windows.at(ScreenPoint(130.0, 140.0), emptyList())
        assertEquals(chosen.copy(spot = null), windows.inFront())
        assertEquals("App 100" to ScreenPoint(30.0, 40.0), chosen.app to chosen.spot)
        val replaced = chosen.copy(processStartedMillis = 5)
        assertEquals(LiveRefusal.Restarted, refusal { windows.open(replaced) })

        val window = windows.open(chosen)
        val reading = window.read()
        assertEquals("- [0] AXButton \"Press me\"\n- [1] AXTextField = \"\" (Name)\n- [2] AXPopUpButton \"Colour\"", reading.rows.text)
        assertEquals(ActedAt(ScreenPoint(160.0, 135.0), ControlBounds(120, 120, 80, 30)), window.press(reading.controls[0]))
        assertEquals(ControlBounds(120, 200, 200, 25), window.fill(reading.controls[1], "Aminah").bounds)
        window.pick(reading.controls[2], "Green")
        val picture = window.picture()
        val clicked = window.click(picture, picture.width / 2.0, picture.height / 2.0)
        assertEquals(ScreenPoint(300.0, 250.0), clicked.at)
        assertNull(clicked.bounds)
        assertEquals(chosen.bounds, window.scroll(ScreenPoint(150.0, 150.0), -3).bounds)
        window.type("hello")
        assertEquals(LiveRefusal.Failed, refusal { window.keys(listOf("cmd", "tab")) })
        assertContains(window.read().rows.text, "= \"Aminah\" (Name)")
        // The other window cannot be looked at or opened now.
        assertEquals(LiveRefusal.NotAllowed, refusal { windows.at(ScreenPoint(130.0, 140.0), emptyList()) })
        assertEquals(LiveRefusal.NotAllowed, refusal { windows.open(chosen.copy(id = 22, processId = 200)) })
        windows.close()
    }
}
