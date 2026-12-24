package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.links.TrustedLinks
import com.nadi2.client.data.spaces.InviteLink
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LinkPromptUiTest {
    private val opened = CopyOnWriteArrayList<String>()
    private val asked = CopyOnWriteArrayList<String>()
    private val trustedNow = CopyOnWriteArrayList<String>()

    private fun trusted(vararg sites: String, routes: Set<ServerRoute> = ServerRoute.entries.toSet()): TrustedLinks {
        trustedNow += sites
        val engine = MockEngine { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when (request.url.encodedPath) {
                "/api/app/trusted-sites/site" -> {
                    val url = request.url.parameters["url"]!!.also { asked += it }
                    // As the server cuts them: a tenant of github.io is a site of its own.
                    val host = url.removePrefix("https://").removeSuffix("/")
                    val site = host.split('.').takeLast(if (host.endsWith("github.io")) 3 else 2).joinToString(".")
                    respond("""{"site":"$site","trusted":${site in trustedNow}}""", HttpStatusCode.OK, json)
                }
                else -> if (request.method.value == "POST") {
                    trustedNow += "example.com"
                    asked += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                    respond("""{"site":"example.com"}""", HttpStatusCode.OK, json)
                } else respond(trustedNow.joinToString(",", "[", "]") { "\"$it\"" }, HttpStatusCode.OK, json)
            }
        }
        return TrustedLinks(AppApiTransport(Nadi2Config("https://nadi.test"), { "t" }, engine = engine), routes)
    }

    private fun ComposeUiTest.show(url: String, trusted: TrustedLinks, openAll: Boolean = false, onInvite: ((InviteLink) -> Unit)? = null) {
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalUriHandler provides browser, LocalChatLinks provides ChatLinks("https://nadi.test", trusted, openAll, onInvite)) {
                    LinkPrompt { MarkdownContent("See [the docs]($url)") }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.pressLink() = onNodeWithText("See the docs").performFirstLinkClick()

    @Test
    fun aLinkShowsWhereItLeadsAndOpensOnlyWhenAsked() = runComposeUiTest {
        show("https://bank.test@docs.example.com/a", trusted())
        pressLink()
        waitUntilExactlyOneExists(hasText("Open external link?"))
        onNodeWithText("https://bank.test@docs.example.com/a").assertExists()
        assertTrue(opened.isEmpty())
        onNodeWithText("Cancel").performClick()
        onNodeWithText("Open external link?").assertDoesNotExist()
        assertTrue(opened.isEmpty())
        pressLink()
        waitUntilExactlyOneExists(hasText("Open external link?"))
        onNodeWithText("Open").performClick()
        assertEquals(listOf("https://bank.test@docs.example.com/a"), opened)
    }

    @Test
    fun alwaysOpenTrustsTheWholeSite() = runComposeUiTest {
        show("https://docs.example.com/a", trusted())
        pressLink()
        waitUntilExactlyOneExists(hasText("Always open example.com"))
        onNodeWithText("Always open example.com").performClick()
        waitUntil(timeoutMillis = 5_000) { asked.any { it == """{"url":"https://docs.example.com/"}""" } }
        // Kept once the server answered; until then it would ask again.
        waitUntil(timeoutMillis = 5_000) {
            if (opened.size < 2) pressLink()
            waitForIdle()
            opened.size >= 2
        }
        assertEquals("https://docs.example.com/a", opened.last())
    }

    @Test
    fun oneTenantOfASharedHostDoesNotSpeakForAnother() = runComposeUiTest {
        show("https://bob.github.io/a", trusted("alice.github.io", "github.io"))
        pressLink()
        waitUntilExactlyOneExists(hasText("Open external link?"))
        assertTrue(opened.isEmpty())
    }

    @Test
    fun aServerThatCannotNameTheSiteStillAsks() = runComposeUiTest {
        show("https://docs.example.com/a", trusted("example.com", routes = emptySet()))
        pressLink()
        waitUntilExactlyOneExists(hasText("Open external link?"))
        onNodeWithText("Always open", substring = true).assertDoesNotExist()
        assertTrue(asked.isEmpty())
    }

    @Test
    fun withTheSwitchOnLinksJustOpen() = runComposeUiTest {
        show("https://docs.example.com/a", trusted(), openAll = true)
        pressLink()
        waitUntil(timeoutMillis = 5_000) { opened.size == 1 }
        onNodeWithText("Open external link?").assertDoesNotExist()
    }

    @Test
    fun anInvitationIsTakenInTheAppWhereItCanBe() = runComposeUiTest {
        val invited = CopyOnWriteArrayList<InviteLink>()
        show("https://nadi.test/invite/q7", trusted(), onInvite = { invited += it })
        pressLink()
        waitUntil { invited.isNotEmpty() }
        assertEquals(listOf<InviteLink>(InviteLink.Space("q7")), invited)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun anInvitationOpensTheServersPageWhereTheAppCannotTakeIt() = runComposeUiTest {
        show("https://nadi.test/invite/q7", trusted())
        pressLink()
        waitUntil { opened.isNotEmpty() }
        assertEquals(listOf("https://nadi.test/invite/q7"), opened)
    }
}
