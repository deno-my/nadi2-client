package com.nadi2.client.ui.organization

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.organizations.OrganizationPeople
import com.nadi2.client.data.organizations.OrganizationsApi
import com.nadi2.client.data.spaces.InviteLink
import com.nadi2.client.data.spaces.InviteLinksApi
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.spaces.JoinQuestion
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue

/**
 * Extra members against a real server that runs on this computer and bills with its emulator: inviting,
 * joining, a card that is declined, and removing. Skipped unless NADI2_TEST_SERVER and
 * NADI2_TEST_SERVER_CONTROL are set; see docs/development.md.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RealExtraMembersTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val control = System.getenv("NADI2_TEST_SERVER_CONTROL")

    /** Whether that server runs without the setting, where everything must be as it was. */
    private val off = System.getenv("NADI2_TEST_EXTRA_MEMBERS") == "off"
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    private val password = "test-${UUID.randomUUID()}"

    @BeforeTest
    fun setUp() {
        assumeTrue("NADI2_TEST_SERVER is not set", address != null && control != null)
        for (server in listOf(address, control)) check(URI(server).host == "127.0.0.1") { "Only a server on this computer" }
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ask(op: String, body: String): JsonObject = http.send(
        HttpRequest.newBuilder(URI("$control/$op")).POST(HttpRequest.BodyPublishers.ofString("{$body}")).build(), HttpResponse.BodyHandlers.ofString(),
    ).also { check(it.statusCode() == 200) { it.body() } }.let { Json.parseToJsonElement(it.body()).jsonObject }

    private inner class Person(val name: String, plan: String? = null) {
        val email = "${name.lowercase()}-${UUID.randomUUID().toString().take(8)}@example.test"
        val organization = ask("signup", """"name":"$name","email":"$email","password":"$password"${plan?.let { ""","plan":"$it"""" }.orEmpty()}""").getValue("organizationId").jsonPrimitive.content
        val session = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config(address!!)).also {
            runBlocking { assertTrue(it.signIn(email, password) is Nadi2Result.Success) }
        }

        fun people(): OrganizationPeople = runBlocking { assertIs<Nadi2Result.Success<OrganizationPeople>>(OrganizationsApi(session.appTransport(null)).people(organization)).value }

        /** What the billing holds: how many it bills, and each change of it. */
        fun billed(): Pair<Int, List<String>> = ask("seats", """"email":"$email"""").let { now ->
            assertEquals("active", now.getValue("status").jsonPrimitive.content)
            now.getValue("seats").jsonPrimitive.int to now.getValue("changes").jsonArray.map { one -> one.jsonObject.let { "${it["from"]} to ${it["to"]} ${it.getValue("proration").jsonPrimitive.content}" } }
        }

        fun members(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, dark: Boolean = true, test: ComposeUiTest.() -> Unit) {
            val signed = runBlocking { session.restore(); session.state.value as SessionState.SignedIn }
            val size = if (form == Nadi2FormFactor.DESKTOP) DpSize(1280.dp, 900.dp) else DpSize(402.dp, 874.dp)
            runDesktopComposeUiTest(size.width.value.toInt(), size.height.value.toInt()) {
                setContent { Nadi2Theme(darkTheme = dark, formFactor = form, reduceMotion = true) { Box(Modifier.requiredSize(size)) { HomeScreen(session, signed, initialDestination = Destination.SETTINGS) } } }
                until("People and sharing")
                press("People and sharing")
                until("Members")
                // The page still moves while it loads, and a press can miss.
                until("the members") { shows("Search members") || false.also { press("Members") } }
                until(name)
                test()
            }
        }

        /** Opens the link of an invitation, presses Join, and goes on with [test]. */
        fun join(url: String, test: ComposeUiTest.(joined: List<String>) -> Unit) {
            val joined = CopyOnWriteArrayList<String>()
            runDesktopComposeUiTest(900, 700) {
                setContent {
                    Nadi2Theme(darkTheme = true, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = true) {
                        JoinQuestion(InviteLinksApi(session.appTransport(null)), InviteLink.Organization(url.substringAfterLast('/')), onJoined = { joined += it }, onDismiss = {})
                    }
                }
                until("Join")
                press("Join")
                test(joined)
            }
        }
    }

    private fun ComposeUiTest.until(text: String) = until("\"$text\" shows") { shows(text) }

    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = runCatching { waitUntil(what, 20_000) { check() } }.onFailure { shot("failed") }.getOrThrow()

    private fun ComposeUiTest.remove(name: String) {
        onNodeWithContentDescription("More for $name").performClick()
        press("Remove from organization")
        until("Remove $name?")
    }

    private fun ComposeUiTest.invite(typed: String) {
        onNode(hasSetTextAction() and hasContentDescription("Email addresses")).performTextReplacement(typed)
        press("Invite")
    }

    @Test
    fun peopleAreInvitedJoinAndAreRemovedAndTheBillFollows() {
        assumeTrue("The setting is off", !off)
        val owner = Person("Aina", plan = "pro")
        val farah = Person("Farah")
        val kumar = Person("Kumar")
        assertEquals(1 to emptyList(), owner.billed())
        owner.members {
            until("$5 a month for each extra member, charged when they join. Guests are free.")
            assertTrue(shows("0 extra members") && shows("$0.00 a month") && shows("Included"))
            invite("${farah.email}, ${kumar.email}")
            until("Invite 2 people?")
            assertTrue(shows("If both join, 2 extra members") && shows("$10.00 a month"))
            shot("real-invite")
            press("Send invitations")
            until("$5.00 after joining")
            until(kumar.email)
        }
        assertEquals(1 to emptyList(), owner.billed(), "an invitation charges nothing")
        val links = owner.people().invitations.associate { it.email to checkNotNull(it.url) }

        farah.join(links.getValue(farah.email)) { joined -> until("joined") { joined.size == 1 } }
        assertEquals(2 to listOf("1 to 2 invoice_now"), owner.billed())

        // The card is declined: nobody joins, and the person is not told why.
        ask("charge", """"outcome":"declined"""")
        kumar.join(links.getValue(kumar.email)) { joined ->
            until("You can't join this organization right now. Ask its owner for help.")
            shot("real-needs-owner")
            assertFalse(shows("Try again") || shows("Join"))
            assertEquals(emptyList(), joined)
        }
        // The billing does not answer: trying again on the same page works, and charges once.
        ask("charge", """"outcome":"not_sent"""")
        kumar.join(links.getValue(kumar.email)) { joined ->
            until("Joining didn't finish. Try again in a few minutes.")
            shot("real-try-again")
            assertEquals(listOf("Aina", "Farah"), owner.people().members.map { it.name }.sorted())
            press("Try again")
            until("joined") { joined.size == 1 }
        }
        assertEquals(3 to listOf("1 to 2 invoice_now", "2 to 3 invoice_now"), owner.billed())

        owner.members {
            until("2 extra members")
            assertTrue(shows("$10.00 a month"))
            shot("real-members")
            remove("Farah")
            assertTrue(shows("1, $5.00 a month") && shows("The unused days come off your next bill."))
            shot("real-remove")
            press("Remove")
            until("1 extra member")
            assertFalse(shows(farah.email))
        }
        val (seats, changes) = owner.billed()
        assertEquals(2, seats)
        assertEquals("3 to 2 next_invoice", changes.last())

        owner.members(Nadi2FormFactor.TOUCH) {
            until("Kumar")
            shot("real-phone")
            for (hidden in listOf("Invite people", "1 extra member", "Monthly cost", "Included", "$5.00")) assertFalse(shows(hidden), hidden)
        }
    }

    @Test
    fun plansThatTakeNobodySaySo() {
        assumeTrue("The setting is off", !off)
        for ((store, said) in listOf(null to "Extra members are available on Pro and Max.", "app_store" to "Extra members aren't available on plans billed by Apple.", "google_play" to "Extra members aren't available on plans billed by Google.")) {
            val owner = Person("Aina")
            if (store != null) ask("store", """"email":"${owner.email}","store":"$store"""")
            owner.members {
                until(said)
                assertTrue(shows("Included"))
                shot("real-${store ?: "starter"}")
            }
        }
    }

    @Test
    fun withoutTheSettingNothingIsSaidOfIt() {
        assumeTrue("The setting is on", off)
        Person("Aina", plan = "pro").members {
            for (hidden in listOf("0 extra members", "Monthly cost", "Included", "$5 a month for each extra member, charged when they join. Guests are free.")) assertFalse(shows(hidden), hidden)
            shot("real-off")
        }
    }

    private fun ComposeUiTest.shot(name: String) {
        val folder = System.getenv("NADI2_TEST_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        val image = Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap())
        File(folder).mkdirs()
        File(folder, "$name.png").writeBytes(image.encodeToData()!!.bytes)
    }
}
