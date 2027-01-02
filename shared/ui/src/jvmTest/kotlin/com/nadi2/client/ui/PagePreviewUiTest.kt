package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.PagesApi
import com.nadi2.client.data.pages.SavedPage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.pages.ChatPagePreviews
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.pages.LocalPagePreviews
import com.nadi2.client.ui.pages.PagePreview
import com.nadi2.client.ui.pages.PagePreviewRenderer
import com.nadi2.client.ui.pages.PagePreviewSize
import com.nadi2.client.ui.pages.PagePreviews
import com.nadi2.client.ui.pages.PageReads
import com.nadi2.client.ui.pages.PreviewWeb
import com.nadi2.client.ui.pages.takePreview
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalTestApi::class)
class PagePreviewUiTest {
    private val size = PagePreviewSize(width = 560, visible = 294, tallest = 1200, scale = 0.75f, density = 1f)
    private val drawn = mutableListOf<PagePreviewSize>()

    /** Red for the first 294 points, then blue. */
    private fun picture(width: Int, height: Int) = ImageBitmap(width, height).also {
        val canvas = Canvas(it)
        canvas.drawRect(0f, 0f, width.toFloat(), 294f, Paint().apply { color = Color.Red })
        canvas.drawRect(0f, 294f, width.toFloat(), height.toFloat(), Paint().apply { color = Color.Blue })
    }

