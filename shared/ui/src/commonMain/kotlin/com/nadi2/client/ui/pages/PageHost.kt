package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.SavedPage

/** A page asked for from a chat: where it is, and the name its card carries. */
@Immutable
data class PageRequest(
    val pageId: String,
    val title: String,
    val spaceId: String?,
    /** Someone else's page, shared with the person, and their name. */
    val shared: Boolean = false,
    val owner: String? = null,
)

/** What is open from the page's bar. */
internal enum class PagePanelPart { SHARE, COMMENTS }

/** Holds the page that is open, if any, beside the chat or ([fullSize]) over the whole window. */
@Stable
class PageHost(private val reads: PageReads) {
    constructor(read: suspend (PageRequest) -> Nadi2Result<SavedPage>) : this(PageReads(fetch = read))

    var request: PageRequest? by mutableStateOf(null)
        private set

    var fullSize: Boolean by mutableStateOf(false)

    /** What was read of [request]; null while it is on its way. */
    var page: Nadi2Result<SavedPage>? by mutableStateOf(null)
        private set

    /** Prints the page that shows; null while none does, and where it cannot be printed. */
    var paper: PagePaper? by mutableStateOf(null)

    /** What more pages can do; null while the server's routes are not known. */
    internal var desk: PageDesk? by mutableStateOf(null)
        private set

    /** The open page's name: as it is now once it was read, and before that as what opened it said. */
    internal val shownTitle: String get() = (page as? Nadi2Result.Success)?.value?.title ?: request?.title.orEmpty()

    /** The open page and what it asks for; null until it is read. */
    internal var talk: PageTalk? by mutableStateOf(null)
        private set

    internal var panel: PagePanelPart? by mutableStateOf(null)

    /** Where a quote from the page goes; null with no chat beside it that can be written in. */
    internal var messageBox: PageMessageBox? by mutableStateOf(null)

    /** The comment being written on the open page, by the page's id. */
    private var written: Pair<String, WrittenComment>? = null

    /** Said once the page is there again. */
    internal var reloadNotice: PageNotice? = null

    /** Another page of its own, such as one in Artifacts, that can go over the whole window. */
    internal var guest: PageHost? by mutableStateOf(null)

    /** Where the open page can be pinned; null where pages are not. */
    internal var pins: PagePins? by mutableStateOf(null)

    /** The chat a link opened the page beside, which may still be on its way in. */
    private var chat: Any? = null

    /** The reply the person is asked about before it becomes a page. */
    internal var replyAsk: ReplyPageAsk? by mutableStateOf(null)

    /** Opened once the page is there. */
    private var next: PagePanelPart? = null

    /** Another that shows pages from the same place, with what was read of them. */
    internal fun another(): PageHost = PageHost(reads)

    fun open(page: PageRequest, beside: Any? = null) = open(page, beside, then = null)

    internal fun open(page: PageRequest, beside: Any? = null, then: PagePanelPart?) {
        chat = beside
        next = then
        if (page == request) return
        if (page.pageId != request?.pageId) written = null
        request = page
        show(null)
    }

    internal fun meet(desk: PageDesk?) {
        if (this.desk === desk) return
        this.desk = desk
        show(page)
    }

    /** What was kept of the page is out of date. */
    internal fun forget(request: PageRequest) = reads.forget(request)

    /** What was written on the page [pageId] before it loaded again, or nothing yet. */
    internal fun writtenOn(pageId: String): WrittenComment = written?.takeIf { it.first == pageId }?.second ?: WrittenComment().also { written = pageId to it }

    private fun show(read: Nadi2Result<SavedPage>?) {
        talk?.close()
        panel = null
        page = read
        val asked = request
        val desk = desk
        val saved = (read as? Nadi2Result.Success)?.value
        talk = if (asked != null && desk != null && saved != null) PageTalk(this, desk, asked, saved) else null
        if (saved != null) {
            if (next != PagePanelPart.SHARE || talk?.share != null) panel = next
            next = null
        }
        if (talk != null) reloadNotice?.let {
            talk?.notice = it
            reloadNotice = null
        }
    }

    fun close() {
        request = null
        written = null
        chat = null
        show(null)
        fullSize = false
    }

    /** Closes the page as [chat] goes away, unless it was opened beside the chat that takes its place. */
    fun chatLeft(chat: Any) {
        if (this.chat == null || this.chat == chat) close()
    }

    /** Reads the open page, unless it is here already. */
    suspend fun load(again: Boolean = false) {
        val asked = request ?: return
        if (!again && page is Nadi2Result.Success) return
        show(null)
        val result = reads.read(asked, again = again)
        if (request == asked) show(result)
    }
}

/** The window's open page; null where pages cannot be read. */
val LocalPageHost = staticCompositionLocalOf<PageHost?> { null }

/** Opens a page's card; null where the server cannot give its page, and the card is then only a name. */
val LocalOpenPage = staticCompositionLocalOf<((pageId: String, title: String) -> Unit)?> { null }

/** Whether [PageWeb] can show a page here. Elsewhere the page opens in the browser. */
expect val pageWebAvailable: Boolean

/**
 * [html], a whole document, in the platform's own web view. A link in it opens in the browser. It
 * has nothing of the app's: no session, no files. A [locked] view goes nowhere at all: it only
 * shows its own document ([com.nadi2.client.ui.artifacts.htmlPreviewAllows]) and opens no link.
 * With a [bridge] the document is one of its own (such as [PageBridge.wrap]): the view goes nowhere then
 * either, and carries what the page and the app say to each other. A view [inChat] lies in a list
 * that scrolls: it shows only where the list does, lets the ground under it through, and plays
 * nothing before it is tapped.
 * [onPaper] gets what prints it while it shows, where that can be done, and null after.
 */
@Composable
expect fun PageWeb(html: String, modifier: Modifier, locked: Boolean = false, bridge: WebTalk? = null, inChat: Boolean = false, onPaper: (PagePaper?) -> Unit = {})

/** Draws a page in place of [PageWeb], for tests and pictures; null to use the platform's view. */
val LocalPageWeb = staticCompositionLocalOf<DrawnPage?> { null }

typealias DrawnPage = @Composable (html: String, modifier: Modifier, bridge: WebTalk?, onPaper: (PagePaper?) -> Unit) -> Unit

/** How many layers are open over the app's content. A native view would cover them, so it hides meanwhile. */
internal object LayersOverNativeViews {
    var count: Int by mutableIntStateOf(0)
}

/** Hides native views such as [PageWeb] while this is in the composition. */
@Composable
internal fun CoversNativeViews() {
    DisposableEffect(Unit) {
        LayersOverNativeViews.count++
        onDispose { LayersOverNativeViews.count-- }
    }
}
