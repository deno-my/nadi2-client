package com.nadi2.client.data.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest

class SpacesApiTest {
    private val sent = mutableListOf<String>()
    private var answer = "{}"
    private var status = HttpStatusCode.OK
    private val answers = mutableMapOf<String, String>()

    private val api = AppApiSpaces { space ->
        AppApiTransport(
            Nadi2Config("https://example.test"), token = { "t" }, spaceId = { space },
            engine = MockEngine { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                sent += "${request.headers["x-nadi2-space-id"]}: ${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                respond(answers[request.url.encodedPath.removePrefix("/api/app")] ?: answer, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        )
    }

    @Test
    fun aSpaceIsRenamedAndDeletedFromItself() = runTest {
        api.rename("s2", " Shop ")
        answer = """{"ok":true,"activeSpaceId":"s1"}"""
        assertEquals("s1", api.remove("s2").getOrNull())
        assertEquals(listOf("""s2: POST /spaces/s2 {"name":"Shop"}""", "s2: POST /spaces/s2/remove {}"), sent)
    }

    @Test
    fun whatASpaceMayUseIsSentByKindAndId() = runTest {
        answer = """[{"kind":"skill","id":"k1","name":"House style","availability":{"allSpaces":true},"later":1},{"kind":"mcpServer","id":"m1","name":"Stock","availability":{"allSpaces":false,"spaceIds":["s1"]}}]"""
        val items = api.items("s2").getOrNull()!!
        assertEquals(listOf(true, false), items.map { it.availability.allSpaces })
        answer = """{"ok":true}"""
        api.allow("s2", items.take(1))
        assertEquals("""s2: POST /space-items {"spaceId":"s2","items":[{"kind":"skill","id":"k1"}]}""", sent.last())
    }

    @Test
    fun addingSendsWhatTheSpaceAlreadyHas() = runTest {
        answer = """[{"kind":"skill","id":"k1","name":"House style","availability":{"allSpaces":true}},{"kind":"install","id":"p1","name":"pdf","availability":{"allSpaces":false,"spaceIds":["s2","s3"]}},
            {"kind":"mcpServer","id":"m1","name":"Stock","availability":{"allSpaces":false,"spaceIds":["s1"]}},{"kind":"skill","id":"m1","name":"Other","availability":{"allSpaces":false,"spaceIds":["s1"]}}]"""
        val stock = SpaceItem(SpaceItem.MCP_SERVER, "m1", "Stock")
        val now = api.addTo("s2", stock).getOrNull()!!
        assertEquals(
            listOf("s2: GET /space-items", """s2: POST /space-items {"spaceId":"s2","items":[{"kind":"skill","id":"k1"},{"kind":"install","id":"p1"},{"kind":"mcpServer","id":"m1"}]}"""),
            sent,
        )
        assertEquals(SpaceItem.Availability(false, listOf("s1", "s2")), now.single { it.same(stock) }.availability)
        assertEquals(listOf("s1"), now.last().availability.spaceIds, "a skill with the same id stays as it is")
    }

    @Test
    fun nothingIsSentWhenWhatTheSpaceHasCannotBeRead() = runTest {
        status = HttpStatusCode.InternalServerError
        assertIs<Nadi2Result.Failure>(api.addTo("s2", SpaceItem(SpaceItem.MCP_SERVER, "m1", "Stock")))
        assertEquals(1, sent.size)
        assertEquals("s2: GET /space-items", sent.single())
    }

    @Test
    fun nothingIsSentForWhatIsGoneOrAlreadyThere() = runTest {
        answer = """[{"kind":"skill","id":"k1","name":"House style","availability":{"allSpaces":true}}]"""
        assertIs<Nadi2Result.Failure>(api.addTo("s2", SpaceItem(SpaceItem.MCP_SERVER, "m1", "Stock")))
        assertIs<Nadi2Result.Success<*>>(api.addTo("s2", SpaceItem(SpaceItem.SKILL, "k1", "House style")))
        assertEquals(listOf("s2: GET /space-items", "s2: GET /space-items"), sent)
    }

    @Test
    fun onePluginIsPlacedByItself() = runTest {
        val stock = SpaceItem(SpaceItem.MCP_SERVER, "m1", "Stock", SpaceItem.Availability(false, listOf("s1")))
        answer = """{"allSpaces":true,"spaceIds":["s1"]}"""
        assertEquals(SpaceItem.Availability(true, listOf("s1")), api.place("s1", stock, SpaceItem.Availability(true, listOf("s1"))).getOrNull())
        assertEquals("""s1: POST /space-items/set {"kind":"mcpServer","id":"m1","allSpaces":true,"spaceIds":["s1"]}""", sent.last())
    }

    @Test
    fun addingAloneIsSentFromASpaceItWorksInAndNamesNothingElse() = runTest {
        answers["/space-items/set"] = """{"allSpaces":false,"spaceIds":["s1","s2"]}"""
        answer = """[{"kind":"skill","id":"k1","name":"House style","availability":{"allSpaces":true}},{"kind":"mcpServer","id":"m1","name":"Stock","availability":{"allSpaces":false,"spaceIds":["s1"]}}]"""
        val now = api.addTo("s2", SpaceItem(SpaceItem.MCP_SERVER, "m1", "Stock"), alone = true).getOrNull()!!
        assertEquals(listOf("s2: GET /space-items", """s1: POST /space-items/set {"kind":"mcpServer","id":"m1","allSpaces":false,"spaceIds":["s1","s2"]}"""), sent)
        assertEquals(listOf("s1", "s2"), now.last().availability.spaceIds)
    }

    @Test
    fun invitationsNameTheSpaceAndTheAddress() = runTest {
        answer = """{"url":"https://example.test/invite/abc","expiresAt":"2030-01-01T00:00:00.000Z"}"""
        assertEquals(SpaceInvite("https://example.test/invite/abc"), api.invite("s2").getOrNull())
        api.invite("s2", " mei@example.org ")
        api.addMember("s2", "u3")
        api.cancelInvites("s2")
        assertEquals(
            listOf("s2: POST /spaces/s2/invites {}", """s2: POST /spaces/s2/invites {"email":"mei@example.org"}""", """s2: POST /spaces/s2/members {"userId":"u3"}""", "s2: POST /spaces/s2/invites/cancel {}"),
            sent,
        )
    }

    @Test
    fun anAddressIsSomeoneHereSomeoneToAddOrSomeoneFromOutside() {
        val people = SpaceMembers(members = listOf(SpaceMember("u1", email = "Aina@example.com")), addable = listOf(SpaceMember("u3", email = "hakim@example.com")))
        assertEquals(SpaceInvitee.Member, people.invitee(" aina@example.com "))
        assertEquals(SpaceInvitee.Addable("u3"), people.invitee("HAKIM@example.com"))
        assertEquals(SpaceInvitee.Outside, people.invitee("mei@example.org"))
        for (unfinished in listOf("", "mei", "mei@", "@example.org", "mei@example", "mei@example.", "mei@.org", "mei@a@example.org", "me i@example.org", "m".repeat(250) + "@a.org")) {
            assertEquals(null, people.invitee(unfinished), unfinished)
        }
    }
}
