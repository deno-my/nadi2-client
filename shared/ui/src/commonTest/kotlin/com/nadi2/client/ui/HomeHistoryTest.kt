package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeHistoryTest {
    private fun chat(id: String) = HomePlace(Destination.CHATS, ChatRow.Kind.BOT to id)
    private val any: (HomePlace) -> Boolean = { true }

    @Test
    fun backAndForwardStepThroughWhatWasShown() {
        val history = HomeHistory()
        val settings = HomePlace(Destination.SETTINGS, settings = SettingsPage.MODELS)
        listOf(chat("a"), chat("b"), settings).forEach(history::show)
        assertNull(history.go(1, any))
        assertEquals(chat("b"), history.go(-1, any))
        history.show(chat("b"))
        assertEquals(settings, history.go(1, any))
        assertEquals(chat("b"), history.go(-1, any))
        assertEquals(chat("a"), history.go(-1, any))
        assertNull(history.go(-1, any))
    }

    @Test
    fun goingSomewhereNewDropsWhatWasAhead() {
        val history = HomeHistory()
        listOf("a", "b", "c").forEach { history.show(chat(it)) }
        history.go(-1, any)
        history.show(chat("d"))
        assertNull(history.go(1, any))
        assertEquals(chat("b"), history.go(-1, any))
    }

    @Test
    fun aDeletedChatIsPassedOver() {
        val history = HomeHistory()
        listOf("a", "gone", "c").forEach { history.show(chat(it)) }
        assertEquals(chat("a"), history.go(-1) { it.chat?.second != "gone" })
    }

    @Test
    fun theNextBotGoesRound() {
        fun row(id: String) = ChatRow(id, ChatRow.Kind.BOT, id, "last words of $id", null, null, emptyList(), pinned = false, unread = false)
        val bots = listOf(row("a"), row("b"), row("c"))
        assertEquals("b", nextBot(bots, "a", 1)?.id)
        assertEquals("a", nextBot(bots, "c", 1)?.id)
        assertEquals("c", nextBot(bots, "a", -1)?.id)
        assertEquals("a", nextBot(bots, null, 1)?.id)
        assertEquals("c", nextBot(bots, "elsewhere", -1)?.id)
        assertNull(nextBot(emptyList(), "a", 1))
        assertEquals(listOf("b"), matchingBots(bots, " OF B ").map { it.id })
        assertEquals(3, matchingBots(bots, " ").size)
    }
}
