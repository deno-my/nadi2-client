package com.nadi2.client.data.notify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PushNewsTest {
    @Test
    fun readsWhatTheServerSends() {
        val sent = mapOf(
            "aps" to mapOf("alert" to mapOf("title" to "Writer", "body" to "Done.")),
            "body" to mapOf("kind" to "completion", "botId" to " b1 ", "threadId" to "t1", "spaceId" to "s1", "messageId" to "m1", "deliveryId" to "d1"),
        )
        assertEquals(PushNews(ChatAlert(ChatAlert.Kind.REPLY, "Writer", "Done.", "b1", null, "s1", "t1"), "m1"), PushNews.of(sent, "Writer", "Done."))
    }

    @Test
    fun readsWhatTheAppPostedItself() {
        val alert = ChatAlert(ChatAlert.Kind.TAKEOVER, "Ops", "Your turn.", "b1", "g1", "s1", "t1")
        assertEquals(alert, PushNews.of(PushNews.fields(alert), "Ops", "Your turn.")?.alert)
    }

    @Test
    fun aGroupNeedsNoBot() = assertEquals("g1", PushNews.of(mapOf("body" to mapOf("groupId" to "g1")))?.alert?.groupId)

    @Test
    fun namesNoChat() {
        assertNull(PushNews.of(emptyMap<Any?, Any?>()))
        assertNull(PushNews.of(mapOf("body" to mapOf("botId" to "  "))))
        assertNull(PushNews.of(mapOf("body" to mapOf("botId" to 7, "groupId" to listOf("g")))))
        assertNull(PushNews.of(mapOf("body" to "text")))
    }

    @Test
    fun aKindItDoesNotKnowIsSeen() = assertEquals(true, PushNews.of(mapOf("botId" to "b1", "kind" to "new"))?.alert?.needsAttention)
}
