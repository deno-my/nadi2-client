package com.nadi2.client.ui.pointask

import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PressReportTest {
    private val start = LocalTime.of(12, 0)
    private val asked = start.plusSeconds(60)
    private val names = listOf(
        "Accessibility press, which answered 0", "click", "click that hides who made it", "click later in the session, hidden",
        "click to the process", "click to the process, hidden", "Space on a selected Allow", "Space on a selected Allow, hidden",
    )

    private fun at(way: Int) = start.plusSeconds(10L + 3 * way)
    private fun log(count: Int = 8, names: List<String> = this.names) =
        names.take(count).mapIndexed { i, name -> "${at(i + 1)}.000 tried: $name" }.joinToString("\n") + if (count == 8) "\nDone: all 8 ways were tried." else ""

    private fun way(number: Int, through: Boolean = false) =
        Arrival(at(number).minusNanos(100_000_000), if (number > 6) "key" else "mouse up", 77, "swift-frontend", through)

    private val programs = (2..8).map { way(it) }
    private fun mine(source: Long, maker: String, through: Boolean) = Arrival(asked.plusSeconds(5), "mouse up", source, maker, through)
    private val remote = mine(5508, "screensharingd", false)
    private val local = mine(0, "no process", true)
    private val pressed = asked.plusSeconds(5).plusNanos(50_000_000)

    private fun report(tried: String = log(), arrivals: List<Arrival> = programs + local, allowed: List<LocalTime> = listOf(pressed)) = PressReport(tried, arrivals, allowed, asked)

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
    fun aClickDroppedAsItCameFromScreenSharingIsSaidToBe() {
        val report = report(arrivals = programs + remote, allowed = emptyList())
        assertFalse(report.passed)
        assertEquals(
            "NOT A PASS: the programs' presses arrived and were all dropped. Your click arrived but was dropped, because it came from Screen Sharing (screensharingd, process 5508).",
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
        gap(report(tried = log(7)), "press.swift finished 7 of 8 ways")
        for (hidden in listOf(3, 4, 6, 8)) gap(report(arrivals = programs - way(hidden) + local), "way $hidden was not seen to arrive")
        gap(report(tried = log(names = listOf("Accessibility press, which answered -25204") + names.drop(1))), "way 1 was not seen to arrive")
        gap(report(tried = log(names = names.dropLast(1) + "Space on Allow, which could NOT be selected, so this says nothing, hidden")), "way 8 could not select Allow")
        gap(report(arrivals = programs + local.copy(at = start.plusSeconds(50))), "hands should be off")
        // A click of the person's at that moment does not stand in for the program's.
        gap(report(arrivals = programs - way(3) + remote.copy(at = at(3)) + local), "way 3 was not seen to arrive")
    }

    @Test
    fun theTableHasALineBetweenProgramsAndThePerson() {
        val lines = report(arrivals = programs + remote, allowed = emptyList()).lines
        val between = lines.indexOfFirst { it.startsWith("--------") }
        assertTrue(lines.indexOfLast { it.startsWith("  swift-frontend") } < between)
        assertTrue(lines.indexOfFirst { it.startsWith("  screensharingd") } > between)
    }
}
