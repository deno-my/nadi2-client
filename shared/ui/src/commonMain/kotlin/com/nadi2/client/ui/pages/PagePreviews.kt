package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.PagesApi
import com.nadi2.client.data.thread.MessagePart
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.plus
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

/** Draws a page out of sight and takes its picture, once [boards] has answered it; null when that did not work. Call it on the main thread. */
fun interface PagePreviewRenderer {
    suspend fun render(html: String, size: PagePreviewSize, boards: PageBoards?): PagePreview?
}

/** Draws pages in the platform's hidden web views; null where pages have no preview and their card is one line. */
@Composable
fun rememberPagePreviewRenderer(): PagePreviewRenderer? {
    val webs = rememberHiddenWebs() ?: return null
    return remember(webs) {
        PagePreviewRenderer { html, size, boards ->
            webs.open(measured(html), size.pageWidth, size.visible / size.scale, size.density, boards?.bridge) { web ->
                takePreview(web, size) { boards != null && boards.records.waiting > 0 }
            }
        }
    }
}

/** The pictures of the pages in the chats, drawn when their cards show and the latest of them kept. Main thread only. */
@Stable
class PagePreviews(
    private val reads: PageReads,
    private val clock: TimeSource = TimeSource.Monotonic,
    /** Reads the boards in the pages of a Space; null where the server cannot. */
    private val boardsIn: (spaceId: String?) -> PagesApi? = { null },
    private val renderer: PagePreviewRenderer,
) {
    private data class Key(val spaceId: String?, val pageId: String, val version: Int, val size: PagePreviewSize)

    /** A picture of boards says when it was taken, as it is soon out of date. */
    private class Kept(val preview: PagePreview, val at: TimeMark?)

    private val kept = LinkedHashMap<Key, Kept>()
    private val drawing = Semaphore(DRAWN_AT_ONCE)

    internal fun kept(request: PageRequest, version: Int, size: PagePreviewSize): PagePreview? {
        val key = Key(request.spaceId, request.pageId, version, size)
        // Last again, as the first goes first.
        return kept.remove(key)?.also { kept[key] = it }?.preview
    }

    /** The kept picture, unless its boards are to be read again. */
    private fun current(key: Key): PagePreview? = kept[key]?.takeIf { it.at == null || it.at.elapsedNow() < BOARDS_KEPT_FOR }?.preview

    internal suspend fun preview(request: PageRequest, version: Int, size: PagePreviewSize): PagePreview? {
        val key = Key(request.spaceId, request.pageId, version, size)
        current(key)?.let { return it }
        val page = (reads.read(request, version) as? Nadi2Result.Success)?.value ?: return null
        return drawing.withPermit {
            current(key) ?: coroutineScope {
                val life = Job(coroutineContext[Job])
                try {
                    // Nobody is in the picture to change anything, so its boards are only read.
                    val boards = boardsIn(request.spaceId)?.let { PageBoards(it, page.id, this + life, changes = null) }
                    val document = page.document?.let { boards?.document(it) }
                    renderer.render(document ?: page.html, size, boards.takeIf { document != null })?.also { keep(key, Kept(it, if (boards?.records?.asked == true) clock.markNow() else null)) }
                } finally {
                    life.cancel()
                }
            }
        }
    }

    private fun keep(key: Key, preview: Kept) {
        kept.remove(key)
        kept[key] = preview
        while (kept.size > KEPT_PREVIEWS || (kept.size > 1 && kept.values.sumOf { it.preview.bytes } > KEPT_BYTES)) kept.remove(kept.keys.first())
    }

    private val PagePreview.bytes: Long get() = image.width.toLong() * image.height * 4

    private companion object {
        val BOARDS_KEPT_FOR = 10.seconds
        const val DRAWN_AT_ONCE = 2
        const val KEPT_PREVIEWS = 24
        const val KEPT_BYTES = 100_000_000L
    }
}

/** The previews of the pages in one chat, whose space they are read in. */
@Stable
class ChatPagePreviews(private val all: PagePreviews, private val spaceId: String?) {
    internal fun kept(page: MessagePart.Page, size: PagePreviewSize): PagePreview? = all.kept(request(page), page.version, size)

    internal suspend fun preview(page: MessagePart.Page, size: PagePreviewSize): PagePreview? = all.preview(request(page), page.version, size)

    private fun request(page: MessagePart.Page) = PageRequest(page.pageId, page.title, spaceId)
}

/** Every chat's previews, kept while signed in. */
internal val LocalAllPagePreviews = staticCompositionLocalOf<PagePreviews?> { null }

/** The open chat's previews; null where a page's card is one line. */
val LocalPagePreviews = staticCompositionLocalOf<ChatPagePreviews?> { null }

/** Waits until the page in [web], opened at the card's visible height, has drawn and is not [waiting] for its boards, then takes its picture. */
internal suspend fun takePreview(web: PreviewWeb, size: PagePreviewSize, waiting: () -> Boolean = { false }): PagePreview? {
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
    suspend fun rest() = withTimeoutOrNull(SETTLE_MS) {
        var same = 0
        while (same < RESTED_POLLS) {
            delay(POLL_MS)
            val now = height() ?: page
            same = if (now == page) same + 1 else 0
            page = now
        }
    }
    rest()
    // One board can lead to another.
    withTimeoutOrNull(LOAD_MS) {
        while (waiting()) {
            while (waiting()) delay(POLL_MS)
            rest()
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
