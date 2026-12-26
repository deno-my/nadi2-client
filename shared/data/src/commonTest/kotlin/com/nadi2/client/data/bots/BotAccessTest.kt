package com.nadi2.client.data.bots

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class BotAccessTest {
    private val aina = BotPerson("u1", "Aina")
    private val daniel = BotPerson("u2", "Daniel", role = "editor")
    private val siti = BotPerson("u3", "", "siti@example.com")
    private val everyone = BotAccess("b1", owners = listOf(aina), spaceMembers = listOf(aina, daniel, siti), updatedAt = "t1")

    @Test
    fun onlyWhatIsChosenIsSaved() = runTest {
        val sent = mutableListOf<String>()
        val api = BotAccessApi(
            AppApiTransport(
                Nadi2Config("https://example.test"), token = { "t" }, spaceId = { "s1" },
                engine = MockEngine { request ->
                    sent += "${request.method.value} ${request.url.encodedPath} ${(request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()}".trim()
                    respond("""{"botId":"b1","access":"selected","spaceRole":"user","members":[{"userId":"u3","name":"Siti","email":"","role":"user"}],"owners":[],"spaceMembers":[],"canRestrictReason":null,"updatedAt":"t2","later":{}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                },
            ),
        )
        assertTrue(api.save("b1", BotAccessChange(everyone).copy(selected = true).with("u3", BotRole.USE)).getOrNull()!!.selected)
        api.save("b1", BotAccessChange(everyone).copy(spaceRole = BotRole.EDIT))
        assertEquals(
            listOf(
                """POST /api/app/bots/b1/access {"access":"selected","members":[{"userId":"u3","role":"user"}],"expectedUpdatedAt":"t1"}""",
                """POST /api/app/bots/b1/access {"access":"space","spaceRole":"editor","expectedUpdatedAt":"t1"}""",
            ),
            sent,
        )
    }

    @Test
    fun ownersAreNeitherAddedNorListedTwice() {
        val change = BotAccessChange(everyone.copy(access = "selected", members = listOf(daniel)))
        assertEquals(listOf(siti), change.addable)
        assertEquals(listOf(daniel to BotRole.EDIT), change.members)
        assertFalse(change.changed)
        assertFalse(change.with("u3", BotRole.USE).without("u3").changed)
        assertTrue(change.without("u2").changed)
        assertTrue(change.with("u2", BotRole.USE).changed)
        assertFalse(change.copy(spaceRole = BotRole.EDIT).changed, "the role of everyone says nothing while a few are chosen")
        assertEquals(2, change.saved.people)
    }

    @Test
    fun whyABotCannotBeKeptToAFew() {
        assertEquals(listOf(null, RestrictReason.TEAM_COMPUTER, RestrictReason.IN_GROUP_CHAT, RestrictReason.OTHER), listOf(null, "team_computer", "in_group_chat", "new").map { everyone.copy(canRestrictReason = it).cannotRestrict })
    }

    @Test
    fun thePersonsComputerIsOffWithItsTools() {
        assertEquals(7, OwnersComputerTools.size)
        assertEquals(null, BotSettings().usesOwnersComputer)
        assertEquals(true, BotSettings(disabledBuiltinTools = listOf("shell")).usesOwnersComputer)
        assertEquals(false, BotSettings(disabledBuiltinTools = OwnersComputerTools).usesOwnersComputer)
    }
}
