package com.nadi2.client.ui.spaces

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.chats.SpaceOrganization
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.SPACE_KEY
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class OrganizationsTest {
    private val config = Nadi2Config("https://example.test")
    private val preferences = InMemoryLocalPreferences()

    /** Spaces the server refuses, as it does those the person has left. */
    private val gone = mutableSetOf<String?>()

    private fun organization(id: String, vararg spaces: String, paused: String = "") =
        """{"id":"$id","name":"${id.uppercase()}","defaultSpaceId":"${spaces[0]}","spaceIds":[${spaces.joinToString(",") { "\"$it\"" }}],"pausedSpaceIds":[$paused],"canManage":true,"role":"owner","memberCount":1}"""

    private suspend fun TestScope.session(vararg organizations: String): SessionManager {
        val tokens = SessionTokenStore(InMemorySecureStore())
        tokens.saveToken(config, "t")
        return SessionManager(tokens, browser = { null }, defaultConfig = config, engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                val space = request.headers["x-nadi2-space-id"]
                if (space in gone) return@addHandler respond("""{"message":"Sign in"}""", HttpStatusCode.Unauthorized, json)
                respond(
                    when (request.url.encodedPath) {
                        "/api/app/organizations" -> """{"activeOrganizationId":"a","organizations":[${organizations.joinToString(",")}]}"""
                        "/api/app/spaces" -> """{"current":{"id":"$space","name":"S","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[]}"""
                        else -> "{}"
                    },
                    HttpStatusCode.OK, json,
                )
            }
        }).also { it.restore() }
    }

    @Test
    fun oneOrganizationLeavesTheChoiceToTheServer() = runTest {
        val session = session(organization("a", "a1", "a2"))
        val organizations = Organizations(session, preferences, backgroundScope)
        organizations.load()
        assertEquals(emptyList(), organizations.state.value.choices)
        assertNull(session.homeSpace.value)
    }

    @Test
    fun aSwitchOpensTheSpaceLastUsedThereAndActsInTheOrganization() = runTest {
        preferences.setString(SPACE_KEY, "a2")
        val session = session(organization("a", "a1", "a2"), organization("b", "b1", "b2"))
        val organizations = Organizations(session, preferences, backgroundScope)
        organizations.load()
        assertEquals("a1", session.homeSpace.value)
        assertEquals(0, organizations.state.value.turn)
        val (a, b) = organizations.state.value.choices
        organizations.switch(b)
        runCurrent()
        assertEquals("b1" to "b1", session.homeSpace.value to preferences.string(SPACE_KEY))
        assertEquals("b", organizations.state.value.active?.id)
        assertEquals(1, organizations.state.value.turn)
        organizations.switch(a)
        runCurrent()
        assertEquals("a1" to "a2", session.homeSpace.value to preferences.string(SPACE_KEY))
        // The next start is in the same one.
        organizations.switch(b)
        runCurrent()
        assertEquals("b1", Organizations(session, preferences, backgroundScope).state.value.home)
    }

    @Test
    fun aSwitchThatFailsStaysAndSaysSo() = runTest {
        gone += "b1"
        val session = session(organization("a", "a1"), organization("b", "b1"))
        val organizations = Organizations(session, preferences, backgroundScope)
        organizations.load()
        organizations.switch(organizations.state.value.choices[1])
        runCurrent()
        assertNotNull(organizations.state.value.failed)
        assertEquals("a1", session.homeSpace.value)
        assertEquals(0, organizations.state.value.turn)
        organizations.stay()
        assertNull(organizations.state.value.failed)
    }

    @Test
    fun aSpaceThatIsPausedDoesNotStandForItsOrganization() = runTest {
        val organizations = Organizations(session(organization("a", "a1", "a2", paused = "\"a1\""), organization("b", "b1")), preferences, backgroundScope)
        organizations.load()
        assertEquals("a2", organizations.state.value.home)
    }

    @Test
    fun anOrganizationThePersonHasLeftIsNotASignOut() = runTest {
        preferences.setString("organization.home", "x1")
        gone += "x1"
        val session = session(organization("a", "a1"), organization("b", "b1"))
        val organizations = Organizations(session, preferences, backgroundScope)
        runCurrent()
        session.onSessionRefused("t")
        runCurrent()
        assertIs<SessionState.SignedIn>(session.state.value)
        assertEquals("a1", session.homeSpace.value)
        assertEquals(1, organizations.state.value.turn)
    }

    @Test
    fun aSpaceFromTheUnifiedInboxBringsItsOrganizationAlong() = runTest {
        val session = session(organization("a", "a1"), organization("b", "b1", "b2"))
        val organizations = Organizations(session, preferences, backgroundScope)
        organizations.load()
        organizations.follow(ChatSpace("b2", "B2", isCurrent = false, rows = emptyList(), organization = SpaceOrganization("b", "B")))
        assertEquals("b1", session.homeSpace.value)
        // Nothing starts over: the inbox shows both.
        assertEquals(0, organizations.state.value.turn)
    }

    @Test
    fun aSpaceJustJoinedOpensInItsOwnOrganization() = runTest {
        preferences.setString(SPACE_KEY, "a2")
        val session = session(organization("a", "a1", "a2"), organization("b", "b1", "b2"))
        val organizations = Organizations(session, preferences, backgroundScope)
        organizations.load()
        organizations.enter("b2")
        runCurrent()
        assertEquals("b1" to "b2", session.homeSpace.value to preferences.string(SPACE_KEY))
        assertEquals(1, organizations.state.value.turn)
        // The one left behind opens where it was.
        organizations.switch(organizations.state.value.choices[0])
        runCurrent()
        assertEquals("a2", preferences.string(SPACE_KEY))
    }
}
