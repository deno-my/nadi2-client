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
data class PageRequest(val pageId: String, val title: String, val spaceId: String?)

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

    /** Where the open page can be pinned; null where pages are not. */
    internal var pins: PagePins? by mutableStateOf(null)

    /** The chat a link opened the page beside, which may still be on its way in. */
    private var chat: Any? = null

    fun open(page: PageRequest, beside: Any? = null) {
        chat = beside
        if (page == request) return
        request = page
        this.page = null
    }

    fun close() {
        request = null
        chat = null
        page = null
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
        page = null
        val result = reads.read(asked, again = again)
        if (request == asked) page = result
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
 * [onPaper] gets what prints it while it shows, where that can be done, and null after.
 */
@Composable
expect fun PageWeb(html: String, modifier: Modifier, locked: Boolean = false, onPaper: (PagePaper?) -> Unit = {})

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
