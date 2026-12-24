package com.nadi2.client.ui.speech

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ThreadState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NewRepliesTest {
    private fun reply(id: String, text: String = "Hi", role: MessageRole = MessageRole.BOT) = ChatMessage(id, 1, role, listOf(MessagePart.Text(text)), null)

    @Test
    fun onlyAReplyThatComesWhileTheChatIsOpenIsReadByItself() {
        val replies = NewReplies()
        val old = reply("m1")
        assertNull(replies.next(ThreadState(), true))
        assertNull(replies.next(ThreadState(listOf(old), loading = false), true))
        val new = listOf(old, reply("m2", role = MessageRole.USER), reply("m3"))
        assertNull(replies.next(ThreadState(new, loading = false, runs = listOf(LiveRun("r1"))), true))
        assertNull(replies.next(ThreadState(new, loading = false), false))
        assertEquals("m3", replies.next(ThreadState(new, loading = false), true)?.id)
        assertNull(replies.next(ThreadState(new, loading = false), true))
    }

    @Test
    fun theSpeedIsKept() {
        val kept = InMemoryLocalPreferences()
        val speed = SpeechSpeed(kept)
        assertEquals("1x", speed.label)
        speed.next()
        assertEquals("1.25x", SpeechSpeed(kept).label)
        repeat(3) { speed.next() }
        assertEquals(1f, SpeechSpeed(kept).value)
    }
}
