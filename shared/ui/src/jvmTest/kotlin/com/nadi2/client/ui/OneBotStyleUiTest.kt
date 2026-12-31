package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.api.app.SpacesListResponse
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.bots.BotDrawing
import com.nadi2.client.ui.bots.BotFigure
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.templates.FakeTemplateServer
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.tokenColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** A bot the server puts in the avatar set `nadi2` is drawn like every other: its colour, and the shape its id picks. */
class OneBotStyleUiTest {
    private val id = "bot-guide-7"
    private val color = "#2A92FE"
    private val bot = """"id":"$id","spaceId":"s1","name":"Guide","title":"","color":"$color","avatarSet":"nadi2","notifyOnFinish":false,"pinned":false,"sectionId":null,"unread":false,""" +
        """"parentBotId":null,"preview":"","status":"idle","updatedAt":"2026-12-19T00:00:00.000Z""""

    private val listed: List<ChatRow> = ChatList.from(
        Nadi2Json.decodeFromString(
            SpacesListResponse.serializer(),
            """{"current":{"id":"s1","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"s1","name":"Home","isDefault":true,"hasContent":true,
                "bots":[{$bot}],"groups":[{"id":"g1","spaceId":"s1","name":"Team","pinned":false,"sectionId":null,"members":[{"botId":"$id","name":"Guide","color":"$color","avatarSet":"nadi2"}],
                "preview":"","unread":false,"updatedAt":"2026-12-19T00:00:00.000Z"}],"externalConversations":[],"botSections":[]}]}""",
        ),
    ).spaces.single().rows

    private fun pixels(width: Int = 60, height: Int = 60, content: @Composable () -> Unit): List<Int> {
        val scene = ImageComposeScene(width, height, Density(1f), coroutineContext = Dispatchers.Unconfined) {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Box(Modifier.fillMaxSize().background(Color.White)) { content() } }
        }
        try {
            repeat(3) {
                scene.render(it * 16_000_000L)
                Snapshot.sendApplyNotifications()
            }
            val map = scene.render(64_000_000L).toComposeImageBitmap().toPixelMap()
            return (0 until height).flatMap { y -> (0 until width).map { x -> map[x, y].hashCode() } }
        } finally {
            scene.close()
        }
    }

    private val drawn by lazy {
        pixels { BotFigure(BotDrawing(botTraits(id), botTraits(id).shape, tokenColor(color)), id, 40.dp, BotState.REST) }.also { assertTrue(it.toSet().size > 50, "a bot is drawn") }
    }

    @Test
    fun inTheChatList() {
        assertEquals(drawn, pixels { ChatAvatar(listed.first { it.kind == ChatRow.Kind.BOT }, 40.dp) })
        assertEquals(drawn, pixels { ChatAvatar(listed.first { it.kind == ChatRow.Kind.GROUP }, 40.dp) }, "and in a group")
    }

    @Test
    fun inTheChatHeader() {
        val header = listed.first { it.kind == ChatRow.Kind.BOT }.header()
        assertEquals(drawn, pixels { header.avatar(40.dp) })
    }

    @Test
    fun amongTheArchivedBots() = runBlocking {
        val server = FakeTemplateServer()
        server.json(
            "/api/app/bots/archived",
            """[{$bot,"description":"","instructions":"","archivedAt":"2026-12-19T00:00:00.000Z","memoryScope":null,"threadId":"t1","computerMode":"team","createdAt":"2026-12-19T00:00:00.000Z",""" +
                """"voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}]""",
        )
        val repository = AppApiBotRepository(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine))
        val archived = assertNotNull(repository.archived().getOrNull()).single()
        assertEquals(drawn, pixels { ChatAvatar(archived.toChatRow(), 40.dp) })
    }

    @Test
    fun madeFromATemplate() = runBlocking {
        val server = FakeTemplateServer()
        server.json("/api/app/bot-templates/morning-briefing/create", FakeTemplateServer.created(id, "Guide", created = true).replace("\"#F59E0B\"", "\"$color\",\"avatarSet\":\"nadi2\""))
        val store = server.store()
        store.refresh()
        val made = assertNotNull(store.create("morning-briefing"))
        assertEquals(drawn, pixels { ChatAvatar(made.toChatRow(), 40.dp) })
        assertEquals(drawn, pixels { made.toChatRow().header().avatar(40.dp) })
    }
}
