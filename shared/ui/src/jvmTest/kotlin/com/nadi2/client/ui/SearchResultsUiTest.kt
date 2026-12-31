package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSearch
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.data.chats.SpaceOrganization
import com.nadi2.client.ui.spaces.openSearch
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class SearchResultsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val found = CopyOnWriteArrayList<SearchTarget>()
    private val opened = CopyOnWriteArrayList<String>()

    @Volatile
    private var searchStatus = HttpStatusCode.OK

    @AfterTest
    fun stop() = scope.cancel()

    private val hits = """{"kind":"message","botId":"coach","botName":"Coach","title":"Coach","snippet":"your **invoice** is ready","messageId":"m1","seq":3},
        {"kind":"routine","botId":"coach","botName":"Coach","title":"Send invoices","snippet":"Each Friday","routineId":"r1"},
        {"kind":"message","groupId":"g1","groupName":"Accounts","title":"Accounts","snippet":"group **invoice**","messageId":"m2","seq":1},
        {"kind":"file","groupId":"g1","groupName":"Accounts","title":"invoice.pdf","snippet":"application/pdf","artifactId":"a1","messageId":"m3","seq":2},
        {"kind":"link","groupId":"g1","groupName":"Accounts","title":"https://example.com/invoice","snippet":"see it","url":"https://example.com/invoice","messageId":"m4","seq":3},
        {"kind":"conversation","groupId":"g1","groupName":"Accounts","title":"Accounts","snippet":""},
        {"kind":"conversation","groupId":"g2","groupName":"Invoice club","title":"Invoice club","snippet":""}"""

    private val elsewhere = ChatSpace(
        "shop", "Shop", isCurrent = false, organization = SpaceOrganization("o2", "Bakery"),
        rows = listOf(ChatRow("till", ChatRow.Kind.BOT, "Invoice keeper", "", null, "#2A92FE", emptyList(), pinned = false, unread = false, spaceId = "shop")),
    )

    private fun pane(form: Nadi2FormFactor, others: List<ChatSpace> = emptyList(), check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        fun bot(id: String, name: String) =
            """{"id":"$id","spaceId":"home","name":"$name","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}"""
        val engine = MockEngine { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when (request.url.encodedPath.removePrefix("/api/app")) {
                "/search" -> respond(if (request.headers["x-nadi2-space-id"] == "home" && request.url.parameters["q"] != "zebra") """{"hits":[$hits]}""" else """{"hits":[]}""", searchStatus, json)
                else -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,"hasContent":true,
                        "groups":[{"id":"g1","spaceId":"home","name":"Accounts","pinned":false,"sectionId":null,"unread":false,"preview":"The invoice is sent","updatedAt":"2026-12-10T01:00:00Z",
                            "members":[{"botId":"writer","name":"Invoice writer","color":"#2A92FE","avatarSet":""},{"botId":"coach","name":"Coach","color":"#2A92FE","avatarSet":""}]}],"externalConversations":[],"botSections":[],"bots":[${bot("writer", "Invoice writer")},${bot("coach", "Coach")}]}]}""",
                    HttpStatusCode.OK, json,
                )
            }
        }
        fun transport(space: String?) = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, spaceId = { space }, engine = engine)
        val store = ChatListStore({ transport(it) }, scope)
        runBlocking { store.refresh() }
        val finder = ChatSearch(::transport, { Nadi2Result.Success(others) }, scope)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                Box(Modifier.size(390.dp, 700.dp)) {
                    ChatListPane(
                        store, wide = form == Nadi2FormFactor.DESKTOP, finder = finder, organization = SpaceOrganization("o1", "Aina"),
                        onOpenChat = { opened += it.id }, onOpenFound = { found += it },
                    )
                }
            }
        }
        check()
    }

    private fun ComposeUiTest.type(text: String) = onNode(hasSetTextAction()).performTextReplacement(text)

    @Test
    fun aMessageOpensItsChatThereAndEndsTheSearch() = pane(Nadi2FormFactor.DESKTOP) {
        type("invoice")
        onNodeWithText("Invoice writer").assertExists()
        waitUntilExactlyOneExists(hasText("your invoice is ready"))
        onNode(hasText("your invoice is ready") and hasText("Message")).assertExists()
        // One space needs no name over what it has.
        onNodeWithText("Home").assertDoesNotExist()
        onNodeWithText("your invoice is ready").performClick()
        assertEquals(listOf(SearchTarget("home", "coach", messageId = "m1")), found.toList())
        waitUntil { onAllNodes(hasText("your invoice is ready")).fetchSemanticsNodes().isEmpty() }
        onNodeWithText("Coach").assertExists()
    }

    @Test
    fun aRoutineSaysWhichToOpenAndAPhoneCanShowThoseAlone() = pane(Nadi2FormFactor.TOUCH) {
        openSearch("Search")
        type("invoice")
        waitUntilExactlyOneExists(hasText("Send invoices"))
        onNodeWithText("Messages").performClick()
        onNodeWithText("Send invoices").assertDoesNotExist()
        onNodeWithText("Invoice writer").assertDoesNotExist()
        onNodeWithText("your invoice is ready", substring = true).assertExists()
        onNodeWithText("All").performClick()
        onNodeWithText("Send invoices").performClick()
        assertEquals(listOf(SearchTarget("home", "coach", routineId = "r1")), found.toList())
    }

    @Test
    fun aChatOfAnotherOrganizationIsUnderItsOwnName() = pane(Nadi2FormFactor.DESKTOP, others = listOf(elsewhere)) {
        type("invoice")
        waitUntilExactlyOneExists(hasText("Bakery / Shop"))
        onNodeWithText("Aina / Home").assertExists()
        onNodeWithText("Invoice writer").performClick()
        assertEquals(listOf("writer"), opened.toList())
        type("keeper")
        waitUntilExactlyOneExists(hasText("Invoice keeper"))
        onNodeWithText("Invoice keeper").performClick()
        assertEquals(listOf(SearchTarget("shop", "till")), found.toList())
    }

    @Test
    fun aGroupsMessageFileAndLinkOpenInTheGroup() = pane(Nadi2FormFactor.DESKTOP) {
        fun open(words: String): SearchTarget {
            type("invoice")
            waitUntilExactlyOneExists(hasText(words))
            onNodeWithText(words).performClick()
            return found.last()
        }
        assertEquals(SearchTarget("home", "", messageId = "m2", groupId = "g1"), open("group invoice"))
        assertEquals(SearchTarget("home", "", messageId = "m3", groupId = "g1"), open("invoice.pdf"))
        assertEquals(SearchTarget("home", "", messageId = "m4", groupId = "g1"), open("https://example.com/invoice"))
        // One the list does not have yet is a group too.
        assertEquals(SearchTarget("home", "", groupId = "g2"), open("Invoice club"))
        type("invoice")
        onNodeWithText("The invoice is sent").performClick()
        assertEquals(listOf("g1"), opened.toList())
    }

    @Test
    fun aPhoneCanShowGroupsAlone() = pane(Nadi2FormFactor.TOUCH) {
        openSearch("Search")
        type("invoice")
        waitUntilExactlyOneExists(hasText("Invoice club"))
        onNodeWithText("Groups").performClick()
        onNodeWithText("The invoice is sent").assertExists()
        onNode(hasText("Invoice club") and hasText("Group")).assertExists()
        for (other in listOf("Invoice writer", "group invoice", "invoice.pdf", "Send invoices")) onNodeWithText(other).assertDoesNotExist()
        onNodeWithText("Bots").performClick()
        onNodeWithText("Invoice writer").assertExists()
        for (group in listOf("Accounts", "Invoice club")) onNodeWithText(group).assertDoesNotExist()
    }

    @Test
    fun aGroupOfAnotherOrganizationOpensAsAGroup() {
        val club = ChatRow("club", ChatRow.Kind.GROUP, "Invoice bakers", "", null, null, listOf("#2A92FE", "#A97EFE"), pinned = false, unread = false, spaceId = "shop")
        pane(Nadi2FormFactor.DESKTOP, others = listOf(elsewhere.copy(rows = listOf(club)))) {
            type("bakers")
            waitUntilExactlyOneExists(hasText("Invoice bakers"))
            onNodeWithText("Invoice bakers").performClick()
            assertEquals(listOf(SearchTarget("shop", "", groupId = "club")), found.toList())
        }
    }

    @Test
    fun aSearchThatFailsCanBeTriedAgain() = pane(Nadi2FormFactor.DESKTOP) {
        searchStatus = HttpStatusCode.InternalServerError
        type("invoice")
        waitUntilExactlyOneExists(hasText("Try again"))
        // What the list itself has still shows.
        onNodeWithText("Invoice writer").assertExists()
        searchStatus = HttpStatusCode.OK
        onNodeWithText("Try again").performClick()
        waitUntilExactlyOneExists(hasText("your invoice is ready"))
    }

    @Test
    fun nothingFoundSaysSo() = pane(Nadi2FormFactor.DESKTOP) {
        type("zebra")
        onNodeWithText("Searching…").assertExists()
        waitUntilExactlyOneExists(hasText("No results"))
    }
}
