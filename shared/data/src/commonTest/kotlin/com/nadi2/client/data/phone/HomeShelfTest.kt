package com.nadi2.client.data.phone

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class HomeShelfTest {
    @Test
    fun aBotIsSaidToDoWhatMattersMost() {
        assertEquals(BotDoing.NEEDS_YOU, bot("a", working = true, waiting = true, unread = true).doing)
        assertEquals(BotDoing.WORKING, bot("a", working = true, unread = true).doing)
        assertEquals(BotDoing.UNREAD, bot("a", unread = true).doing)
        assertEquals(BotDoing.QUIET, bot("a").doing)
    }

    @Test
    fun whoNeedsThePersonComesFirstThenThePinnedThenTheBusy() {
        val group = bot("group").copy(kind = ChatRow.Kind.GROUP)
        val shelf = HomeShelf.of(chats(bot("old"), bot("new", day = 3), bot("unread", unread = true), bot("busy", working = true), bot("pinned", pinned = true), bot("asks", waiting = true), group), "ms")
        assertEquals(listOf("asks", "pinned", "busy", "unread", "new", "old"), shelf.bots.map { it.id })
        assertEquals("ms", shelf.language)
        assertEquals("Personal", shelf.bots.first().spaceName)
    }

    @Test
    fun theFileHasWhatTheWidgetsShowAndNothingElse() {
        val shelf = HomeShelf.of(chats(bot("a", waiting = true, preview = "x".repeat(500), snoozedUntil = Instant.fromEpochSeconds(1_800_000_000))), "en")
        val file = Nadi2Json.parseToJsonElement(shelf.encoded().decodeToString()).jsonObject
        assertEquals(setOf("language", "bots"), file.keys)
        val bot = file.getValue("bots").jsonArray.single().jsonObject
        assertEquals(setOf("id", "spaceId", "spaceName", "name", "line", "doing", "snoozedUntil", "updatedAt"), bot.filterValues { it.toString() != "null" }.keys)
        assertEquals("\"needsYou\"", bot["doing"].toString())
        assertEquals("1800000000", bot["snoozedUntil"].toString())
        assertEquals(122, bot["line"].toString().length)
    }

    @Test
    fun theFileHasNoSecrets() {
        val file = HomeShelf.of(chats(bot("a", preview = "The API key: zxy987wvu654"), bot("b", preview = "tr1cky-One"), bot("c", preview = "See you on Tuesday")), "en").encoded().decodeToString()
        assertFalse("zxy987wvu654" in file, file)
        assertFalse("tr1cky-One" in file, "a word alone may be the answer to a bot that asked for a password")
        assertTrue("See you on Tuesday" in file && "The API key" in file)
    }

    @Test
    fun anArrivalIsTakenOnceAndGoneAtSignOut() {
        val arrivals = Arrivals()
        val first = Arrival("a", "s", "Hello")
        arrivals.add(first)
        arrivals.add(Arrival("b", "s"))
        assertTrue(arrivals.take(first))
        assertFalse(arrivals.take(first))
        assertTrue(arrivals.seekElsewhere(first))
        assertFalse(arrivals.seekElsewhere(first))
        arrivals.clear()
        assertEquals(emptyList(), arrivals.waiting.value)
    }

    @Test
    fun unsentWordsAreKeptUntilTheirChatHasThem() {
        val preferences = InMemoryLocalPreferences()
        UnsentWords(preferences).run {
            add("s/a", "Move it to Tuesday")
            add("s/b", "Hi")
        }
        val kept = UnsentWords(preferences)
        assertEquals(listOf("s/a", "s/b"), kept.all().map { it.chat })
        kept.remove(kept.all().first().key)
        assertEquals(listOf("Hi"), kept.all().map { it.text })
        kept.clear()
        assertEquals(emptyList(), kept.all())
    }
}
