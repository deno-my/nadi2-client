package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.UiControl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class PilotStepsTest {
    private fun named(vararg names: String) = names.map { UiControl(it, "AXButton", it, "", ControlBounds(0, 0, 10, 10), editable = false, focused = false) }

    private fun steps(covered: () -> Unit = {}) = PilotSteps(covered) { listOf(0.0, 0.0) }

    @Test
    fun `a menu that shows late is waited for, and the reads are counted`() = runTest {
        var asked = 0
        val reading = readUntil(2.seconds, clock = testTimeSource, read = {
            when (++asked) {
                1 -> named("Colour")
                2 -> throw ComputerUseException.Failed("busy")
                else -> named("Colour", "Green")
            }
        }) { all -> all.any { it.name == "Green" } }
        assertTrue(reading.asWanted)
        assertEquals("3 reads in 100 ms, 1 of them failed", reading.toString())
    }

    @Test
    fun `waiting ends at the limit with the last controls read`() = runTest {
        val reading = readUntil(2.seconds, clock = testTimeSource, read = { named("Colour") }) { false }
        assertFalse(reading.asWanted)
        assertEquals(listOf("Colour"), reading.controls.map { it.name })
        assertTrue(reading.time <= 2.seconds, "took ${reading.time}")
    }

    @Test
    fun `a driver that is gone is not asked again`() = runTest {
        var asked = 0
        assertFailsWith<ComputerUseException.NotRunning> {
            readUntil(2.seconds, clock = testTimeSource, read = {
                asked++
                throw ComputerUseException.NotRunning("gone")
            }) { true }
        }
        assertEquals(1, asked)
    }

    @Test
    fun `a missing control fails its step only`() = runTest {
        val steps = steps()
        steps.step(PilotTask.Pick) { throw StepFailed("no control called Green") }
        steps.part("Measure") { throw StepFailed("no control called Name") }
        steps.step(PilotTask.Scroll) { true }
        val report = steps.report()
        assertFalse(steps.allOk)
        assertTrue("- FAILED Pick from a menu: no control called Green" in report, report)
        assertTrue("- FAILED Measure: no control called Name" in report, report)
        assertTrue("| Scroll to a hidden item and press it | 1/1 |" in report, report)
    }

    @Test
    fun `another app in front still ends the run`() = runTest {
        var ours = true
        val steps = steps { check(ours) { "another app came to the front" } }
        assertFailsWith<IllegalStateException> {
            steps.step(PilotTask.Pick) {
                ours = false
                throw StepFailed("no control called Green")
            }
        }
        assertFailsWith<IllegalStateException> { steps.part("Measure") { throw StepFailed("no control called Name") } }
    }

    @Test
    fun `every planned step is in the report, run or not`() = runTest {
        val steps = steps()
        repeat(2) { steps.step(PilotTask.PressByName) { true } }
        val report = steps.report()
        assertTrue("| Press a button (by name) | 2/2, 3 NOT RUN |" in report, report)
        for (task in PilotTask.entries - PilotTask.PressByName) assertTrue("| ${task.title} | NOT RUN |" in report, report)
        assertFalse(steps.allOk)
    }

    @Test
    fun `a run is good only when everything planned ran and worked`() = runTest {
        val steps = steps()
        for (task in PilotTask.entries) repeat(task.times) { assertTrue(steps.step(task) { true }) }
        assertTrue(steps.allOk)
        assertFalse("NOT RUN" in steps.report())
        assertFalse(steps.step(PilotTask.Fill) { false })
        assertFalse(steps.allOk)
    }

    @Test
    fun `the step during which the run ended is not called not run`() = runTest {
        var ours = true
        val steps = steps { check(ours) { "another app came to the front" } }
        assertFailsWith<IllegalStateException> {
            steps.step(PilotTask.DialogByName) {
                ours = false
                true
            }
        }
        val report = steps.report()
        assertTrue("| Press a button in a dialog (by name) | 0/1 |" in report, report)
        assertTrue("- FAILED Press a button in a dialog (by name): the run ended during it" in report, report)
    }
}
