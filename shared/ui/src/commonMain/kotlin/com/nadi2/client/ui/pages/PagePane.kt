package com.nadi2.client.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.SavedPage
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PageIcon
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.safeFileName
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.page_browser
import com.nadi2.client.ui.resources.page_close
import com.nadi2.client.ui.resources.page_download
import com.nadi2.client.ui.resources.page_failed
import com.nadi2.client.ui.resources.page_full_size
import com.nadi2.client.ui.resources.page_more
import com.nadi2.client.ui.resources.page_no_view
import com.nadi2.client.ui.resources.page_pdf
import com.nadi2.client.ui.resources.page_pdf_failed
import com.nadi2.client.ui.resources.page_print
import com.nadi2.client.ui.resources.page_reload
import com.nadi2.client.ui.resources.page_share
import com.nadi2.client.ui.resources.page_side_panel
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The chat's width beside an open page, and the least a page needs to open beside it. */
internal val ChatWidthBesidePage = 380.dp
internal val PageMinWidth = 320.dp

/** The open page on a computer: beside the chat, or over the whole window at full size. */
@Composable
internal fun PagePanel(host: PageHost, onNotice: (String) -> Unit, modifier: Modifier = Modifier) {
    val request = host.request ?: return
    val colors = Nadi2Theme.colors
    val file = rememberPageFile(host, onNotice)
    val chrome = LocalWindowChrome.current
    val title = (host.page as? Nadi2Result.Success)?.value?.title ?: request.title
    val bar: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().height(if (host.fullSize) Nadi2Layout.topBarHeight else 44.dp)
                .padding(start = if (host.fullSize) chrome.titleBarInset + 14.dp else 14.dp, end = Nadi2Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
        ) {
            PageIcon(14.dp)
            Text(
                title, Modifier.weight(1f).padding(start = 6.dp).semantics { heading() },
                color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            pagePinAction(host, onNotice)?.let { PageButton(it.icon, it.label, onClick = it.onClick) }
            if (file.canPrint) PageButton(Nadi2Icons.Printer, stringResource(Res.string.page_print), file.ready, onClick = file::print)
            if (file.makesPdf) PageButton(Nadi2Icons.FileDown, stringResource(Res.string.page_pdf), file.ready && !file.making, onClick = file::savePdf)
            PageButton(Nadi2Icons.Download, stringResource(Res.string.page_download), file.ready, onClick = file::save)
            if (file.canShare) {
                var anchor by remember { mutableStateOf<Rect?>(null) }
                val density = LocalDensity.current.density
                PageButton(
                    Nadi2Icons.Share, stringResource(Res.string.page_share), file.ready && !file.making,
                    Modifier.onGloballyPositioned { c -> anchor = c.boundsInWindow().let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) } },
                ) { file.share(anchor) }
            }
            PageButton(
                if (host.fullSize) Nadi2Icons.Minimize else Nadi2Icons.Maximize,
                stringResource(if (host.fullSize) Res.string.page_side_panel else Res.string.page_full_size),
            ) { host.fullSize = !host.fullSize }
            PageButton(Nadi2Icons.X, stringResource(Res.string.page_close), onClick = host::close)
        }
    }
    Column(modifier.fillMaxSize().background(colors.background).semantics { paneTitle = title }) {
        if (host.fullSize) chrome.dragArea(Modifier.fillMaxWidth()) { bar() } else bar()
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
        PageContent(host, Modifier.weight(1f).fillMaxWidth())
    }
}

/** The open page's bar on a phone, in place of the chat's. Its content goes where the messages were. */
@Composable
internal fun PhonePageBar(host: PageHost, onNotice: (String) -> Unit) {
    // A closed page keeps its look while it slides away.
    var kept by remember { mutableStateOf(host.request) }
    host.request?.let { kept = it }
    val request = kept ?: return
    val file = rememberPageFile(host, onNotice)
    val menus = LocalMenuHost.current
    val scope = rememberCoroutineScope()
    val more = stringResource(Res.string.page_more)
    val download = stringResource(Res.string.page_download)
    val pdf = stringResource(Res.string.page_pdf)
    val print = stringResource(Res.string.page_print)
    val reload = stringResource(Res.string.page_reload)
    val pin = pagePinAction(host, onNotice)
    var anchor by remember { mutableStateOf(Rect.Zero) }
    TopBar(
        hairline = true,
        leading = { Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.page_close), host::close) },
        center = { Box(Modifier.padding(horizontal = 92.dp)) { TopBarTitle((host.page as? Nadi2Result.Success)?.value?.title ?: request.title) } },
        trailing = {
            if (file.canShare) Nadi2IconButton(Nadi2Icons.Share, stringResource(Res.string.page_share), { file.share(null) }, enabled = file.ready && !file.making)
            Nadi2IconButton(
                Nadi2Icons.Ellipsis, more,
                onClick = {
                    menus.open(
                        MenuRequest(
                            title = more,
                            items = listOfNotNull(
                                pin?.let { MenuItem(it.label, it.icon, onClick = it.onClick) },
                                MenuItem(pdf, Nadi2Icons.FileDown, onClick = file::savePdf).takeIf { file.ready && file.makesPdf && !file.making },
                                MenuItem(print, Nadi2Icons.Printer, onClick = file::print).takeIf { file.ready && file.canPrint },
                                MenuItem(download, Nadi2Icons.Download, onClick = file::save).takeIf { file.ready },
                                MenuItem(reload, Nadi2Icons.RefreshCw) { scope.launch { host.load(again = true) } },
                            ),
                            anchor = anchor,
                        ),
                    )
                },
                modifier = Modifier.onGloballyPositioned { anchor = it.boundsInRoot() },
            )
        },
    )
}

