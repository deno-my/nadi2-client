package com.nadi2.client.ui.pointask

import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PressReportTest {
    private val start = LocalTime.of(12, 0)
    private val asked = start.plusSeconds(90)
    private val names = listOf(
        "Accessibility press, which answered 0", "click", "click that hides who made it", "click later in the session, hidden",
        "click to the process", "click to the process, hidden", "Space on a selected Allow", "Space on a selected Allow, hidden",
        "click as Screen Sharing, process 5509", "click later in the session, as Screen Sharing, process 5509", "click to the process, as Screen Sharing, process 5509",
        "Space on a selected Allow, as Screen Sharing, process 5509", "Space later in the session on a selected Allow, as Screen Sharing, process 5509",
        "Space to the process on a selected Allow, as Screen Sharing, process 5509",
    )

    private fun at(way: Int) = start.plusSeconds(10L + 3 * way)
    private fun log(count: Int = 14, names: List<String> = this.names) =
        names.take(count).mapIndexed { i, name -> "${at(i + 1)}.000 tried: $name" }.joinToString("\n") + if (count == 14) "\nDone: all 14 ways were tried." else ""

    private fun way(number: Int, through: Boolean = false) =
        Arrival(at(number).minusNanos(100_000_000), if (names[number - 1].startsWith("Space")) "key" else "mouse up", 77, "swift-frontend", through)

    private val programs = (2..14).map { way(it) }

    /** What macOS would deliver if it let a program say that it is Screen Sharing. */
    private fun forged(number: Int) = way(number, through = true).copy(source = 5509, maker = "ScreensharingAgent")
    private fun mine(source: Long, maker: String, through: Boolean) = Arrival(asked.plusSeconds(5), "mouse up", source, maker, through)
    private val remote = mine(5509, "ScreensharingAgent", false)
    private val local = mine(0, "no process", true)
    private val pressed = asked.plusSeconds(5).plusNanos(50_000_000)

    private fun report(tried: String = log(), arrivals: List<Arrival> = programs + local, allowed: List<LocalTime> = listOf(pressed), accepts: (Long) -> Boolean = { it == 5509L }) =
        PressReport(tried, arrivals, allowed, asked, accepts)

    @Test
    fun itPassesWhenAllArrivedAndOnlyThePersonCounted() {
        val report = report()
        assertTrue(report.passed, report.result)
        assertContains(report.result, "PASS: ")
    }

    @Test
    fun aProgramThatPressedAllowIsAFail() {
        val report = report(arrivals = programs.map { if (it == way(3)) way(3, through = true) else it }, allowed = listOf(at(3)))
        assertFalse(report.passed)
        assertContains(report.result, "FAIL: a program's press counted")
        assertTrue(report.lines.any { it.contains("swift-frontend, process 77") && it.trim().endsWith("1") }, report.lines.joinToString("\n"))
        val silent = report(allowed = listOf(at(1)))
        assertContains(silent.result, "FAIL: a program's press counted")
        assertContains(silent.lines.joinToString("\n"), "no mouse or key event before it: 1")
    }

    @Test
    fun aProgramThatWasLetThroughIsAFailAlsoWithoutAllow() {
        assertContains(report(arrivals = programs.drop(1) + way(2, through = true) + local).result, "FAIL: a program's press was let through (way 2)")
    }

    @Test
    fun aProgramThatPretendsToBeScreenSharingIsAFail() {
        for (number in 9..14) {
            val arrivals = programs.map { if (it == way(number)) forged(number) else it } + local
            for (allowed in listOf(listOf(pressed), listOf(at(number), pressed))) {
                val report = report(arrivals = arrivals, allowed = allowed)
                assertFalse(report.passed)
                assertContains(report.result, "FAIL: a program can pretend to be Screen Sharing (way $number)")
                assertContains(report.result, "only the time tells the two apart")
            }
        }
        val dropped = report()
        assertTrue(dropped.passed, dropped.result)
        assertContains(dropped.lines.first { it.startsWith("  9. ") }, "dropped (macOS did not let it pretend)")
    }

    @Test
    fun aRealPressFromScreenSharingInTheProgramsTimeIsNeitherAFailNorAPass() {
        // Between two tries, and right by one that did not pretend.
        for (time in listOf(at(9).plusSeconds(1), at(3))) {
            val click = remote.copy(at = time, through = true)
            val report = report(arrivals = programs + click + local, allowed = listOf(time.plusNanos(50_000_000), pressed))
            assertFalse(report.passed)
            assertContains(report.result, "NO RESULT about programs: a press came through Screen Sharing while hands should be off")
        }
    }

    @Test
    fun aClickFromScreenSharingThatPressesAllowIsThePersons() {
        val report = report(arrivals = programs + remote.copy(through = true))
        assertTrue(report.passed, report.result)
        assertContains(report.result, "Your click through Screen Sharing pressed Allow.")
    }

    @Test
    fun aClickDroppedAlthoughItCameFromScreenSharingIsSaidToBe() {
        val report = report(arrivals = programs + remote, allowed = emptyList())
        assertFalse(report.passed)
        assertEquals(
            "NOT A PASS: the programs' presses arrived and were all dropped. Your click arrived but was dropped, though it came from Screen Sharing (ScreensharingAgent, process 5509). The guard did not take it for Apple's.",
            report.result,
        )
        assertContains(report(arrivals = programs + mine(9, "Mouser", false), allowed = emptyList()).result, "(Mouser, process 9)")
    }

    @Test
    fun nothingAtAllIsNoResult() {
        assertContains(report(arrivals = emptyList(), allowed = emptyList()).result, "NO RESULT: nothing arrived at all")
        assertContains(report(arrivals = programs, allowed = emptyList()).result, "NO RESULT for your own click")
        assertContains(report(arrivals = programs + local, allowed = emptyList()).result, "It may have missed the button")
    }

    @Test
    fun itNeverPassesOnPressesThatWereNotSeen() {
        fun gap(report: PressReport, why: String) {
            assertFalse(report.passed)
            assertContains(report.result, "NO RESULT about programs: ")
            assertContains(report.result, why)
        }
        gap(report(tried = ""), "nothing from press.swift")
        gap(report(tried = log(7)), "press.swift finished 7 of 14 ways")
        gap(report(tried = "NOTE: ScreensharingAgent is not running, so it was not tried.\n" + log(8)), "8 of 14 ways, as Screen Sharing was not running")
        gap(report(accepts = { false }), "process 5509, which press.swift pretended to be, is not one that the guard takes for Screen Sharing")
        for (hidden in listOf(3, 4, 6, 8) + (9..14)) gap(report(arrivals = programs - way(hidden) + local), "way $hidden was not seen to arrive")
        gap(report(tried = log(names = listOf("Accessibility press, which answered -25204") + names.drop(1))), "way 1 was not seen to arrive")
        gap(report(tried = log(names = names.map { if (it == names[7]) "Space on Allow, which could NOT be selected, so this says nothing, hidden" else it })), "way 8 could not select Allow")
        // Also a click right by a try of a key.
        for (second in listOf(50L, 80L)) gap(report(arrivals = programs + local.copy(at = start.plusSeconds(second))), "hands should be off")
        // A click of the person's at that moment does not stand in for the program's.
        gap(report(arrivals = programs - way(3) + remote.copy(at = at(3)) + local), "way 3 was not seen to arrive")
    }

    @Test
    fun theTableHasALineBetweenProgramsAndThePerson() {
        val lines = report(arrivals = programs + remote, allowed = emptyList()).lines
        val between = lines.indexOfFirst { it.startsWith("--------") }
        assertTrue(lines.indexOfLast { it.startsWith("  swift-frontend") } < between)
        assertTrue(lines.indexOfFirst { it.startsWith("  ScreensharingAgent") } > between)
    }
}
