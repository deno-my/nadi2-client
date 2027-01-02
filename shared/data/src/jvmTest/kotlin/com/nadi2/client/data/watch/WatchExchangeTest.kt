package com.nadi2.client.data.watch

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The same samples are read by the Watch's tests, in apps/ios/WatchTests. Those named `old-` were written by the Watch app before this one. */
class WatchExchangeTest {
    private val scope = "0E3A54B1-63A7-4B6E-9C0E-6D9F8B1C2A11"
    private val nonce = "5B2B7C7E-8B8C-4B77-8F5B-0D6B8A2E9F42"
    private val writer = WatchChat(WatchChatKind.BOT, "b1", "Writer", "s1")
    private val event = WatchPrompt(
        WatchPromptKind.APPROVAL, "Add this event?", "Dinner with Aina\nFriday, 7:00 PM",
        listOf(WatchOption("allow", "Allow"), WatchOption("deny", "Deny")), "e1",
    )

    private fun sample(name: String) = javaClass.getResource("/watch/$name.json")!!.readText().trim()

    private fun request(name: String) = WatchJson.decodeFromString(WatchRequest.serializer(), sample(name))

    @Test
    fun whatTheWatchAppBeforeThisOneAsksIsRead() {
        assertEquals(writer, request("old-request-chats").chat)
        assertNull(request("old-request-chats").version)
        assertEquals(WatchChatKind.GROUP, request("old-request-thread").chat?.kind)
        request("old-request-send").let { assertEquals(listOf(WatchAction.SEND, scope, nonce, "Make it a little warmer, please."), listOf(it.action, it.scope, it.nonce, it.text)) }
        request("old-request-answer").let { assertEquals(listOf("m5", event, "allow"), listOf(it.messageId, it.prompt, it.text)) }
        request("old-request-transcribe").let {
            assertContentEquals(byteArrayOf(0, 1, 2, -6, -5), it.audio)
            assertEquals(listOf(0, 1), listOf(it.part, it.parts))
        }
        assertEquals(listOf("b1", "ab12", null), request("old-request-picture").let { listOf(it.bot, it.pictureKey, it.pictureUse) })
        assertEquals(WatchAction.CALL_ACCESS, request("old-request-call").action)
    }

    @Test
    fun whatTheWatchAsksIsRead() {
        request("request-chats").let { assertEquals(listOf(WATCH_VERSION, "s2", listOf("ab12")), listOf(it.version, it.space, it.known)) }
        request("request-send").let { assertEquals(listOf(writer, nonce), listOf(it.chat, it.nonce)) }
        assertEquals("moving", request("request-picture").pictureUse)
    }

    /** The Watch's tests read these samples with its own types and with those of the app before it. */
    @Test
    fun answersAreWrittenAsTheWatchReadsThem() {
        fun said(reply: WatchReply) = WatchJson.encodeToString(WatchReply.serializer(), reply)
        assertEquals(
            sample("reply-chats"),
            said(
                WatchReply(
                    scope = scope.lowercase(),
                    chats = listOf(
                        WatchChatRow(writer, "Note is ready", "2027-01-01T02:12:00Z", "#8A694A", byteArrayOf(0, 1, 2, -6, -5), "Work", WatchDoing.QUIET, true, "ab12", "#8A694A", "#FFFFFF"),
                        WatchChatRow(WatchChat(WatchChatKind.GROUP, "g1", "Trip", "s1"), "", "2027-01-01T01:58:00Z", space = "Work", doing = WatchDoing.NEEDS_YOU, bubble = "#5C5C5C", bubbleText = "#FFFFFF"),
                    ),
                    bots = listOf(WatchBot("b1", "Writer", "#8A694A", "Work", "s1", "ab12")),
                    liveSpace = "",
                    space = "s1",
                    spaces = listOf(WatchSpace("s1", "Work"), WatchSpace("s2", "Personal", 2, personal = true)),
                ),
            ),
        )
        assertEquals(
            sample("reply-thread"),
            said(
                WatchReply(
                    messages = listOf(
                        WatchMessage("m1", true, text = "Write a thank you note.", seq = 1),
                        WatchMessage("m2", false, text = "Thank you all for a **great** week.", bot = "Writer", seq = 2),
                        WatchMessage("m3", false, "Aina", "Nice", seq = 3),
                        WatchMessage("m4", false, text = "", prompt = event, seq = 4),
                        WatchMessage("m5", false, text = "", prompt = WatchPrompt(WatchPromptKind.PHONE, "", options = emptyList()), seq = 5),
                        WatchMessage("m6", false, text = "", prompt = WatchPrompt(WatchPromptKind.PHONE, "Allow Notes add?", options = emptyList()), seq = 6),
                        WatchMessage("m7", false, text = "", prompt = WatchPrompt(WatchPromptKind.PHONE, "", options = emptyList(), secret = true), seq = 7),
                    ),
                    botWorking = true,
                ),
            ),
        )
        assertEquals(sample("reply-no-plan"), said(WatchReply(error = WatchFailure.CHOOSE_PLAN)))
    }
}
