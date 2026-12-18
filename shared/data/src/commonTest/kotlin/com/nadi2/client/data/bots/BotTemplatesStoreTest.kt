package com.nadi2.client.data.bots

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BotTemplatesStoreTest {
    private fun store(server: FakeThreadServer) =
        BotTemplatesStore(BotTemplatesApi(Nadi2AppApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), { "Asia/Kuala_Lumpur" }))

    private fun posts(server: FakeThreadServer) = server.requests.filter { it.method.value == "POST" }.map { it.url.encodedPath }

    @Test
    fun readsTheTemplates() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bot-templates", "[${template(name = "Taklimat pagi")}]")
        val templates = store(server)
        templates.refresh()
        val morning = templates.state.value.templates.single()
        assertEquals("Taklimat pagi", morning.name)
        assertEquals(listOf("30 7 * * 1-5"), morning.routines.single().crons)
        assertEquals(listOf(true, false), morning.apps.map { it.connected })
    }

    @Test
    fun createSendsTheVersionAndTheNameShown() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bot-templates", "[${template(name = "Taklimat pagi", version = 3)}]")
        server.json("/api/app/me", ME_WITH_ZONE)
        server.json("/api/app/bot-templates/morning-briefing/create", """{"bot":${bot("b9", "Taklimat pagi")},"created":true}""")
        val templates = store(server)
        templates.refresh()
        val bot = templates.create("morning-briefing")
        assertEquals(TemplateBot("b9", "Taklimat pagi", "#F59E0B", logoAvatar = false, spaceId = "s1"), bot)
        assertEquals(listOf("""{"version":3,"name":"Taklimat pagi"}"""), server.bodies)
        assertNull(templates.state.value.problem)
        assertNull(templates.state.value.creating)
    }

    @Test
    fun aChangedTemplateIsReadAgain() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bot-templates", "[${template(version = 1)}]")
        server.json("/api/app/me", ME_WITH_ZONE)
        server.json(
            "/api/app/bot-templates/morning-briefing/create",
            """{"code":"PRECONDITION_FAILED","status":412,"message":"Template changed","data":{"reason":"template_changed"}}""",
            HttpStatusCode.PreconditionFailed,
        )
        val templates = store(server)
        templates.refresh()
        server.json("/api/app/bot-templates", "[${template(version = 2)}]")
        assertNull(templates.create("morning-briefing"))
        assertEquals("morning-briefing" to TemplateProblem.CHANGED, templates.state.value.problem)
        assertEquals(2, server.paths("/api/app/bot-templates").size)
        assertEquals(2L, templates.state.value.templates.single().version)
    }

    @Test
    fun anotherRefusalSaysTheBotWasNotMade() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bot-templates", "[${template()}]")
        server.json("/api/app/me", ME_WITH_ZONE)
        server.json(
            "/api/app/bot-templates/morning-briefing/create",
            """{"code":"PRECONDITION_FAILED","status":412,"message":"Something else"}""",
            HttpStatusCode.PreconditionFailed,
        )
        val templates = store(server)
        templates.refresh()
        assertNull(templates.create("morning-briefing"))
        assertEquals("morning-briefing" to TemplateProblem.CREATE_FAILED, templates.state.value.problem)
        assertEquals(1, server.paths("/api/app/bot-templates").size)
    }

    @Test
    fun aTemplateMadeBeforeAnswersThatBot() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bot-templates", "[${template()}]")
        server.json("/api/app/me", ME_WITH_ZONE)
        server.json("/api/app/bot-templates/morning-briefing/create", """{"bot":${bot("b1", "Morning briefing")},"created":false}""")
        val templates = store(server)
        templates.refresh()
        assertEquals("b1", templates.create("morning-briefing")?.id)
        assertNull(templates.state.value.problem)
    }

    @Test
    fun theDeviceZoneIsSavedFirstWhenTheAccountHasNone() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bot-templates", "[${template()}]")
        server.json("/api/app/me", me(zone = null))
        server.json("/api/app/bot-templates/morning-briefing/create", """{"bot":${bot("b9", "Morning briefing")},"created":true}""")
        val templates = store(server)
        templates.refresh()
        templates.create("morning-briefing")
        assertEquals(listOf("/api/app/me/preferences", "/api/app/bot-templates/morning-briefing/create"), posts(server))
        assertEquals("""{"timezone":"Asia/Kuala_Lumpur"}""", server.bodies.first())
    }

    @Test
    fun aSavedZoneIsLeftAlone() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bot-templates", "[${template()}]")
        server.json("/api/app/me", ME_WITH_ZONE)
        server.json("/api/app/bot-templates/morning-briefing/create", """{"bot":${bot("b9", "Morning briefing")},"created":true}""")
        val templates = store(server)
        templates.refresh()
        templates.create("morning-briefing")
        assertEquals(listOf("/api/app/bot-templates/morning-briefing/create"), posts(server))
    }

    @Test
    fun aFailedOpenIsShown() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bot-templates", "[${template(botId = "b1")}]")
        val templates = store(server)
        templates.refresh()
        templates.openFailed("morning-briefing")
        assertEquals("morning-briefing" to TemplateProblem.OPEN_FAILED, templates.state.value.problem)
        templates.clearProblem()
        assertNull(templates.state.value.problem)
        assertTrue(server.bodies.isEmpty())
    }

    companion object {
        val ME_WITH_ZONE = me(zone = "Europe/London")

        fun me(zone: String?) =
            """{"ticketBoardEnabled":false,"userId":"u1","email":"aina@rahman.my","name":"Aina","spaceId":"s1","needsModel":false,""" +
                """"canChooseHostComputer":false,"sandboxProvider":"docker","avatarStyle":"organic","billingEnabled":false,""" +
                """"timezone":${zone?.let { "\"$it\"" } ?: "null"}}"""

        fun template(id: String = "morning-briefing", name: String = "Morning briefing", version: Long = 1, botId: String? = null) =
            """{"id":"$id","version":$version,"name":"$name","summary":"Your day at a glance, every weekday morning",""" +
                """"sample":"**Thursday**\n\n- 10:00 Design review","description":"","instructions":"Each weekday morning, brief me.",""" +
                """"skills":[{"name":"Morning briefing","description":"How to brief","body":"Read the calendar."}],""" +
                """"routines":[{"name":"Morning briefing","prompt":"Brief me.","crons":["30 7 * * 1-5"]}],""" +
                """"botId":${botId?.let { "\"$it\"" } ?: "null"},""" +
                """"apps":[{"slug":"gmail","name":"Gmail","connected":true},{"slug":"google-calendar","name":"Google Calendar","connected":false}]}"""

        fun bot(id: String, name: String) =
            """{"id":"$id","spaceId":"s1","name":"$name","title":"","description":"","instructions":"","color":"#F59E0B","avatarSet":"organic",""" +
                """"notifyOnFinish":true,"pinned":false,"sectionId":null,"archivedAt":null,"unread":false,"parentBotId":null,"memoryScope":null,""" +
                """"threadId":"t9","preview":"","status":"idle","computerMode":"team","updatedAt":"2026-12-19T00:00:00.000Z","createdAt":"2026-12-19T00:00:00.000Z",""" +
                """"voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}"""
    }
}
