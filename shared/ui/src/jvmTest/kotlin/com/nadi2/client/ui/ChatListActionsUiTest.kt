package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MENU_LAYER_TAG
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.SUBMENU_TAG
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.nadi2Colors
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.math.abs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class ChatListActionsUiTest {
    private val calls = CopyOnWriteArrayList<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val opened = mutableListOf<String>()
    private val edited = mutableListOf<String>()
    private val archived = mutableListOf<String>()
    private val deleted = mutableListOf<String>()
    private var status = HttpStatusCode.OK

    @AfterTest
    fun stop() = scope.cancel()

    private fun bot(id: String, name: String, unread: Boolean, snoozed: Boolean = false, section: String? = null, pinned: Boolean = false) =
        """{"id":"$id","spaceId":"home","name":"$name","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":$pinned,"sectionId":${section?.let { "\"$it\"" }},"unread":$unread,
            "snoozedUntil":${if (snoozed) "\"${Clock.System.now() + 30.days}\"" else "null"},"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}"""

    private fun ComposeUiTest.show(form: Nadi2FormFactor, reduceMotion: Boolean = false, server: Set<ServerRoute> = emptySet(), sections: Boolean = false, dark: Boolean = false, pinned: Boolean = false, extraBots: String = "") {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/api/app")
            if (path == "/spaces" && request.method == HttpMethod.Get) {
                respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,
                        "hasContent":true,"groups":[],"externalConversations":[],"botSections":[${if (sections) TRIPS else ""}],"bots":[${bot("writer", "Writer", true, section = if (sections) "trips" else null, pinned = pinned)},${bot("coach", "Coach", false, snoozed = true)}$extraBots]}]}""",
                    HttpStatusCode.OK, json,
                )
            } else if (path == "/openapi.json") {
                respond(server.groupBy { it.path }.entries.joinToString(",", """{"paths":{""", "}}") { (path, routes) -> "\"$path\":{${routes.joinToString(",") { "\"${it.method.lowercase()}\":{}" }}}" }, HttpStatusCode.OK, json)
            } else if (path == "/notifications/events") {
                respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            } else {
                calls += "$path ${(request.body as? TextContent)?.text.orEmpty()}".trim()
                respond(if (status == HttpStatusCode.OK) """{"ok":true}""" else """{"code":"INTERNAL","status":500,"message":"Boom"}""", status, json)
            }
        }
        val store = ChatListStore({ AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine) }, scope)
        runBlocking {
            store.refresh()
            if (server.isNotEmpty()) {
                store.start()
                store.routes.first { it.isNotEmpty() }
            }
        }
        val menus = MenuHost()
        setContent {
            CompositionLocalProvider(LocalMenuHost provides menus) {
                Nadi2Theme(darkTheme = dark, formFactor = form, reduceMotion = reduceMotion) {
                    Box(Modifier.size(390.dp, 700.dp)) {
                        ChatListPane(
                            store, wide = form == Nadi2FormFactor.DESKTOP,
                            onOpenChat = { opened += it.id }, onEditProfile = { edited += it.id }, onArchived = { archived += it.id }, onDelete = { deleted += it.id },
                        )
                        MenuLayer(menus)
                    }
                }
            }
        }
    }

    /** Otto was made by another bot (it has a parentBotId) and sits in a section, as on the web. */
    @Test
    fun aBotAnotherBotCreatedShowsInItsSection() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            show(form, sections = true, extraBots = "," + bot("otto", "Otto", false, section = "trips").replace("\"parentBotId\":null", "\"parentBotId\":\"writer\""))
            waitForIdle()
            val heading = onNodeWithText("Trips", ignoreCase = true).getUnclippedBoundsInRoot()
            assertTrue(onNodeWithText("Otto").getUnclippedBoundsInRoot().top >= heading.bottom - 2.dp, "$form")
        }
    }

    private fun ComposeUiTest.called(expected: String) {
        waitUntil(timeoutMillis = 5_000) { calls.isNotEmpty() }
        assertTrue(calls.single().startsWith(expected), calls.single())
    }

    private fun ComposeUiTest.rightClickWriter() = onNodeWithText("Writer").performMouseInput { rightClick() }

    /** With its menu open, the chat is filled with the selected grey to its edge: no outline. */
    private fun greyWithItsMenuOpen(dark: Boolean, pinned: Boolean = false) = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP, dark = dark, pinned = pinned)
        rightClickWriter()
        onNodeWithTag(MENU_LAYER_TAG).assertExists()
        waitForIdle()
        val pixels = onNodeWithText("Writer").captureToImage().toPixelMap()
        val colors = nadi2Colors(dark, Nadi2FormFactor.DESKTOP)
        val grey = colors.sidebarAccent.compositeOver(colors.background)
        // Down from the top edge: the menu opens from the middle, and its shadow tints what is near it.
        for (y in listOf(0, 1, 3)) {
            val pixel = pixels[pixels.width / 4, y]
            val off = maxOf(abs(pixel.red - grey.red), abs(pixel.green - grey.green), abs(pixel.blue - grey.blue))
            assertTrue(off <= 2f / 255, "pixel at y=$y is $pixel, not the grey $grey")
        }
    }

    @Test
    fun aRowWithItsMenuOpenIsGreyInLight() = greyWithItsMenuOpen(dark = false)

    @Test
    fun aRowWithItsMenuOpenIsGreyInDark() = greyWithItsMenuOpen(dark = true)

    @Test
    fun aPinnedChatWithItsMenuOpenIsGreyInLight() = greyWithItsMenuOpen(dark = false, pinned = true)

    @Test
    fun aPinnedChatWithItsMenuOpenIsGreyInDark() = greyWithItsMenuOpen(dark = true, pinned = true)

    @Test
    fun theMenuHasOnlyWhatTheServerCanDo() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        rightClickWriter()
        for (item in listOf("Mark as read", "Pin", "Snooze", "Edit profile", "Archive")) onNodeWithText(item).assertExists()
        for (item in listOf("Move to", "Duplicate", "Export chat", "Clear conversation", "Delete")) onNodeWithText(item).assertDoesNotExist()
        assertEquals(emptyList(), opened)
        onNodeWithText("Mark as read").performClick()
        onNodeWithTag(MENU_LAYER_TAG).assertDoesNotExist()
        called("""/thread/read {"botId":"writer"}""")
    }

    @Test
    fun theMenuHasWhatTheServerCanDoAndDeleteAsksFirst() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP, server = ServerRoute.entries.toSet())
        rightClickWriter()
        for (item in listOf("Move to", "Duplicate", "Clear conversation")) onNodeWithText(item).assertExists()
        // "Delete Writer?" is asked where the chat list is shown, which hears of it here.
        onNodeWithText("Delete").performClick()
        assertEquals(listOf("writer"), deleted)
        assertEquals(emptyList(), calls)
    }

    @Test
    fun eachSubmenuOpensBesideItsOwnRowAndTouchesTheMenu() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP, server = ServerRoute.entries.toSet(), sections = true)
        rightClickWriter()
        // Move to and Snooze both open a submenu; each opens level with its own row.
        for ((parent, first) in listOf("Move to" to "Trips", "Snooze" to "1 hour", "Move to" to "Trips")) {
            onNodeWithText(parent).performMouseInput { moveTo(center) }
            onNodeWithText(parent).performClick()
            waitForIdle()
            val row = onNodeWithText(parent).getUnclippedBoundsInRoot()
            val child = onAllNodesWithText(first).onLast().getUnclippedBoundsInRoot()
            assertTrue(abs((row.top - child.top).value) < 1f, "$first at ${child.top}, $parent at ${row.top}")
            val menu = onNodeWithTag(MENU_TAG).getUnclippedBoundsInRoot()
            val submenu = onNodeWithTag(SUBMENU_TAG).getUnclippedBoundsInRoot()
            assertTrue(abs((submenu.left - menu.right).value) < 1f, "submenu at ${submenu.left}, menu ends at ${menu.right}")
        }
    }

    @Test
    fun aChatMovesOutOfItsSection() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH, sections = true)
        onNodeWithText("Writer").performTouchInput { longClick() }
        onNodeWithText("Move to").performClick()
        // The server cannot rename or make sections, so only the moves are offered.
        onNodeWithText("New section").assertDoesNotExist()
        onNodeWithText("Rename section").assertDoesNotExist()
        onNodeWithText("Unassigned").performClick()
        called("""/bots/writer {"botId":"writer","sectionId":null}""")
    }

    @Test
    fun aNewSectionTakesTheChatWithIt() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP, server = setOf(ServerRoute.CREATE_SECTION))
        rightClickWriter()
        onNodeWithText("Move to").performClick()
        onNodeWithText("New section").performClick()
        onNodeWithText("Writer moves into it.").assertExists()
        onNodeWithText("Create").assertIsNotEnabled()
        onNodeWithContentDescription("Section name").performTextInput("Trips")
        onNodeWithText("Create").performClick()
        called("""/bot-sections {"name":"Trips","botId":"writer"}""")
        waitUntil { onAllNodesWithText("New section").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun aRefusedNameStaysInItsField() = runComposeUiTest {
        status = HttpStatusCode.UnprocessableEntity
        show(Nadi2FormFactor.DESKTOP, server = setOf(ServerRoute.CREATE_SPACE))
        onNodeWithContentDescription("New").performClick()
        onNodeWithText("New Space").performClick()
        onNodeWithContentDescription("Space name").performTextInput("Family")
        onNodeWithText("Create").performClick()
        waitUntil { onAllNodesWithText("Boom").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Family").assertExists()
    }

    @Test
    fun aFoldedSectionSaysHowManyChatsItHas() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP, sections = true)
        onNodeWithText("Writer").assertExists()
        onNodeWithText("Trips").performClick()
        onNodeWithText("Writer").assertDoesNotExist()
        onNodeWithText("Trips").assertTextEquals("Trips", "1")
    }

    @Test
    fun editProfileIsToldToTheHome() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        rightClickWriter()
        onNodeWithText("Edit profile").performClick()
        assertEquals(listOf("writer"), edited)
    }

    @Test
    fun theKeysWalkTheMenuIntoSnooze() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        rightClickWriter()
        onNodeWithTag(MENU_LAYER_TAG).performKeyInput {
            repeat(3) { pressKey(Key.DirectionDown) }
            pressKey(Key.DirectionRight)
        }
        onNodeWithText("3 hours").assertExists()
        onNodeWithTag(MENU_LAYER_TAG).performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.Enter)
        }
        called("""/thread/snooze {"botId":"writer","until":"20""")
        waitUntil { onAllNodesWithText("Writer").fetchSemanticsNodes().isEmpty() }
        onNodeWithText("2").assertExists()
    }

    @Test
    fun escapeAndAPressOutsideCloseTheMenuAndDoNothing() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        rightClickWriter()
        onNodeWithTag(MENU_LAYER_TAG).performKeyInput { pressKey(Key.Escape) }
        onNodeWithTag(MENU_LAYER_TAG).assertDoesNotExist()
        rightClickWriter()
        onNodeWithTag(MENU_LAYER_TAG).performMouseInput { click(bottomRight) }
        onNodeWithTag(MENU_LAYER_TAG).assertDoesNotExist()
        assertEquals(emptyList(), opened)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun archivingAsksFirst() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        rightClickWriter()
        onNodeWithText("Archive").performClick()
        onNodeWithText("Archive Writer?").assertExists()
        assertTrue(calls.isEmpty())
        onNodeWithText("Archive").performClick()
        called("/bots/writer/archive")
        waitUntil { archived == listOf("writer") }
        onNodeWithText("Writer").assertDoesNotExist()
    }

    @Test
    fun deleteIsLastInTheMenuAndOnlyAsks() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP, server = ServerRoute.entries.toSet())
        rightClickWriter()
        onNodeWithTag(MENU_LAYER_TAG).performKeyInput {
            pressKey(Key.DirectionUp)
            pressKey(Key.Enter)
        }
        assertEquals(listOf("writer"), deleted)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun deleteIsInTheMenuOnAPhone() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH, server = ServerRoute.entries.toSet())
        onNodeWithText("Writer").performTouchInput { longClick() }
        val (archive, delete) = listOf("Archive", "Delete").map { onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertTrue(archive.bottom <= delete.top)
        onNodeWithText("Delete").performClick()
        assertEquals(listOf("writer"), deleted)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun aRefusedChangeSaysSoAndGoesBack() = runComposeUiTest {
        status = HttpStatusCode.InternalServerError
        show(Nadi2FormFactor.DESKTOP)
        rightClickWriter()
        onNodeWithText("Archive").performClick()
        onNodeWithText("Archive").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Writer").fetchSemanticsNodes().isNotEmpty() && calls.isNotEmpty() }
        assertEquals(emptyList(), archived)
    }

    @Test
    fun theSnoozedShelfIsFoldedAndUnsnoozeShowsOnHover() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Coach").assertDoesNotExist()
        onNodeWithText("Snoozed").performClick()
        // The shelf opens upward, so its row can be under the pointer already.
        onNodeWithText("Writer").performMouseInput { moveTo(center) }
        onNodeWithText("Unsnooze").assertDoesNotExist()
        onNodeWithText("Coach").performMouseInput { moveTo(center) }
        onNodeWithText("Unsnooze").performClick()
        called("""/thread/snooze {"botId":"coach","until":null}""")
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aLongPressOpensTheMenuOnAPhoneAndNotTheChat() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH)
        onNodeWithText("Writer").performTouchInput { longClick() }
        onNodeWithText("Edit profile").assertExists()
        onNodeWithText("Delete").assertDoesNotExist()
        onNodeWithText("Snooze").performClick()
        onNodeWithText("Pin").assertDoesNotExist()
        onNodeWithText("Tomorrow").performClick()
        called("""/thread/snooze {"botId":"writer","until":"20""")
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aSwipeToTheRightMarksRead() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH)
        onNodeWithText("Writer").performTouchInput { swipeRight(startX = left, endX = left + 200.dp.toPx()) }
        called("""/thread/read {"botId":"writer"}""")
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aSwipeToTheLeftShowsPinSnoozeAndArchiveAtTheEdge() = swipesLeft(reduceMotion = false)

    @Test
    fun aSwipeToTheLeftWorksWithReduceMotion() = swipesLeft(reduceMotion = true)

    private fun swipesLeft(reduceMotion: Boolean) = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH, reduceMotion)
        onNodeWithText("Writer").performTouchInput { swipeLeft(startX = right, endX = right - 200.dp.toPx()) }
        assertTrue(calls.isEmpty())
        val (pin, snooze, archive) = listOf("Pin", "Snooze", "Archive").map { onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertTrue(pin.right <= snooze.left && snooze.right <= archive.left)
        // A tap on the open row closes it without opening the chat.
        onNodeWithText("hi").performTouchInput { click(centerRight) }
        onNodeWithText("Archive").assertDoesNotExist()
        assertEquals(emptyList(), opened)

        onNodeWithText("Writer").performTouchInput { swipeLeft(startX = right, endX = right - 200.dp.toPx()) }
        onNodeWithText("Snooze").performClick()
        onNodeWithText("Next week").assertExists()
        onAllNodesWithText("Writer").onLast().assertExists()
    }
}

private const val TRIPS = """{"id":"trips","name":"Trips","position":0,"createdAt":"2026-12-10T01:00:00Z","updatedAt":"2026-12-10T01:00:00Z"}"""