/** What the page says, on white as the page was drawn, or how reading it went. */
@Composable
internal fun PageContent(host: PageHost, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(host.request) { host.load() }
    // A closed page keeps its look while it slides away.
    var shown by remember { mutableStateOf(host.page) }
    if (host.request != null) shown = host.page
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        when (val page = shown) {
            null -> Spinner()
            is Nadi2Result.Failure -> RetryLine(stringResource(Res.string.page_failed)) { scope.launch { host.load(again = true) } }
            is Nadi2Result.Success -> if (pageWebAvailable) {
                PageWeb(page.value.html, Modifier.fillMaxSize().background(Color.White)) { host.paper = it }
            } else {
                InBrowser(host)
            }
        }
    }
}

@Composable
private fun InBrowser(host: PageHost) {
    val file = rememberPageFile(host) {}
    Column(Modifier.fillMaxWidth().padding(Nadi2Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(stringResource(Res.string.page_no_view), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Nadi2Button(stringResource(Res.string.page_browser), file::open, variant = ButtonVariant.SECONDARY, enabled = file.ready)
    }
}

@Composable
private fun PageButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Nadi2IconButton(icon, label, onClick, modifier, tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = 28.dp, square = true, enabled = enabled)
}

/** The open page as a file to keep or send on, and on paper. */
private class PageFile(
    val ready: Boolean,
    val canShare: Boolean,
    private val paper: PagePaper?,
    /** A PDF is being made. */
    val making: Boolean,
    private val name: String,
    private val onSave: () -> Unit,
    private val onSavePdf: () -> Unit,
    private val onShare: (Rect?) -> Unit,
    private val onOpen: () -> Unit,
) {
    val canPrint: Boolean get() = paper != null

    val makesPdf: Boolean get() = paper?.makesPdf == true

    fun save() = onSave()

    fun savePdf() = onSavePdf()

    /** Sends the PDF, which any mail app shows, or the page's own file where none can be made. */
    fun share(anchor: Rect?) = onShare(anchor)

    fun print() {
        paper?.print(name)
    }

    fun open() = onOpen()
}

@Composable
private fun rememberPageFile(host: PageHost, onNotice: (String) -> Unit): PageFile {
    val files = LocalChatFiles.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    val page: SavedPage? = (host.page as? Nadi2Result.Success)?.value
    val failed = stringResource(Res.string.page_failed)
    val noPdf = stringResource(Res.string.page_pdf_failed)
    val paper = host.paper
    var making by remember { mutableStateOf(false) }
    return remember(page, files, actions, failed, noPdf, paper, making) {
        val title = page?.let { safeFileName(it.title, "page") }.orEmpty()
        val name = "$title.html"
        suspend fun store(id: String, bytes: ByteArray, problem: String): String? =
            files?.cache?.store(id, bytes).also { if (it == null) onNotice(problem) }

        fun stored(then: (String) -> Unit) {
            if (page == null) return
            scope.launch { store("page-${page.id}", page.html.encodeToByteArray(), failed)?.let(then) }
        }

        fun storedPdf(then: (String) -> Unit) {
            if (page == null || paper == null || making) return
            making = true
            scope.launch {
                try {
                    val pdf = paper.pdf()
                    if (pdf == null) onNotice(noPdf) else store("page-${page.id}-pdf", pdf, noPdf)?.let(then)
                } finally {
                    making = false
                }
            }
        }

        fun save(path: String, name: String) = actions.save(path, name, picture = false) { result -> scope.launch { saveNotice(result, name)?.let(onNotice) } }
        PageFile(
            ready = page != null && files != null,
            canShare = actions.canShare && files != null,
            paper = paper,
            making = making,
            name = title,
            onSave = { stored { save(it, name) } },
            onSavePdf = { storedPdf { save(it, "$title.pdf") } },
            onShare = { anchor -> if (paper?.makesPdf == true) storedPdf { actions.share(it, "$title.pdf", anchor) } else stored { actions.share(it, name, anchor) } },
            onOpen = { stored { actions.open(it, name) { onNotice(failed) } } },
        )
    }
}