    /** Made without Compose's own graphics, which only its UI tests start. */
    private fun blank(width: Int, height: Int) = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).toComposeImageBitmap()

    private fun previews(read: Nadi2Result<SavedPage> = Nadi2Result.Success(SavedPage("p1", "Weekly plan", "<p>Hi</p>")), renderer: PagePreviewRenderer) =
        ChatPagePreviews(PagePreviews(PageReads { read }) { html, size, boards -> drawn += size; renderer.render(html, size, boards) }, "s1")

    private fun ComposeUiTest.card(previews: ChatPagePreviews, desktop: Boolean = true, width: Dp = 720.dp, open: (String) -> Unit = {}) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = if (desktop) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH, reduceMotion = true) {
            CompositionLocalProvider(LocalOpenPage provides { id, _ -> open(id) }, LocalPagePreviews provides previews) {
                Box(Modifier.width(width).testTag("chat")) { BotParts(listOf(MessagePart.Page("p1", "Weekly plan", 2))) }
            }
        }
    }

    @Test
    fun theCardKeepsItsSizeWhileItsPageLoadsAndOpensIt() = runComposeUiTest {
        val answer = CompletableDeferred<PagePreview?>()
        val opened = mutableListOf<String>()
        card(previews { _, _, _ -> answer.await() }) { opened += it }
        val card = onNode(hasClickAction())
        fun sized() = card.assertWidthIsEqualTo(560.dp).assertHeightIsEqualTo(354.dp)
        sized()
        onNodeWithText("This page couldn't load").assertDoesNotExist()
        answer.complete(PagePreview(picture(560, 1200), cut = false))
        waitForIdle()
        sized()
        assertEquals(Color.Red, card.captureToImage().toPixelMap()[280, 100])
        card.performClick()
        assertEquals(listOf("p1"), opened)
        assertEquals(listOf(size), drawn)
    }

    @Test
    fun theWheelScrollsThePageInTheCardOnAComputer() = runComposeUiTest {
        card(previews { _, _, _ -> PagePreview(picture(560, 1200), cut = false) })
        waitForIdle()
        val card = onNode(hasClickAction())
        card.performMouseInput {
            moveTo(center)
            repeat(40) { scroll(10f, ScrollWheel.Vertical) }
        }
        waitForIdle()
        // At the page's end there is no fade, so its last line is as drawn.
        assertEquals(Color.Blue, card.captureToImage().toPixelMap()[280, 290])
    }

    @Test
    fun aPhonesCardTakesTheColumnsWidthAndDoesNotScroll() = runComposeUiTest {
        card(previews { _, size, _ -> PagePreview(picture(size.width, 1200), cut = true) }, desktop = false, width = 350.dp)
        waitForIdle()
        val card = onNode(hasClickAction())
        card.assertWidthIsEqualTo(350.dp).assertHeightIsEqualTo(248.dp)
        card.performMouseInput {
            moveTo(center)
            repeat(40) { scroll(10f, ScrollWheel.Vertical) }
        }
        waitForIdle()
        assertEquals(Color.Red, card.captureToImage().toPixelMap()[175, 60])
        assertEquals(listOf(PagePreviewSize(350, 184, 184, 0.6f, 1f)), drawn)
    }

    @Test
    fun aPageThatCannotBeReadSaysSoAndStillOpens() = runComposeUiTest {
        val opened = mutableListOf<String>()
        card(previews(Nadi2Result.Failure(Nadi2Error.Network("down"))) { _, _, _ -> null }) { opened += it }
        waitForIdle()
        onNodeWithText("This page couldn't load", substring = true).assertExists().performClick()
        assertEquals(listOf("p1"), opened)
        assertTrue(drawn.isEmpty())
    }

    @Test
    fun aPictureIsDrawnOnceForEachVersionAndWidth() = runTest {
        val previews = previews { _, size, _ -> PagePreview(blank(size.width, 10), cut = false) }
        val page = MessagePart.Page("p1", "Weekly plan", 1)
        assertNull(previews.kept(page, size))
        val first = assertNotNull(previews.preview(page, size))
        assertEquals(first, previews.preview(page, size))
        assertEquals(first, previews.kept(page, size))
        previews.preview(page.copy(version = 2), size)
        previews.preview(page, size.copy(width = 400))
        assertEquals(3, drawn.size)
    }

    @Test
    fun onlyTheLatestPicturesAreKept() = runTest {
        val previews = previews { _, _, _ -> PagePreview(blank(10, 10), cut = false) }
        for (n in 1..25) previews.preview(MessagePart.Page("p$n", ""), size)
        assertNull(previews.kept(MessagePart.Page("p1", ""), size))
        assertNotNull(previews.kept(MessagePart.Page("p2", ""), size))
        // Two of these are over the 100 MB kept in all.
        val large = previews { _, _, _ -> PagePreview(blank(4000, 4000), cut = false) }
        for (n in 1..2) large.preview(MessagePart.Page("p$n", ""), size)
        assertNull(large.kept(MessagePart.Page("p1", ""), size))
        assertNotNull(large.kept(MessagePart.Page("p2", ""), size))
    }

    private inner class FakeWeb(private val titles: List<String?>) : PreviewWeb {
        private var asked = 0
        var height: Float? = null

        override suspend fun title() = titles[minOf(asked++, titles.lastIndex)]

        override fun resize(width: Float, height: Float) {
            this.height = height
        }

        override suspend fun picture(scale: Float) = blank(1, 1)
    }

    @Test
    fun thePictureWaitsForThePagesHeightToRest() = runTest {
        val web = FakeWeb(listOf(null, "", "Weekly plan", "nadi2-preview-height:500", "nadi2-preview-height:900"))
        val preview = assertNotNull(takePreview(web, size))
        assertEquals(900f, web.height)
        assertFalse(preview.cut)
    }

    @Test
    fun aLongPageIsCutAndAShortOneIsNotMadeTaller() = runTest {
        val long = FakeWeb(listOf("nadi2-preview-height:9000"))
        assertTrue(assertNotNull(takePreview(long, size)).cut)
        assertEquals(1600f, long.height)
        val short = FakeWeb(listOf("nadi2-preview-height:392"))
        assertFalse(assertNotNull(takePreview(short, size)).cut)
        assertNull(short.height)
    }

    @Test
    fun thePictureWaitsForTheBoardsOfThePage() = runTest {
        var asks = 0
        val web = FakeWeb(listOf("nadi2-preview-height:500"))
        // One board is read, and leads to another.
        assertNotNull(takePreview(web, size) { ++asks; testScheduler.currentTime < 3_000 || testScheduler.currentTime in 3_100..5_000 })
        assertTrue(testScheduler.currentTime in 5_000..6_000, "${testScheduler.currentTime}")
        assertNotNull(takePreview(web, size) { true }, "a board that never comes is left out")
    }

    private val document = "<!DOCTYPE html><html><head></head><body></body></html>"

    private fun transport(answer: (String) -> Pair<Int, String>, asked: MutableList<String>) = AppApiTransport(
        Nadi2Config("https://example.test"), { "t" }, { "s1" },
        engine = MockEngine { request ->
            asked += "${request.method.value} ${request.headers["x-nadi2-space-id"]} ${request.url.encodedPath}?${request.url.encodedQuery}"
            val (status, body) = answer(request.url.encodedPath)
            respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
        },
    )

    @Test
    fun aPreviewReadsItsBoardsAndChangesNothing() = runTest {
        val asked = mutableListOf<String>()
        val told = mutableListOf<String>()
        var drawn = 0
        val clock = TestTimeSource()
        val page = SavedPage("p1", "Deals", "<p>whole</p>", document = document)
        val previews = ChatPagePreviews(
            PagePreviews(PageReads { Nadi2Result.Success(page) }, clock, { space -> PagesApi(transport({ 200 to """{"records":[]}""" }, asked)).takeIf { space == "s1" } }) { html, _, boards ->
                drawn++
                assertTrue("data-lists" in html)
                val pass = html.substringAfter("const pass = \"").substringBefore("\"")
                val showing = boards!!.bridge.showing { told += it.envelope }
                showing.hear("""{"pass":"$pass","type":"nadi2-page:list","id":"1","source":"deals","read":{},"gesture":null}""")
                showing.hear("""{"pass":"$pass","type":"nadi2-page:list","id":"2","source":"deals","change":{"kind":"delete","recordId":"r"},"gesture":1}""")
                while (boards.records.waiting > 0) delay(10)
                showing.gone()
                PagePreview(blank(10, 10), cut = false)
            },
            "s1",
        )
        val card = MessagePart.Page("p1", "Deals")
        assertNotNull(previews.preview(card, size))
        assertEquals(listOf("GET s1 /api/app/pages/p1/records?sourceId=deals"), asked, "no change, and no stream")
        assertEquals(listOf(""""id":"2","ok":false,"error":"failed"""", """"id":"1","ok":true,"result":{"records":[]}"""), told.map { it.substringAfter("list-answer\",").removeSuffix("}}") })
        previews.preview(card, size)
        assertEquals(1, drawn)
        clock += 11.seconds
        assertNotNull(previews.kept(card, size), "the old picture stands until the new one is there")
        previews.preview(card, size)
        assertEquals(2, drawn, "its records may have changed")
    }

    @Test
    fun aPageThatNeverDrawsHasNoPicture() = runTest { assertNull(takePreview(FakeWeb(listOf(null)), size)) }
}
