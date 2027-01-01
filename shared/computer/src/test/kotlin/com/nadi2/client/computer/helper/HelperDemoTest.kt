package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.RefusalReason
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.UiTree
import com.nadi2.client.computer.live.LiveWindows
import com.nadi2.client.data.point.PointTaken
import com.nadi2.client.data.point.ScreenBox
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue

/**
 * Our backend against the real helper on its made-up desktop, which touches no screen or input. Skipped unless
 * NADI2_HELPER_DEMO names a helper built with `cargo build --features demo`.
 */
class HelperDemoTest {
    @Test
    fun bothSidesUnderstandEachOther() = runBlocking<Unit> {
        val binary = System.getenv("NADI2_HELPER_DEMO")
        assumeTrue("NADI2_HELPER_DEMO is not set", binary != null)
        val backend = HelperBackend.start(listOf(binary, "--demo", "--explain"))
        try {
            assertTrue(backend.permissions().accessibility)
            val (target, decoy) = backend.windows()
            backend.open(target)
            val tree = assertIs<UiTree.Full>(backend.readControls())
            val own = backend.explainWindows().onScreen.single()
            assertEquals(target.id to "is_target", own.window to own.whyNot)
            fun named(name: String) = tree.controls.first { it.name == name }
            backend.press(named("Press me"))
            backend.setText(named("Name"), "Aminah")
            val changes = assertIs<UiTree.Changes>(backend.readControls(since = tree.revision))
            assertEquals("Aminah", changes.changed.single().text)
            backend.pick(named("Colour"), "Green")

            val picture = assertIs<Screenshot.Image>(backend.screenshot(maxWidth = 200))
            assertEquals(200 to 150, picture.width to picture.height)
            assertEquals(Screenshot.Unchanged(picture.frame), backend.screenshot(since = picture.frame))
            backend.click(ClickTarget.InImage(25.0, 15.0, 200, 150, picture.frame))
            backend.click(ClickTarget.OnScreen(ScreenPoint(150.0, 130.0), picture.frame), double = true)
            backend.scroll(ScreenPoint(150.0, 150.0), -3)
            backend.type("hello")
            backend.hotkey(listOf("cmd", "k"))
            backend.releaseAll()

            val gone = named("Press me").copy(name = "Send")
            assertFailsWith<ComputerUseException.StaleTarget> { backend.press(gone) }
            assertFailsWith<ComputerUseException.StaleTarget> {
                backend.click(ClickTarget.OnScreen(ScreenPoint(150.0, 130.0), frame = 99))
            }
            val outside = assertFailsWith<ComputerUseException.Refused> { backend.scroll(ScreenPoint(5.0, 5.0), 1) }
            assertEquals(RefusalReason.OutsideWindow, outside.reason)
            val other = assertFailsWith<ComputerUseException.Refused> { backend.screenshot(window = decoy) }
            assertEquals(RefusalReason.Other, other.reason)
            val replaced = target.copy(processStartedMillis = 5)
            assertEquals(RefusalReason.WindowGone, assertFailsWith<ComputerUseException.Refused> { backend.open(replaced) }.reason)
            assertFailsWith<ComputerUseException.Refused> { backend.type("x") }
        } finally {
            backend.close()
        }
    }

    /** Bots, Point and Ask and Live Assist in one helper: each takes pictures, and whoever is done or stays idle is in nobody's way. */
    @Test
    fun allPartsOfTheAppGetPicturesFromOneHelper() = runBlocking<Unit> {
        val binary = System.getenv("NADI2_HELPER_DEMO")
        assumeTrue("NADI2_HELPER_DEMO is not set", binary != null)
        val program = Files.createTempFile("nadi2-helper-shared", "")
        Files.copy(Path.of(binary), program, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
        val command = listOf(program.toString(), "--demo", "--alone")
        val started = mutableListOf<HelperProcess>()
        val shared = SharedHelper { HelperProcess.start(command).also(started::add) }
        val area = ScreenBox(110, 110, 60, 40)
        val pointing = PointHelper(3.seconds, shared)
        try {
            assertNull(pointing.begin())
            assertIs<PointTaken.Picture>(pointing.take(area, emptyList()))
            // Pointing stays open, as behind an answer that is being read.
            val bot = HelperBackend.start(shared)
            val window = bot.windows().first()
            bot.open(window)
            val seen = assertIs<Screenshot.Image>(bot.screenshot())

            // Another one for the page with the permissions, which takes no picture, whichever ends first.
            val check = HelperBackend.start(command)
            assertTrue(check.permissions().screenRecording)
            assertIs<Screenshot.Image>(bot.screenshot())
            check.close()

            val live = LiveWindows.start(shared)
            live.open(live.at(ScreenPoint(150.0, 130.0), emptyList())).picture()
            assertIs<PointTaken.Picture>(pointing.take(area, emptyList()))
            bot.click(ClickTarget.OnScreen(ScreenPoint(150.0, 130.0), seen.frame))
            live.close()
            assertIs<Screenshot.Image>(bot.screenshot())
            pointing.end()
            assertIs<Screenshot.Image>(bot.screenshot())
            assertEquals(1, started.size)

            bot.close()
            withTimeout(10.seconds) { while (started.single().isAlive) delay(5) }
            assertNull(pointing.begin())
            assertIs<PointTaken.Picture>(pointing.take(area, emptyList()))
            assertEquals(2, started.size)
        } finally {
            started.forEach { it.stop() }
            Files.delete(program)
        }
    }

    /** Two helpers of one program file, as an app that runs twice starts them. */
    @Test
    fun onlyOneOfTwoHelpersTakesPictures() = runBlocking<Unit> {
        val binary = System.getenv("NADI2_HELPER_DEMO")
        assumeTrue("NADI2_HELPER_DEMO is not set", binary != null)
        // A file of its own, as the lock is for each file and other tests use that one.
        val program = Files.createTempFile("nadi2-helper-alone", "")
        Files.copy(Path.of(binary), program, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
        val command = listOf(program.toString(), "--demo", "--alone")
        val first = HelperBackend.start(command)
        val second = HelperBackend.start(command)
        try {
            for (helper in listOf(first, second)) helper.open(helper.windows().first())
            assertIs<Screenshot.Image>(first.screenshot())
            assertFailsWith<ComputerUseException.Failed> { second.screenshot() }
            assertTrue(second.running)
            assertTrue(second.permissions().screenRecording)
            val controls = assertIs<UiTree.Full>(second.readControls()).controls
            second.press(controls.first { it.name == "Press me" })
            first.close()
            assertIs<Screenshot.Image>(second.screenshot())
        } finally {
            first.close()
            second.close()
            Files.delete(program)
        }
    }
}
