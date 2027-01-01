package com.nadi2.client.data.chats

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSearchTest {
    private val asked = mutableListOf<String>()
    private val broken = mutableSetOf<String>()
    private var elsewhereReads = 0

    private fun chat(id: String, name: String, space: String, preview: String = "") =
        ChatRow(id, ChatRow.Kind.BOT, name, preview, null, "#2A92FE", emptyList(), pinned = false, unread = false, spaceId = space)

    private val home = ChatSpace("home", "Personal", isCurrent = true, rows = listOf(chat("nadi", "Nadi", "home"), chat("writer", "Writer", "home", preview = "The invoice is sent")))
    private val work = ChatSpace("work", "Work", isCurrent = false, rows = listOf(chat("books", "Invoices", "work")), organization = SpaceOrganization("o2", "Acme"))

    private fun TestScope.search(others: List<ChatSpace> = emptyList(), paused: Set<String> = emptySet()): ChatSearch {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val space = request.headers["x-nadi2-space-id"].orEmpty()
                asked += "$space ${request.url.parameters["q"]}"
                val hits = """{"hits":[{"kind":"conversation","botId":"books","botName":"Invoices","title":"Invoices","snippet":""},
                    {"kind":"message","botId":"nadi","botName":"Nadi","title":"Nadi","snippet":"the **invoice** of $space","messageId":"m1","seq":4},
                    {"kind":"message","botId":"nadi","botName":"Nadi","title":"Nadi","snippet":"again","messageId":"m1","seq":4},
                    {"kind":"message","botId":"nadi","botName":"Nadi","groupId":"g1","groupName":"Team","title":"Team","snippet":"an invoice","messageId":"m2","seq":2},
                    {"kind":"conversation","groupId":"g1","groupName":"Team","title":"Team","snippet":""}]}"""
                respond(if (space in broken) """{"message":"Boom"}""" else hits, if (space in broken) HttpStatusCode.InternalServerError else HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        return ChatSearch({ space -> AppApiTransport(Nadi2Config("https://example.test"), { "t" }, spaceId = { space }, engine = engine) }, { elsewhereReads++; Nadi2Result.Success(others) }, backgroundScope) { paused }
    }

    private fun TestScope.pause() {
        advanceTimeBy(300)
        runCurrent()
    }

    @Test
    fun everySpaceIsAskedOnceThePersonHasPausedTyping() = runTest {
        val search = search(others = listOf(work))
        search.search("inv", listOf(home))
        advanceTimeBy(100)
        search.search(" invoice ", listOf(home))
        assertTrue(search.state.value.loading)
        pause()
        assertEquals(setOf("home invoice", "work invoice"), asked.toSet())
        assertEquals(2, asked.size)
        val state = search.state.value
        assertEquals(false, state.loading)
        assertEquals(setOf("home", "work"), state.hits.keys)
        // The same message once, and what is in a group with it.
        assertEquals(listOf(null to null, null to "m1", "g1" to "m2", "g1" to null), state.hits.getValue("home").map { it.groupId to it.messageId })
        search.search("invoices", listOf(home))
        pause()
        assertEquals(1, elsewhereReads)
        search.search("", listOf(home))
        assertEquals(SearchState(), search.state.value)
    }

    @Test
    fun aSpaceThatFailsLeavesWhatTheOthersFound() = runTest {
        broken += "work"
        val search = search(others = listOf(work))
        search.search("invoice", listOf(home))
        pause()
        assertNotNull(search.state.value.error)
        assertEquals(setOf("home"), search.state.value.hits.keys)
        broken.clear()
        search.retry(listOf(home))
        pause()
        assertNull(search.state.value.error)
        assertEquals(setOf("home", "work"), search.state.value.hits.keys)
    }

    @Test
    fun aPausedSpaceIsNotAsked() = runTest {
        broken += "work"
        val search = search(paused = setOf("work"))
        search.search("invoice", listOf(home, work))
        pause()
        assertEquals(listOf("home invoice"), asked)
        assertNull(search.state.value.error)
    }

    @Test
    fun aLongQueryIsCutWhereTheServerTakesIt() = runTest {
        val search = search()
        search.search("a".repeat(199) + "\uD83D\uDE00", listOf(home))
        pause()
        assertEquals("home " + "a".repeat(199), asked.single())
    }

    @Test
    fun whatWasFoundIsBySpaceWithItsChatsFirst() {
        val message = SearchHit(SearchHit.MESSAGE, "Nadi", "x", botId = "nadi", messageId = "m1")
        val listed = SearchHit(SearchHit.CHAT, "Invoices", botId = "books")
        val state = SearchState("invoice", hits = mapOf("home" to listOf(message), "work" to listOf(listed)), elsewhere = listOf(work))
        val found = foundIn(listOf(home), state, " invoice ", SpaceOrganization("o1", "Aina"))
        assertEquals(listOf("Aina / Personal", "Acme / Work"), found.map { it.label })
        assertEquals(listOf(listOf("writer"), listOf("books")), found.map { each -> each.chats.map { it.id } })
        // A chat the list found by name is not found twice.
        assertEquals(listOf(listOf(message), emptyList()), found.map { it.hits })
        // With one space there is no name to show, and answers to other words wait.
        val alone = foundIn(listOf(home), state.copy(elsewhere = emptyList()), "nad", null).single()
        assertNull(alone.label)
        assertEquals(emptyList(), alone.hits)
        assertEquals(emptyList(), foundIn(listOf(home), state, " ", null))
    }

    @Test
    fun aGroupIsFoundByItsNameAndOnce() {
        val group = chat("team", "Invoice team", "home").copy(kind = ChatRow.Kind.GROUP)
        val hits = listOf(
            SearchHit(SearchHit.CHAT, "Invoice team", groupId = "team", groupName = "Invoice team"),
            SearchHit(SearchHit.CHAT, "Invoices", groupId = "new", groupName = "Invoices"),
            // A bot with the same id is another chat.
            SearchHit(SearchHit.CHAT, "Invoice bot", botId = "team", botName = "Invoice bot"),
        )
        val found = foundIn(listOf(home.copy(rows = home.rows + group)), SearchState("invoice", hits = mapOf("home" to hits)), "invoice", null).single()
        assertEquals(listOf("writer", "team"), found.chats.map { it.id })
        assertEquals(hits.drop(1), found.hits)
    }

    @Test
    fun hitsThatDifferOnlyByTheirGroupAreTwo() {
        val one = SearchHit(SearchHit.MESSAGE, "Team", "an invoice", groupId = "g1", groupName = "Team", messageId = "m1")
        assertEquals(2, listOf(one, one.copy(groupId = "g2"), one).distinctBy { it.key }.size)
    }

    @Test
    fun whatIsFoundInAGroupOpensTheGroup() {
        val message = SearchHit(SearchHit.MESSAGE, "Team", "an invoice", groupId = "g1", groupName = "Team", messageId = "m1")
        assertEquals(SearchTarget("home", "", messageId = "m1", groupId = "g1"), SearchTarget.of(message, "home"))
        assertEquals(SearchTarget("home", "", groupId = "g1"), SearchTarget.of(message.copy(kind = SearchHit.CHAT), "home"))
        assertEquals(SearchTarget("home", "", groupId = "team"), SearchTarget.of(chat("team", "Team", "home").copy(kind = ChatRow.Kind.GROUP), "home"))
        assertEquals("an invoice", message.preview)
        assertEquals("Team: application/pdf", message.copy(kind = SearchHit.FILE, title = "fares.pdf", snippet = "application/pdf").preview)
    }

    @Test
    fun aSnippetIsOnePlainLine() {
        assertEquals("Plan and link, done", plainSnippet("## **Plan** and [link](https://example.com/a), `done`"))
        assertEquals("Made Q3 [draft] and more", plainSnippet("Made [Q3 \\[draft\\]](page:p1) and **more**"))
        assertEquals("one two 2 * 3 * 4 snake_case_name", plainSnippet("- one\n- *two*\n2 * 3 * 4 snake_case_name"))
        assertEquals("a picture here", plainSnippet("a picture ![](data:image/png;base64,AAAA) here"))
        assertEquals("…cut", plainSnippet("…cut ![x](data:image/png;base64,AAAA"))
        assertEquals("Item, Price A, 3", plainSnippet("| Item | Price |\n| --- | --- |\n| A | 3 |"))
        assertEquals("Nadi: hello", SearchHit(SearchHit.MESSAGE, "A title", "hello", botId = "b", botName = "Nadi").preview)
        assertEquals("hello", SearchHit(SearchHit.MESSAGE, "Nadi", "hello", botId = "b", botName = "Nadi").preview)
    }
}
