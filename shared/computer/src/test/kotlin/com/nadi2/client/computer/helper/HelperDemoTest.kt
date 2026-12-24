package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.RefusalReason
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.UiTree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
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
}
