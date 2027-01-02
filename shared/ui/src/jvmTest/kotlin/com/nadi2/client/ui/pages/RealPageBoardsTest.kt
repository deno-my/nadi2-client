package com.nadi2.client.ui.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.pages.PagesApi
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Locale
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Image as SkiaImage
import org.junit.Assume.assumeTrue

/**
 * A page that shows a board, against a real server that runs on this computer: the server's own page in
 * WebKit, in the whole app. Skipped unless NADI2_TEST_SERVER and NADI2_TEST_SERVER_CONTROL are set; see docs/development.md.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RealPageBoardsTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val control = System.getenv("NADI2_TEST_SERVER_CONTROL")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val locale = Locale.getDefault()

    @BeforeTest
    fun setUp() {
        assumeTrue("NADI2_TEST_SERVER is not set", !address.isNullOrBlank() && !control.isNullOrBlank())
        assumeTrue("there is no WebKit here", PageWebKitTest.program != null)
        for (server in listOf(address!!, control!!)) check(URI(server).host == "127.0.0.1") { "Only a server on this computer" }
        Dispatchers.setMain(Dispatchers.Unconfined)
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        Locale.setDefault(locale)
        Dispatchers.resetMain()
    }

    private fun <T> Nadi2Result<T>.value(): T = when (this) {
        is Nadi2Result.Success -> value
        is Nadi2Result.Failure -> error("The server refused: $error")
    }

    private fun tell(what: String, body: String = "{}"): JsonObject {
        val answer = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI("$control/$what")).POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString())
        check(answer.statusCode() == 200) { answer.body() }
        return Json.parseToJsonElement(answer.body()).jsonObject
    }

    private fun streams() = tell("streams").let { it.getValue("open").jsonPrimitive.int to it.getValue("opened").jsonPrimitive.int }

    private fun rows(board: String, which: String = "records") = tell("rows", """{"collectionId":"$board"}""").getValue(which).jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }

    private val fields = """[{"id":"name","name":"Customer","type":"text","primary":true},{"id":"amount","name":"Amount","type":"number"},
        {"id":"stage","name":"Stage","type":"select","options":[{"id":"lead","label":"Lead"},{"id":"talks","label":"Talks"},{"id":"won","label":"Won"}]},
        {"id":"called","name":"Called","type":"boolean"}]"""

    private val body = """export default function Deals() {
        const deals = useCollection("board");
        return <Page title="Deals"><Section heading="All deals"><RecordTable list={deals} /></Section><Section heading="By stage"><RecordBoard list={deals} groupBy="stage" fields={["amount"]} /></Section></Page>;
    }"""

    private inner class Person(name: String) {
        val email = "${name.lowercase()}-${UUID.randomUUID()}@example.test"
        private val password = "test-${UUID.randomUUID()}"
        val session = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config(address!!))

        init {
            runBlocking { session.signUp(name, email, password).value() }
            tell("verify", """{"email":"$email"}""")
        }

        val space = ChatListStore({ space -> session.appTransport { space } }, scope).let { store ->
            runBlocking { store.refresh() }
            store.state.value.list.spaces.single { it.isDefault }.spaceId
        }

        fun bot(name: String) = runBlocking { AppApiBotRepository(session.appTransport { space }).create(NewBot(name, "#A97EFE")).value().id }

        fun pages() = PagesApi(session.appTransport { space })

        /** Has the control program save a board and a page over it, as a bot would: the page's id, and the board's. */
        fun board(bot: String, title: String, records: List<String>, body: String, viewer: String? = null, allow: String = """["create","update","delete"]"""): Pair<String, String> {
            val said = """{"email":"$email","spaceId":"$space","botId":"$bot","title":"$title","name":"$title","fields":$fields,"records":$records,"allow":$allow,"body":${JsonPrimitive(body)},"viewer":${viewer?.let { "\"$it\"" }}}"""
            return tell("board", said).let { it.getValue("pageId").jsonPrimitive.content to it.getValue("collectionId").jsonPrimitive.content }
        }
    }

    private fun deal(name: String, amount: Int, stage: String, called: Boolean = false) = """{"name":"$name","amount":$amount,"stage":"$stage","called":$called}"""

    private val deals = listOf(deal("Kedai Kopi Aman", 1200, "lead"), deal("Studio Melur", 3400, "talks", true), deal("Bengkel Jaya", 800, "won", true), deal("Roti Canai House", 560, "lead"))

    /** The app on a screen, and the page in it as WebKit draws it. */
    private inner class Screen(val test: ComposeUiTest, private val shots: String) {
        var web: OffscreenWeb? = null

        /** How many pictures were taken for the cards in the chat. */
        var previews = 0
        private var picture: ImageBitmap? by mutableStateOf(null)
        private val life = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        }

        fun front(shown: Boolean) = test.runOnIdle { life.lifecycle.currentState = if (shown) Lifecycle.State.RESUMED else Lifecycle.State.CREATED }

        private val hidden = object : HiddenWebs {
            override suspend fun <T> open(html: String, width: Float, height: Float, density: Float, talk: WebTalk?, work: suspend (PreviewWeb) -> T): T? =
                OffscreenWeb(PageWebKitTest.program!!, html, talk, width, height).use { web ->
                    // A page in a window that is never shown says its height only after a timer of three seconds,
                    // which takes far longer on a busy Mac. The time the app gives a page starts after that.
                    val end = System.nanoTime() + 60_000_000_000
                    while (web.ask("title").isEmpty() && System.nanoTime() < end) {
                        web.hear()
                        Thread.sleep(60)
                    }
                    work(object : PreviewWeb {
                        override suspend fun title(): String? {
                            web.hear()
                            return web.ask("title")
                        }

                        override fun resize(width: Float, height: Float) = web.resize(width, height)

                        override suspend fun picture(scale: Float) = web.picture(scale).also { previews++ }
                    })
                }
        }

        fun open(person: Person, bot: String, size: DpSize, form: Nadi2FormFactor) = test.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2f), LocalLifecycleOwner provides life, LocalHiddenWebs provides hidden,
                LocalPageWeb provides { html, modifier, bridge, _ -> Page(html, modifier, bridge) },
            ) {
                Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
                    Box(Modifier.requiredSize(size)) { HomeScreen(person.session, person.session.state.value as SessionState.SignedIn, start = HomeStart(chatWithBot = bot)) }
                }
            }
        }

        @Composable
        private fun Page(html: String, modifier: Modifier, bridge: WebTalk?) = BoxWithConstraints(modifier) {
            DisposableEffect(html, bridge) {
                val here = OffscreenWeb(PageWebKitTest.program!!, html, bridge, maxWidth.value, maxHeight.value)
                web = here
                onDispose {
                    web = null
                    picture = null
                    here.close()
                }
            }
            // The pane is still opening when the page comes.
            SideEffect { web?.resize(maxWidth.value, maxHeight.value) }
            picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        }

        fun until(what: String, check: () -> Boolean) {
            val end = System.nanoTime() + 20_000_000_000
            while (!check()) {
                if (System.nanoTime() > end) {
                    shot("failed")
                    error("$what: still not so. The page has: ${web?.inside("document.body.innerText")}")
                }
                test.runOnIdle { web?.hear() }
                // The app's clock stands still in a test, and the page's does not.
                Thread.sleep(50)
                test.mainClock.advanceTimeBy(50)
                test.waitForIdle()
            }
        }

        /** The words of the page. */
        fun words() = web?.inside("document.body.innerText").orEmpty()

        fun see(text: String) = until("the page has \"$text\"") { text in words() }
        fun seeGone(text: String) = until("the page has no \"$text\"") { text !in words() }

        /** Presses the middle of what [find] gives in the page, with the mouse. */
        fun press(find: String) {
            until("$find is there") { web?.inside("String(!!($find))") == "true" }
            val (x, y) = web!!.inside("(() => { const e = $find; e.scrollIntoView({ block: 'nearest' }); const r = e.getBoundingClientRect(); return [(r.left + r.right) / 2, (r.top + r.bottom) / 2].join(' ') })()").split(' ')
            web!!.ask("click $x $y")
            test.runOnIdle { web?.hear() }
        }

        fun button(name: String) = "[...document.querySelectorAll('button')].filter((b) => b.textContent.trim() === '$name').at(-1)"

        fun write(field: String, text: String) {
            press("[...document.querySelectorAll('dialog label')].find((l) => l.textContent.trim() === '$field')?.control")
            web!!.inside("(() => { document.activeElement.select?.(); return document.execCommand('insertText', false, '$text') })()")
        }

        fun shot(name: String) {
            val folder = System.getenv("NADI2_TEST_SHOTS")?.takeIf { it.isNotBlank() } ?: return
            Thread.sleep(500)
            test.runOnIdle { picture = web?.picture() }
            test.waitForIdle()
            val image = SkiaImage.makeFromBitmap(test.onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap())
            File(folder).mkdirs()
            File(folder, "$shots-$name.png").writeBytes(image.encodeToData()!!.bytes)
        }

        fun pressInApp(words: String) {
            val button = (hasText(words, substring = true) or hasContentDescription(words, substring = true)) and hasClickAction()
            until("\"$words\" can be pressed") { test.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
            test.onAllNodes(button).onLast().performClick()
        }
    }

    private fun screen(shots: String, size: DpSize, test: Screen.() -> Unit) =
        runDesktopComposeUiTest(size.width.value.toInt() * 2, size.height.value.toInt() * 2) { Screen(this, shots).test() }

    private fun works(shots: String, size: DpSize, form: Nadi2FormFactor) {
        val aina = Person("Aina")
        val bot = aina.bot("Sales helper")
        val (page, board) = aina.board(bot, "Deals", deals, body)
        val before = streams().second
        screen(shots, size) {
            open(aina, bot, size, form)
            until("the card has its picture") { previews > 0 }
            shot("1-chat-preview")
            assertEquals(before, streams().second, "a preview follows nothing")
            pressInApp("Deals")
            until("the page opens") { web != null }
            see("Kedai Kopi Aman")
            see("Bengkel Jaya")
            until("its board is followed") { streams() == 1 to before + 1 }
            shot("2-table")

            // Add one.
            press("[...document.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Add')")
            write("Customer", "Warung Pak Din")
            write("Amount", "950")
            shot("3-form")
            press(button("Add"))
            until("the server has it") { "Warung Pak Din" in rows(board) }
            see("Warung Pak Din")
            assertEquals(1, rows(board).count { it == "Warung Pak Din" })
            until("the form closes") { web!!.inside("String(!!document.querySelector('dialog[open]'))") == "false" }
            shot("4-added")

            // Edit it, delete it, and take that back.
            press("[...document.querySelectorAll('td')].find((c) => c.textContent === 'Warung Pak Din')?.closest('tr')?.querySelector('button, td')")
            write("Customer", "Warung Pak Din 2")
            press(button("Save"))
            until("the server has the new name") { "Warung Pak Din 2" in rows(board) }
            press("[...document.querySelectorAll('td')].find((c) => c.textContent === 'Warung Pak Din 2')?.closest('tr')?.querySelector('button, td')")
            press(button("Delete"))
            until("the server has deleted it") { rows(board, "deleted") == listOf("Warung Pak Din 2") }
            press(button("Undo"))
            until("the server has it back") { "Warung Pak Din 2" in rows(board) }
            see("Warung Pak Din 2")

            web!!.inside("(() => { [...document.querySelectorAll('h2,h3')].find((h) => h.textContent === 'By stage').scrollIntoView(); return 1 })()")
            shot("5-kanban")

            // Another of this person's devices adds one while the page shows.
            fun elsewhere(name: String) = runBlocking {
                aina.pages().changeRecord(page, "board", Json.parseToJsonElement("""{"kind":"create","clientNonce":"${UUID.randomUUID()}","values":{"name":"$name","stage":"won"}}""").jsonObject).value()
            }
            elsewhere("Added on the phone")
            see("Added on the phone")

            // In the background nothing is open. It catches up when it shows again.
            front(false)
            until("the stream ends") { streams().first == 0 }
            elsewhere("Added meanwhile")
            Thread.sleep(1_000)
            test.runOnIdle { web?.hear() }
            assertTrue("Added meanwhile" !in words())
            front(true)
            see("Added meanwhile")
            pressInApp("Close page")
            until("the page closes and its stream with it") { web == null && streams().first == 0 }
        }
    }

    @Test
    fun aBoardInAPageIsReadAndChangedOnAMac() = works("mac", DpSize(1280.dp, 832.dp), Nadi2FormFactor.DESKTOP)

    @Test
    fun aBoardInAPageIsReadAndChangedOnAPhone() = works("iphone", DpSize(393.dp, 852.dp), Nadi2FormFactor.TOUCH)

    @Test
    fun aLongBoardIsReadToItsEndAndWhoMayOnlyLookChangesNothing() {
        val farid = Person("Farid")
        val aina = Person("Aina")
        val bot = aina.bot("Sales helper")
        val many = "export default function Long() { const list = useCollection(\"board\"); return <Page title=\"Long\"><p>{list.status === \"ready\" ? `Rows: \${list.records.length}` : \"Wait\"}</p></Page>; }"
        val (long, _) = aina.board(bot, "Long", List(1_200) { deal("Deal ${it + 1}", it, "lead") }, many)
        val first = runBlocking { aina.pages().records(long, "board", null).value() }
        val next = first.getValue("nextCursor").jsonPrimitive.content
        assertTrue(first.getValue("records").jsonArray.size < 1_200)
        fun ids(read: JsonObject) = read.getValue("records").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }.toSet()
        assertEquals(emptySet(), ids(first) intersect ids(runBlocking { aina.pages().records(long, "board", next).value() }))
        screen("long", DpSize(1280.dp, 832.dp)) {
            open(aina, bot, DpSize(1280.dp, 832.dp), Nadi2FormFactor.DESKTOP)
            pressInApp("Long")
            see("Rows: 1200")
        }

        val (shared, board) = aina.board(bot, "Deals", deals, body, viewer = farid.email)
        runBlocking {
            val read = farid.pages().records(shared, "board", null).value()
            assertEquals(4, read.getValue("records").jsonArray.size)
            assertEquals(0, read.getValue("can").jsonArray.size)
            val add = Json.parseToJsonElement("""{"kind":"create","clientNonce":"the-same-nonce","values":{"name":"Once"}}""").jsonObject
            val refused = assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(farid.pages().changeRecord(shared, "board", add)).error)
            assertEquals(403, refused.status)
            println("A viewer is told: ${refused.message}")
            // The same press sent twice is one record.
            assertEquals(aina.pages().changeRecord(shared, "board", add).value(), aina.pages().changeRecord(shared, "board", add).value())
            assertEquals(1, rows(board).count { it == "Once" })
            assertIs<Nadi2Result.Failure>(aina.pages().records(shared, "other", null), "a source the page does not have")
            assertIs<Nadi2Result.Failure>(farid.pages().records(long, "board", null), "a page that is not shared")
        }
    }
}
