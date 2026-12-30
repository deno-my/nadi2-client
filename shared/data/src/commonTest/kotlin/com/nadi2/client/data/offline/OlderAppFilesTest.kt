package com.nadi2.client.data.offline

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.meetings.MeetingRecord
import kotlin.test.Test
import kotlin.test.assertEquals

/** What an app that still marked the bots drawn as the logo's tile left on the device. */
class OlderAppFilesTest {
    @Test
    fun aKeptChatWithTheMarkOpens() {
        val card = Nadi2Json.decodeFromString(
            ChatCard.serializer(),
            """{"cursor":7,"look":{"members":[{"botId":"b1","name":"Guide","color":"#2A92FE","logo":true},{"botId":"b2","name":"Otto","color":"#5E5CE6::shape_5"}]}}""",
        )
        assertEquals(7, card.cursor)
        assertEquals(listOf(KeptLook.Member("b1", "Guide", "#2A92FE"), KeptLook.Member("b2", "Otto", "#5E5CE6::shape_5")), card.look.members)
    }

    @Test
    fun aKeptMeetingWithTheMarkOpens() {
        val record = Nadi2Json.decodeFromString(
            MeetingRecord.serializer(),
            """{"id":"m1","chat":{"botId":"b1","botName":"Guide","botColor":"#2A92FE","botLogo":true,"spaceId":"home"},"startedAt":1000,"ended":true}""",
        )
        assertEquals("Guide", record.chat.botName)
        assertEquals("#2A92FE", record.chat.botColor)
        assertEquals("home", record.chat.spaceId)
    }
}
