package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.files.Held
import com.nadi2.client.ui.files.MediaShelf
import com.nadi2.client.ui.files.freePixels
import com.nadi2.client.ui.files.pixelBytes
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** A picture of a page from its top. [cut] when the page goes on below it. */
@Immutable
class PagePreview(val image: ImageBitmap, val cut: Boolean)

/**
 * The picture a card needs, in the card's points: [width] wide, [visible] high in the card and at
 * most [tallest] high in all. The page is laid out [scale] times smaller than it was drawn for.
 */
@Immutable
data class PagePreviewSize(val width: Int, val visible: Int, val tallest: Int, val scale: Float, val density: Float) {
    /** The width the page is laid out at. */
    val pageWidth: Float get() = width / scale
}

/** Draws a page out of sight and takes its picture; null when that did not work. Call it on the main thread. */
fun interface PagePreviewRenderer {
    suspend fun render(html: String, size: PagePreviewSize): PagePreview?
}

/** Draws pages in the platform's hidden web views; null where pages have no preview and their card is one line. */
@Composable
fun rememberPagePreviewRenderer(): PagePreviewRenderer? {
    val webs = rememberHiddenWebs() ?: return null
    return remember(webs) {
        PagePreviewRenderer { html, size ->
            webs.open(measured(html), size.pageWidth, size.visible / size.scale, size.density) { takePreview(it, size) }
        }
    }
}

/** The pictures of the pages in the chats, drawn when their cards show and the latest of them kept. Main thread only. */
@Stable
class PagePreviews(private val reads: PageReads, private val renderer: PagePreviewRenderer) {
    private data class Key(val spaceId: String?, val pageId: String, val version: Int, val size: PagePreviewSize)

    // Slow to draw again, so the latest stay while none shows.
    private val kept = MediaShelf<Key, PagePreview>(KEPT_BYTES, stays = true, mostSpare = KEPT_PREVIEWS, bytesOf = { it.image.pixelBytes }, free = { freePixels(it.image) })
    private val drawing = Semaphore(DRAWN_AT_ONCE)

    /** The picture if it is there, held for the caller. */
    internal fun kept(request: PageRequest, version: Int, size: PagePreviewSize): Held<PagePreview>? = kept.hold(Key(request.spaceId, request.pageId, version, size))

    internal fun isKept(request: PageRequest, version: Int, size: PagePreviewSize): Boolean = kept(request, version, size)?.letGo() != null

    /** The picture, drawn when it is not there, held for the caller. */
    internal suspend fun preview(request: PageRequest, version: Int, size: PagePreviewSize): Held<PagePreview>? {
        kept(request, version, size)?.let { return it }
        val page = (reads.read(request, version) as? Nadi2Result.Success)?.value ?: return null
        return drawing.withPermit {
            kept(request, version, size) ?: renderer.render(page.html, size)?.let { kept.put(Key(request.spaceId, request.pageId, version, size), it) }
        }
    }

    private companion object {
        const val DRAWN_AT_ONCE = 2
        const val KEPT_PREVIEWS = 24
        const val KEPT_BYTES = 40_000_000L
    }
}

/** The previews of the pages in one chat, whose space they are read in. */
@Stable
class ChatPagePreviews(private val all: PagePreviews, private val spaceId: String?) {
    internal fun kept(page: MessagePart.Page, size: PagePreviewSize): Held<PagePreview>? = all.kept(request(page), page.version, size)

    internal fun isKept(page: MessagePart.Page, size: PagePreviewSize): Boolean = all.isKept(request(page), page.version, size)

    internal suspend fun preview(page: MessagePart.Page, size: PagePreviewSize): Held<PagePreview>? = all.preview(request(page), page.version, size)

    private fun request(page: MessagePart.Page) = PageRequest(page.pageId, page.title, spaceId)
}

/** Every chat's previews, kept while signed in. */
internal val LocalAllPagePreviews = staticCompositionLocalOf<PagePreviews?> { null }

/** The open chat's previews; null where a page's card is one line. */
val LocalPagePreviews = staticCompositionLocalOf<ChatPagePreviews?> { null }

/** Waits until the page in [web], opened at the card's visible height, has drawn, then takes its picture. */
internal suspend fun takePreview(web: PreviewWeb, size: PagePreviewSize): PagePreview? {
    suspend fun height() = measuredHeight(web.title())
    var page = withTimeoutOrNull(LOAD_MS) {
        var first = height()
        while (first == null) {
            delay(POLL_MS)
            first = height()
        }
        first
    } ?: return null
    // Pictures and charts can still move the page: wait until its height rests.
    withTimeoutOrNull(SETTLE_MS) {
        var same = 0
        while (same < RESTED_POLLS) {
            delay(POLL_MS)
            val now = height() ?: page
            same = if (now == page) same + 1 else 0
            page = now
        }
    }
    val high = (page * size.scale).coerceIn(size.visible.toFloat(), size.tallest.toFloat())
    if (high > size.visible) {
        web.resize(size.pageWidth, high / size.scale)
        delay(RESIZED_MS)
    }
    return web.picture(size.scale)?.let { PagePreview(it, cut = (page * size.scale).roundToInt() > high.roundToInt() + 1) }
}

private const val LOAD_MS = 10_000L
private const val SETTLE_MS = 2_000L
internal const val RESIZED_MS = 200L
private const val POLL_MS = 60L
private const val RESTED_POLLS = 4

private const val HEIGHT_TITLE = "nadi2-preview-height:"

/** The height [measured] wrote in a document's [title]. */
internal fun measuredHeight(title: String?): Float? =
    title?.takeIf { it.startsWith(HEIGHT_TITLE) }?.removePrefix(HEIGHT_TITLE)?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0 }

private val DOCTYPE = Regex("""^\s*<!doctype[^>]*>""", RegexOption.IGNORE_CASE)

/**
 * [html] with a script that writes the page's height in the document's title, which every web view
 * can read. The server's document holds the page in a frame, which posts `nadi2-page:height`; a
 * document without one, or one that stays silent, is measured itself.
 */
internal fun measured(html: String): String {
    val start = DOCTYPE.find(html)?.value.orEmpty()
    return start + MEASURE + html.substring(start.length)
}

private const val MEASURE = """<script>(() => {
  let said = false;
  const say = (height) => {
    if (typeof height !== "number" || !(height > 0)) return;
    said = true;
    document.title = "$HEIGHT_TITLE" + Math.ceil(height);
  };
  const own = () => say(document.documentElement.scrollHeight);
  addEventListener("message", (event) => {
    if (event.source !== window && event.data?.type === "nadi2-page:height") say(event.data.scrollHeight ?? event.data.height);
  });
  addEventListener("load", () => {
    if (document.querySelector("iframe")) return setTimeout(() => said || own(), 3000);
    own();
    new ResizeObserver(own).observe(document.documentElement);
  });
})()</script>"""
