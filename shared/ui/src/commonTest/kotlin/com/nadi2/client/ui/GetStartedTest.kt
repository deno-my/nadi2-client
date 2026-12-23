package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.onboarding.Checklist
import com.nadi2.client.data.onboarding.FirstStep
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class GetStartedTest {
    private val steps = listOf(Checklist.Item("first_message", completed = true), Checklist.Item("a_later_step"), Checklist.Item("second_bot"))
    private var answer = Checklist(eligible = true, steps)
    private val preferences = InMemoryLocalPreferences()

    private fun started(account: String = "u1") = GetStarted(preferences, account) { Nadi2Result.Success(answer) }

    @Test
    fun showsTheStepsItKnowsWhileTheAccountIsNew() = runTest {
        val started = started()
        started.refresh()
        assertEquals(listOf(FirstStep.MESSAGE to true, FirstStep.SECOND_BOT to false), started.state.value.steps)
        answer = Checklist(eligible = false, steps)
        started.refresh()
        assertEquals(emptyList(), started.state.value.steps)
    }

    @Test
    fun staysPutAwayForItsOwnAccountOnly() = runTest {
        started().run {
            fold()
            dismiss()
        }
        val again = started().apply { refresh() }
        assertEquals(emptyList(), again.state.value.steps)
        assertEquals(true, again.state.value.folded)
        val other = started("u2").apply { refresh() }
        assertEquals(2, other.state.value.steps.size)
        assertEquals(false, other.state.value.folded)
    }
}
