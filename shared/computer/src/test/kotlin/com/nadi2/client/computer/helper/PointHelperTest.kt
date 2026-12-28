package com.nadi2.client.computer.helper

import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.nio.file.Path
import java.util.Collections
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assume.assumeTrue

/** Pointing through a stand-in for the helper, and through the real one on its made-up desktop. */
class PointHelperTest {
    private val started = Collections.synchronizedList(mutableListOf<HelperProcess>())

    private fun test(behaviour: String = "well", stuckAfter: Int = 60_000, check: suspend (PointHelper, Path) -> Unit) = runBlocking {
        val command = fakeHelper(behaviour)
        try {
            check(PointHelper(stuckAfter.milliseconds) { HelperProcess.start(command).also { started += it } }, Path.of(command.last()))
        } finally {
            started.forEach { it.stop() }
        }
    }

    private suspend fun PointHelper.at(x: Int, layers: List<Long> = emptyList()) = at(ScreenPlace(x.toDouble(), 2.5), layers)

    @Test
    fun itSaysWhatIsAtAPlace() = test { helper, log ->
        val at = assertIs<PointAnswer.Seen>(helper.at(-1, layers = listOf(41, 42))).at
        assertEquals(listOf("Safari", "Costs", "Shop", "https://example.com"), listOf(at.app, at.windowTitle, at.pageTitle, at.pageUrl))
        assertEquals(100L to ScreenBox(0, 0, 900, 700), at.processId to at.window)
        assertEquals(listOf(null, ScreenBox(-5, 2, 3, 4)), at.elements.map { it.box })
        assertEquals(listOf("AXRow", "", "RM 3,500", "d"), at.elements.last().run { listOf(role, name, value, description) })
        assertTrue(""""x":-1.0,"y":2.5,"layers":[41,42]""" in log.readLines().single(), "our own windows are named")
    }

    @Test
    fun everyRefusalHasItsReason() = test { helper, _ ->
        val expected = listOf(
            PointRefusal.PASSWORD, PointRefusal.PRIVATE, PointRefusal.SECRET, PointRefusal.OWN_WINDOW, PointRefusal.LOCKED, PointRefusal.NO_PERMISSION, PointRefusal.UNCLEAR, PointRefusal.UNREADABLE, null, PointRefusal.UNREADABLE,
        )
        for ((x, why) in expected.withIndex()) assertEquals(why?.let(PointAnswer::Refused) ?: PointAnswer.Nothing, helper.at(x), FakeHelperMain.POINT_CODES[x])
        assertEquals(PointAnswer.Refused(PointRefusal.UNREADABLE), helper.at(-2), "an answer that is not understood")
        assertEquals(1, started.size)
    }

    @Test
    fun aQuestionThatTookTooLongHoldsUpTheNextOnlyUntilTheHelperIsReplaced() = test(stuckAfter = 300) { helper, log ->
        assertNull(helper.begin())
        assertNull(withTimeoutOrNull(100.milliseconds) { helper.at(-3) })
        assertNull(withTimeoutOrNull(50.milliseconds) { helper.at(-1) }, "it is still at the one before")
        assertEquals(2, log.readLines().size, "and is not asked two things")
        withTimeoutOrNull(300.milliseconds) { helper.at(-1) }
        assertIs<PointAnswer.Seen>(withTimeoutOrNull(1.minutes) { helper.at(-1) })
        assertEquals(2, started.size)
    }

    @Test
    fun aHelperThatEndedIsStartedAgain() = test { helper, _ ->
        assertNull(helper.begin())
        started.single().stop()
        assertIs<PointAnswer.Seen>(helper.at(-1))
        assertEquals(2, started.size)
    }

    @Test
    fun withoutAHelperNothingCanBeRead() = test("crash") { helper, _ ->
        assertEquals(PointRefusal.UNREADABLE, helper.begin())
        assertEquals(PointAnswer.Refused(PointRefusal.UNREADABLE), helper.at(-1))
        helper.restore()
    }

    @Test
    fun aPermissionGivenMeanwhileCountsWithoutReopeningTheApp() = test("learns") { helper, _ ->
        assertEquals(PointRefusal.NO_PERMISSION, helper.begin())
        assertNull(helper.begin())
        assertNull(helper.begin())
        assertEquals(2, started.size, "and one that is allowed stays")
    }

    @Test
    fun theRealHelperUnderstandsIt() = runBlocking {
        val binary = System.getenv("NADI2_HELPER_DEMO")
        assumeTrue("NADI2_HELPER_DEMO is not set", binary != null)
        val helper = PointHelper(3.seconds) { HelperProcess.start(listOf(binary, "--demo")).also { started += it } }
        try {
            assertNull(helper.begin())
            assertTrue(assertIs<PointAnswer.Seen>(helper.at(ScreenPlace(150.0, 130.0), listOf(5))).at.elements.isNotEmpty())
            assertEquals(PointAnswer.Nothing, helper.at(ScreenPlace(-4000.0, -4000.0), emptyList()))
            helper.restore()
        } finally {
            started.forEach { it.stop() }
        }
    }
}
