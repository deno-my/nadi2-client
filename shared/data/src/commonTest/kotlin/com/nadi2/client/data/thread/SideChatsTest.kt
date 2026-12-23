package com.nadi2.client.data.thread

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SideChatsTest {
    @Test
    fun btwAsksItsQuestion() {
        assertEquals("is it far?", sideChatQuestion("/btw is it far?"))
        assertEquals("two\nlines", sideChatQuestion(" /BTW\ntwo\nlines "))
        assertEquals("", sideChatQuestion("/btw"))
        assertNull(sideChatQuestion("/btwx"))
        assertNull(sideChatQuestion("by the way /btw"))
        assertNull(sideChatQuestion("/compact"))
    }

    @Test
    fun itStartsAtTheNewestMessageTheServerHas() {
        fun message(id: String, delivery: Delivery = Delivery.SENT) = ChatMessage(id, 1, MessageRole.USER, emptyList(), null, delivery = delivery)
        assertNull(ThreadState().sideChatStart())
        assertEquals("m2", ThreadState(listOf(message("m1"), message("m2"), message("local-1", Delivery.SENDING))).sideChatStart())
    }
}
