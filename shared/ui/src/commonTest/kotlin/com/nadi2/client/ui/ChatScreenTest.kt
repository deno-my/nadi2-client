package com.nadi2.client.ui

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_failure_stopped_text
import com.nadi2.client.ui.resources.chat_failure_stopped_title
import com.nadi2.client.ui.resources.chat_failure_unfinished_title
import com.nadi2.client.ui.resources.chat_failure_unreachable_text
import com.nadi2.client.ui.resources.chat_failure_unreachable_title
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ChatScreenTest {
    private val zone = TimeZone.UTC
    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private val malay = ChatTimeLabels(
        today = "Hari ini",
        yesterday = "Semalam",
        weekdays = listOf("Isnin", "Selasa", "Rabu", "Khamis", "Jumaat", "Sabtu", "Ahad"),
        months = listOf("Jan", "Feb", "Mac", "Apr", "Mei", "Jun", "Jul", "Ogo", "Sep", "Okt", "Nov", "Dis"),
    )

    private fun msg(id: String, role: MessageRole, at: String, botId: String? = null) =
        ChatMessage(id, id.filter(Char::isDigit).toLong(), role, listOf(MessagePart.Text(id)), Instant.parse(at), botId = botId)

    @Test
    fun separatesDaysAndLongGaps() {
        val items = chatItems(
            listOf(
                msg("m1", MessageRole.USER, "2026-12-09T18:20:00Z"),
                msg("m2", MessageRole.BOT, "2026-12-09T18:21:00Z", "b1"),
                msg("m3", MessageRole.USER, "2026-12-10T09:02:00Z"),
                msg("m4", MessageRole.BOT, "2026-12-10T09:30:00Z", "b1"),
                msg("m5", MessageRole.USER, "2026-12-10T10:45:00Z"),
            ),
            now, zone, group = false,
        )
        assertEquals(
            listOf("Yesterday 18:20", "m1", "m2", "Today 09:02", "m3", "m4", "Today 10:45", "m5"),
            items.map { if (it is ChatItem.Separator) it.text else (it as ChatItem.Message).message.id },
        )
        assertEquals(false, items.filterIsInstance<ChatItem.Message>().any { it.showAuthor })
    }

    @Test
    fun groupChatsNameEachBotAtTheStartOfItsRun() {
        val items = chatItems(
            listOf(
                msg("m1", MessageRole.USER, "2026-12-10T09:00:00Z"),
                msg("m2", MessageRole.BOT, "2026-12-10T09:01:00Z", "writer"),
                msg("m3", MessageRole.BOT, "2026-12-10T09:01:30Z", "writer"),
                msg("m4", MessageRole.BOT, "2026-12-10T09:02:00Z", "travel"),
            ),
            now, zone, group = true,
        ).filterIsInstance<ChatItem.Message>()
        assertEquals(listOf(false, true, false, true), items.map { it.showAuthor })
    }

    @Test
    fun dateLinesNameTheDay() {
        assertEquals("Today 09:41", formatDateSeparator(Instant.parse("2026-12-10T09:41:00Z"), now, zone))
        assertEquals("Monday 09:41", formatDateSeparator(Instant.parse("2026-12-07T09:41:00Z"), now, zone))
        assertEquals("30 Nov 18:05", formatDateSeparator(Instant.parse("2026-11-30T18:05:00Z"), now, zone))
        assertEquals("30 Dec 2025 07:00", formatDateSeparator(Instant.parse("2025-12-30T07:00:00Z"), now, zone))
    }

    @Test
    fun dateLinesTakeTheLanguagesWords() {
        assertEquals("Hari ini 09:41", formatDateSeparator(Instant.parse("2026-12-10T09:41:00Z"), now, zone, malay))
        assertEquals("Semalam 18:20", formatDateSeparator(Instant.parse("2026-12-09T18:20:00Z"), now, zone, malay))
        assertEquals("Isnin 09:41", formatDateSeparator(Instant.parse("2026-12-07T09:41:00Z"), now, zone, malay))
        assertEquals("30 Dis 2025 07:00", formatDateSeparator(Instant.parse("2025-12-30T07:00:00Z"), now, zone, malay))
        val items = chatItems(listOf(msg("m1", MessageRole.USER, "2026-12-10T09:02:00Z")), now, zone, group = false, labels = malay)
        assertEquals("Hari ini 09:02", (items.first() as ChatItem.Separator).text)
    }

    @Test
    fun attachmentsSayWhatTheyAre() {
        assertEquals("PNG image", describe("image/png", null, image = true))
        assertEquals("PDF, 20 KB", describe("application/pdf", 20_480, image = false))
        assertEquals("Text, 820 B", describe("text/plain", 820, image = false))
        assertEquals("DOCX, 1.4 MB", describe("application/vnd.openxmlformats-officedocument.wordprocessingml.docx", 1_468_006, image = false))
        assertEquals("File", describe("", null, image = false))
        assertEquals("2 MB", formatSize(2 * 1024 * 1024))
    }

    @Test
    fun attachmentsTakeTheLanguagesWords() {
        val malay = AttachmentLabels(image = "Imej", typedImage = "Imej %1\$s", file = "Fail", text = "Teks")
        assertEquals("Imej PNG", describe("image/png", null, image = true, malay))
        assertEquals("Imej", describe("image/", null, image = true, malay))
        assertEquals("Teks, 820 B", describe("text/plain", 820, image = false, malay))
        assertEquals("Fail", describe("", null, image = false, malay))
    }

    @Test
    fun errorCardsSayWhatWentWrong() {
        assertEquals(
            FailureCopy(Res.string.chat_failure_unreachable_title, Res.string.chat_failure_unreachable_text),
            failureCopy("Connection error."),
        )
        assertEquals(
            FailureCopy(Res.string.chat_failure_stopped_title, Res.string.chat_failure_stopped_text),
            failureCopy("Run cancelled."),
        )
        // Anything else keeps the server's own text, so the card has no line of ours.
        assertEquals(FailureCopy(Res.string.chat_failure_unfinished_title, null), failureCopy("Out of credit."))
    }
}
