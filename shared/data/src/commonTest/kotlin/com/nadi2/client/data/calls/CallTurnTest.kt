package com.nadi2.client.data.calls

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.thread.ThreadState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CallTurnTest {
    private val question = MessagePart.Ask("Ship it?")
    private val approval = MessagePart.Ask("Send the email?", approval = true)
    private val secret = MessagePart.Secret(SecretKind.CODE, "Code?")

    private fun said(id: String, run: String, vararg parts: MessagePart) = ChatMessage(id = id, seq = 1, role = MessageRole.BOT, parts = parts.toList(), createdAt = null, runId = run)

    private fun waiting(vararg parts: MessagePart, runs: List<LiveRun> = listOf(LiveRun("run-1", waiting = true))) =
        ThreadState(loading = false, messages = listOf(said("older", "run-1", question.copy(answered = true)), said("ask", "run-1", *parts)), runs = runs)

    @Test
    fun aQuestionIsAnsweredWithWhatIsSaid() {
        assertEquals(CallTurn.Answer("run-1", "ask"), waiting(question).callTurn())
    }

    @Test
    fun aPermissionAndACodeGoToTheScreen() {
        assertEquals(CallTurn.ApproveOnScreen, waiting(approval).callTurn())
        assertEquals(CallTurn.EnterCode, waiting(secret).callTurn())
        assertTrue(waiting(secret).asksForCode)
        assertFalse(waiting(question).asksForCode)
        assertFalse(waiting(secret.copy(answered = true)).asksForCode)
    }

    @Test
    fun aBotAtWorkGetsAnAdditionAndOthersANewMessage() {
        assertEquals(CallTurn.Addition, waiting(question, runs = listOf(LiveRun("run-1"))).callTurn())
        assertEquals(CallTurn.Send, waiting(question, runs = emptyList()).callTurn())
        assertEquals(CallTurn.Send, waiting(question.copy(answered = true)).callTurn())
        assertEquals(CallTurn.Send, ThreadState().callTurn())
    }

    @Test
    fun aCodeForAnyReplyShutsTheMicrophoneAndAQuestionOfAnotherIsNotAnswered() {
        val runs = listOf(LiveRun("run-1"), LiveRun("run-2", waiting = true))
        val code = ThreadState(messages = listOf(said("code", "run-2", secret)), runs = runs)
        assertTrue(code.asksForCode)
        assertEquals(CallTurn.EnterCode, code.callTurn())
        val asked = ThreadState(messages = listOf(said("q", "run-2", question)), runs = runs)
        assertFalse(asked.asksForCode)
        assertEquals(CallTurn.Addition, asked.callTurn())
        // One the call itself asked for was read aloud, and is answered.
        assertEquals(CallTurn.Answer("run-2", "q"), asked.callTurn(own = setOf("run-2")))
    }

    @Test
    fun aQuestionToSomebodyElseIsNotAnswered() {
        val state = waiting(question, runs = listOf(LiveRun("run-1", waiting = true, userId = "other"))).copy(userId = "me")
        assertEquals(CallTurn.Send, state.callTurn())
    }

    @Test
    fun aQuestionLeftByAnotherReplyIsNotAnswered() {
        val state = ThreadState(messages = listOf(said("ask", "run-0", question)), runs = listOf(LiveRun("run-1", waiting = true)))
        assertEquals(CallTurn.Send, state.callTurn())
    }

    @Test
    fun ofSeveralAsksInOneMessageTheFirstCounts() {
        assertEquals(CallTurn.ApproveOnScreen, waiting(approval, question.copy(held = true)).callTurn())
    }

    @Test
    fun theCardACallWaitsForIsTheOneItsNoteSpeaksOf() {
        assertEquals("ask", waiting(approval).callCard(CallNote.ApproveOnScreen)?.id)
        assertEquals("ask", waiting(secret).callCard(CallNote.EnterCode)?.id)
        assertNull(waiting(approval).callCard(CallNote.EnterCode))
        assertNull(waiting(approval).callCard(null))
        // A question is spoken, and an answered card has nothing left to press.
        assertNull(waiting(question).callCard(CallNote.ApproveOnScreen))
        assertNull(waiting(approval.copy(answered = true)).callCard(CallNote.ApproveOnScreen))
        val others = waiting(secret, runs = listOf(LiveRun("run-1", waiting = true, userId = "other"))).copy(userId = "me")
        assertNull(others.callCard(CallNote.EnterCode))
    }
}
