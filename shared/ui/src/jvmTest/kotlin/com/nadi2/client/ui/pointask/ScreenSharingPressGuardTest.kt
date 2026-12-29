package com.nadi2.client.ui.pointask

import com.nadi2.client.ui.files.MacSharePicker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

private fun named(): List<Long> = ProcessHandle.allProcesses().filter { it.info().command().orElse("").endsWith("/ScreensharingAgent") }.map { it.pid() }.toList()

/** The process that Apple's Screen Sharing presses the mouse with now, or null when nobody uses this Mac through it. */
internal fun screenSharing(): Long? = named().firstOrNull(MacPressGuard.screenSharing::isRunningAs)

/** Whose presses count, by the process that made them and its signature. No window and no event. */
class ScreenSharingPressGuardTest {
    @Test
    fun onlyTheMouseTheKeyboardAndScreenSharingAreThePersons() {
        val asked = mutableListOf<Long>()
        fun counts(maker: Long?) = isPersons(maker) { asked.add(it) && it == 5_509L }
        assertTrue(counts(0))
        assertFalse(counts(null), "one that does not say")
        assertEquals(emptyList(), asked, "neither needs a look at a process")
        assertTrue(counts(5_509))
        assertFalse(counts(4_242))
        assertFalse(isPersons(5_509) { error("macOS does not answer") }, "one that cannot be checked")
    }

    @Test
    fun aProcessIsLookedAtAgainForEachPress() {
        var runs = true
        val counts = { isPersons(5_509) { runs } }
        assertTrue(counts())
        runs = false
        assertFalse(counts(), "the number may be another process's by now")
    }

    @Test
    fun aProcessIsKnownByItsIdentifierAndNotItsName() {
        assumeTrue(MacSharePicker.available)
        // Apple's sleep, which goes by the name of Screen Sharing's program.
        val sleep = ProcessBuilder("/bin/bash", "-c", "exec -a ScreensharingAgent /bin/sleep 60").start()
        try {
            val apples = AppleProgram("com.apple.sleep")
            val end = System.nanoTime() + 5_000_000_000
            while (!apples.isRunningAs(sleep.pid()) && System.nanoTime() < end) Thread.sleep(50)
            assertTrue(apples.isRunningAs(sleep.pid()), "Apple's own, by its identifier")
            assertFalse(MacPressGuard.screenSharing.isRunningAs(sleep.pid()), "another of Apple's own")
        } finally {
            sleep.destroyForcibly().waitFor()
        }
        assertFalse(AppleProgram("com.apple.sleep").isRunningAs(sleep.pid()), "one that has ended")
    }

    @Test
    fun theRightIdentifierIsNotEnoughWithoutApplesSignature() {
        assumeTrue(MacSharePicker.available)
        val own = ProcessHandle.current()
        val shown = ProcessBuilder("/usr/bin/codesign", "-dv", own.info().command().get()).redirectErrorStream(true).start().inputStream.bufferedReader().use { it.readText() }
        val identifier = assertNotNull(Regex("(?m)^Identifier=(.+)$").find(shown), shown).groupValues[1]
        assertFalse(AppleProgram(identifier).isRunningAs(own.pid()), "Java signed as $identifier, but not by Apple")
    }

    @Test
    fun whatCannotBeLookedUpIsNotScreenSharing() {
        assumeTrue(MacSharePicker.available)
        val own = ProcessHandle.current().pid()
        for (none in listOf(own, -1, 0, Int.MAX_VALUE.toLong())) assertFalse(MacPressGuard.screenSharing.isRunningAs(none), "$none")
        screenSharing()?.let { assertFalse(MacPressGuard.screenSharing.isRunningAs((1L shl 32) + it), "a number too large for a process") }
        assertFalse(AppleProgram("not \" a requirement").isRunningAs(own))
    }

    @Test
    fun theRealOneIsKnown() {
        assumeTrue("nobody uses this Mac through Screen Sharing", MacSharePicker.available && named().isNotEmpty())
        val real = assertNotNull(screenSharing())
        val began = System.nanoTime()
        repeat(20) { assertTrue(isPersons(real, MacPressGuard.screenSharing::isRunningAs)) }
        println("Screen Sharing is process $real. A look takes ${(System.nanoTime() - began) / 20 / 1_000} microseconds.")
    }
}
