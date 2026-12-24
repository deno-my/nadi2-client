package com.nadi2.client.data.spaces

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
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class InviteLinksTest {
    private val server = "https://nadi.bot"

    @Test
    fun onlyInvitationsOfThisServerAreRead() {
        assertEquals(InviteLink.Space("q7-Yw_2"), InviteLink.of("https://nadi.bot/invite/q7-Yw_2", server))
        assertEquals(InviteLink.Space("q7"), InviteLink.of("https://nadi.bot/invite/q7/?from=mail#top", server))
        assertEquals(InviteLink.Organization("i1"), InviteLink.of("https://nadi.bot/join/i1", server))
        assertEquals(InviteLink.Organization("i1"), InviteLink.of("/join/i1", server))
        for (other in listOf("https://evil.example/invite/q7", "http://nadi.bot/invite/q7", "https://nadi.bot/invite/", "https://nadi.bot/invite/a/b", "https://nadi.bot/app/invite/q7", "https://nadi.bot/invite/a%2Fb", "mailto:join/i1", "https://nadi.bot")) {
            assertNull(InviteLink.of(other, server), other)
        }
    }

    @Test
    fun anInvitationIsReadAndTakenWithoutNamingASpace() = runTest {
        val sent = mutableListOf<String>()
        val api = InviteLinksApi(
            AppApiTransport(
                Nadi2Config(server), token = { "t" }, spaceId = { null },
                engine = MockEngine { request ->
                    val path = request.url.encodedPath.removePrefix("/api/app")
                    sent += "${request.headers["x-nadi2-space-id"]}: ${request.method.value} $path ${(request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()}".trim()
                    val answer = when (path) {
                        "/space-invites/preview" -> """{"spaceId":"s1","spaceName":"Work","inviterName":"Aina","alreadyMember":true}"""
                        "/invitations/i1" -> """{"organizationName":"Bakery","inviterName":"Mei"}"""
                        else -> """{"spaceId":"s1"}"""
                    }
                    respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                },
            ),
        )
        assertEquals(InvitePreview("Work", "Aina", alreadyIn = "s1"), api.preview(InviteLink.Space("q7")).getOrNull())
        assertEquals(InvitePreview("Bakery", "Mei"), api.preview(InviteLink.Organization("i1")).getOrNull())
        assertEquals("s1", api.accept(InviteLink.Space("q7")).getOrNull())
        assertEquals("s1", api.accept(InviteLink.Organization("i1")).getOrNull())
        assertEquals(
            listOf("""null: POST /space-invites/preview {"token":"q7"}""", "null: GET /invitations/i1", """null: POST /space-invites/accept {"token":"q7"}""", "null: POST /invitations/i1/accept {}"),
            sent,
        )
    }
}
