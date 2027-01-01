package com.nadi2.client.computer.helper

import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointTaken
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.nio.file.Path
import java.util.Collections
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import org.junit.Assume.assumeTrue

/** Pointing through a stand-in for the helper, and through the real one on its made-up desktop. */
class PointHelperTest {
    private val started = Collections.synchronizedList(mutableListOf<HelperProcess>())

    private fun test(behaviour: String = "well", stuckAfter: Int = 60_000, check: suspend (PointHelper, Path) -> Unit) = runBlocking {
        val command = fakeHelper(behaviour)
        try {
            check(PointHelper(stuckAfter.milliseconds, SharedHelper { HelperProcess.start(command).also { started += it } }), Path.of(command.last()))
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

    private suspend fun PointHelper.take(x: Int, layers: List<Long> = emptyList()) = take(ScreenBox(x, 2, 30, 40), layers)

    @Test
    fun aPictureComesWithWhoseItIs() = test { helper, log ->
        val one = assertIs<PointTaken.Picture>(helper.take(-1, layers = listOf(41, 42)))
        assertEquals(listOf("Safari", "Costs", "Shop", "https://example.com"), listOf(one.app, one.windowTitle, one.pageTitle, one.pageUrl))
        assertEquals(Triple(100L, 2, 1), Triple(one.processId, one.picture.width, one.picture.height))
        assertContentEquals(byteArrayOf(1, 2, 3), one.picture.png)
        assertTrue(""""x":-1,"y":2,"width":30,"height":40,"layers":[41,42]""" in log.readLines().single(), "our own windows are named")
        val several = assertIs<PointTaken.Picture>(helper.take(-2))
        assertEquals(listOf(null, null, null, null, null), listOf(several.app, several.processId, several.windowTitle, several.pageTitle, several.pageUrl))
        assertEquals(PointTaken.Refused(PointRefusal.UNREADABLE), helper.take(-3), "an answer that is not understood")
    }

    @Test
    fun everyRefusalOfAPictureHasItsReason() = test { helper, _ ->
        val expected = listOf(
            PointRefusal.PASSWORD, PointRefusal.PRIVATE, PointRefusal.OWN_WINDOW, PointRefusal.LOCKED, PointRefusal.NO_PERMISSION, PointRefusal.NO_RECORDING, PointRefusal.UNCLEAR,
            PointRefusal.UNREADABLE, PointRefusal.UNREADABLE, PointRefusal.UNREADABLE, PointRefusal.UNREADABLE,
        )
        assertEquals(FakeHelperMain.AREA_CODES.size, expected.size)
        for ((x, why) in expected.withIndex()) assertEquals(PointTaken.Refused(why), helper.take(x), FakeHelperMain.AREA_CODES[x])
        assertEquals(1, started.size, "no refusal starts another helper")
    }

    @Test
    fun aPictureThatIsNotTakenIsNotedWithoutAnythingFromTheScreen() = runBlocking {
        val lines = mutableListOf<String>()
        val command = fakeHelper("well")
        val helper = PointHelper(3.seconds, SharedHelper { HelperProcess.start(command).also { started += it } }, lines::add)
        try {
            assertIs<PointTaken.Picture>(helper.take(-1))
            assertEquals(emptyList(), lines)
            helper.take(0)
            helper.take(-3)
            val expected = listOf(FakeHelperMain.AREA_CODES[0], "not understood")
            assertEquals(expected.map { "Point and Ask: no picture of 30 by 40, $it after N ms" }, lines.map { it.replace(Regex("\\d+ ms"), "N ms") })
        } finally {
            started.forEach { it.stop() }
        }
    }

    @Test
    fun aQuestionThatTookTooLongHoldsUpTheNextOnlyUntilThereIsAnotherSession() = test(stuckAfter = 300) { helper, log ->
        assertNull(helper.begin())
        assertNull(withTimeoutOrNull(100.milliseconds) { helper.at(-3) })
        assertNull(withTimeoutOrNull(50.milliseconds) { helper.at(-1) }, "it is still at the one before")
        assertEquals(2, log.readLines().size, "and is not asked two things")
        withTimeoutOrNull(300.milliseconds) { helper.at(-1) }
        assertIs<PointAnswer.Seen>(withTimeoutOrNull(1.minutes) { helper.at(-1) })
        assertEquals(1, started.size, "the others who use the helper keep it")
    }

    @Test
    fun aHelperThatIsStuckForGoodIsReplaced() = test("deaf", stuckAfter = 300) { helper, _ ->
        assertNull(withTimeoutOrNull(100.milliseconds) { helper.at(-3) })
        while (started.size < 2) withTimeoutOrNull(500.milliseconds) { helper.at(-1) }
        assertFalse(started.first().isAlive)
        assertIs<PointAnswer.Seen>(withTimeoutOrNull(1.minutes) { helper.at(-1) })
    }

    @Test
    fun aNewPermissionCountsAlsoWhenAnotherPartOfTheAppHadStartedTheHelper() = runBlocking<Unit> {
        val command = fakeHelper("learns")
        val shared = SharedHelper { HelperProcess.start(command).also { started += it } }
        val other = shared.session { true }
        // Its first look finds the file empty, so this one was told no.
        while (Path.of(command.last()).readLines().isEmpty()) other.send("status", JsonObject(emptyMap())).await()
        try {
            assertNull(PointHelper(3.seconds, shared).begin())
            assertEquals(2, started.size)
        } finally {
            started.forEach { it.stop() }
        }
    }

    @Test
    fun oneWithoutThePermissionIsNotKept() = test("denied") { helper, _ ->
        repeat(2) { assertEquals(PointRefusal.NO_PERMISSION, helper.begin()) }
        assertEquals(2, started.size, "one for each time")
        assertTrue(started.none { it.isAlive })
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
        val helper = PointHelper(3.seconds, SharedHelper { HelperProcess.start(listOf(binary, "--demo")).also { started += it } })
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
