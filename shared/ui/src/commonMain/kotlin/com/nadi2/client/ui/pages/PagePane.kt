package com.nadi2.client.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.SavedPage
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CountBadge
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PageIcon
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.components.overKeyboard
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.safeFileName
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.page_browser
import com.nadi2.client.ui.resources.page_close
import com.nadi2.client.ui.resources.page_comment
import com.nadi2.client.ui.resources.page_comments
import com.nadi2.client.ui.resources.page_comments_count
import com.nadi2.client.ui.resources.page_download
import com.nadi2.client.ui.resources.page_draft_back
import com.nadi2.client.ui.resources.page_draft_publish
import com.nadi2.client.ui.resources.page_draft_title
import com.nadi2.client.ui.resources.page_failed
import com.nadi2.client.ui.resources.page_full_size
import com.nadi2.client.ui.resources.page_more
import com.nadi2.client.ui.resources.page_no_view
import com.nadi2.client.ui.resources.page_pdf
import com.nadi2.client.ui.resources.page_pdf_failed
import com.nadi2.client.ui.resources.page_print
import com.nadi2.client.ui.resources.page_quote
import com.nadi2.client.ui.resources.page_reload
import com.nadi2.client.ui.resources.page_share
import com.nadi2.client.ui.resources.page_share_menu
import com.nadi2.client.ui.resources.page_share_send_copy
import com.nadi2.client.ui.resources.page_shared_by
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
internal fun PagePanel(host: PageHost, onNotice: (String) -> Unit, modifier: Modifier = Modifier, closes: Boolean = true) {
    PageTalkLayer(host, onNotice)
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
            Row(Modifier.weight(1f).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    title, Modifier.weight(1f, fill = false).semantics { heading() },
                    color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                request.owner?.let { Text(stringResource(Res.string.page_shared_by, it), color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            pagePinAction(host, onNotice)?.let { PageButton(it.icon, it.label, onClick = it.onClick) }
            host.talk?.comments?.let { CommentsButton(host, it) }
            host.talk?.share?.let { ShareButton(host, it, file) }
            MoreButton(host, file)
            PageButton(
                if (host.fullSize) Nadi2Icons.Minimize else Nadi2Icons.Maximize,
                stringResource(if (host.fullSize) Res.string.page_side_panel else Res.string.page_full_size),
            ) { host.fullSize = !host.fullSize }
            if (closes) PageButton(Nadi2Icons.X, stringResource(Res.string.page_close), onClick = host::close)
        }
    }
    // At full size nothing else keeps it clear of the clock and the keyboard.
    val clear = if (host.fullSize) Modifier.windowInsetsPadding(chrome.topInsets()).overKeyboard() else Modifier
    Column(modifier.fillMaxSize().background(colors.background).then(clear).semantics { paneTitle = title }) {
        if (host.fullSize) chrome.dragArea(Modifier.fillMaxWidth()) { bar() } else bar()
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
        PageContent(host, Modifier.weight(1f).fillMaxWidth())
    }
}

/** The open page's bar on a phone, in place of the chat's. Its content goes where the messages were. */
@Composable
internal fun PhonePageBar(host: PageHost, /** It slid in over a list, and goes back to it. */ back: Boolean = false, onNotice: (String) -> Unit) {
    PageTalkLayer(host, onNotice)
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
    val share = host.talk?.share
    val comments = host.talk?.comments
    val shareWord = stringResource(Res.string.page_share_menu)
    val sendCopy = stringResource(Res.string.page_share_send_copy)
    var anchor by remember { mutableStateOf(Rect.Zero) }
    TopBar(
        hairline = true,
        leading = { if (back) Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), host::close, iconSize = 26.dp) else Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.page_close), host::close) },
        center = { Box(Modifier.padding(horizontal = 92.dp)) { TopBarTitle((host.page as? Nadi2Result.Success)?.value?.title ?: request.title) } },
        trailing = {
            if (comments != null) Box {
                Nadi2IconButton(Nadi2Icons.MessageSquare, commentsLabel(comments), { host.panel = PagePanelPart.COMMENTS })
                if (comments.waiting > 0) CountBadge(comments.waiting, Modifier.align(Alignment.TopEnd).clearAndSetSemantics {})
            }
            Nadi2IconButton(
                Nadi2Icons.Ellipsis, more,
                onClick = {
                    menus.open(
                        MenuRequest(
                            title = more,
                            items = listOfNotNull(
                                pin?.let { MenuItem(it.label, it.icon, onClick = it.onClick) },
                                share?.let { MenuItem(shareWord, Nadi2Icons.Share) { host.panel = PagePanelPart.SHARE } },
                                // With Share, a copy is sent from there.
                                MenuItem(sendCopy, Nadi2Icons.Share) { file.share(null) }.takeIf { share == null && file.canShare && file.ready && !file.making },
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
    if (host.panel == PagePanelPart.SHARE && share != null) PageShareSheet(share, { host.panel = null }, { file.share(null) }.takeIf { file.canShare && file.ready && !file.making })
    if (host.panel == PagePanelPart.COMMENTS && comments != null) PageCommentsSheet(comments, { host.panel = null }, onDraft = { host.panel = null })
}

@Composable
private fun commentsLabel(comments: PageCommentsModel): String =
    if (comments.waiting > 0) stringResource(Res.string.page_comments_count, comments.waiting) else stringResource(Res.string.page_comments)

@Composable
private fun CommentsButton(host: PageHost, comments: PageCommentsModel) {
    val colors = Nadi2Theme.colors
    val open = host.panel == PagePanelPart.COMMENTS
    val label = commentsLabel(comments)
    Box {
        Row(
            Modifier.height(28.dp).clip(RoundedCornerShape(Nadi2Theme.dimens.controlRadius)).background(if (open) colors.accent else Color.Transparent)
                .clickable(role = Role.Button) { host.panel = PagePanelPart.COMMENTS }.padding(horizontal = 6.dp).semantics { contentDescription = label },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Nadi2Icon(Nadi2Icons.MessageSquare, 16.dp, colors.mutedForeground)
            if (comments.waiting > 0) Text("${comments.waiting}", Modifier.clearAndSetSemantics {}, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
        if (open) PagePopover(COMMENTS_WIDTH, { host.panel = null }) { PageCommentsContent(comments, onDraft = { host.panel = null }) }
    }
}

@Composable
private fun ShareButton(host: PageHost, share: PageShareModel, file: PageFile) {
    val open = host.panel == PagePanelPart.SHARE
    var anchor by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current.density
    Box(Modifier.onGloballyPositioned { c -> anchor = c.boundsInWindow().let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) } }) {
        PageButton(Nadi2Icons.Share, stringResource(Res.string.page_share), modifier = if (open) Modifier.background(Nadi2Theme.colors.accent, RoundedCornerShape(Nadi2Theme.dimens.controlRadius)) else Modifier) { host.panel = PagePanelPart.SHARE }
        if (open) PagePopover(SHARE_WIDTH, { host.panel = null }) {
            PageShareContent(share, onSendCopy = {
                host.panel = null
                file.share(anchor)
            }.takeIf { file.canShare && file.ready && !file.making })
        }
    }
}

/** What is done with a page now and then, on a computer. */
@Composable
private fun MoreButton(host: PageHost, file: PageFile) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current.density
    Box(Modifier.onGloballyPositioned { c -> anchor = c.boundsInWindow().let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) } }) {
        PageButton(Nadi2Icons.Ellipsis, stringResource(Res.string.page_more)) { open = true }
        if (open) CoversNativeViews()
        Nadi2Dropdown(open, { open = false }) {
            @Composable
            fun choice(label: String, icon: ImageVector, startsGroup: Boolean = false, act: () -> Unit) = DropdownChoice(label, icon, startsGroup = startsGroup) {
                open = false
                act()
            }
            if (file.canPrint && file.ready) choice(stringResource(Res.string.page_print), Nadi2Icons.Printer, act = file::print)
            if (file.makesPdf && file.ready && !file.making) choice(stringResource(Res.string.page_pdf), Nadi2Icons.FileDown, act = file::savePdf)
            if (file.ready) choice(stringResource(Res.string.page_download), Nadi2Icons.Download, act = file::save)
            if (host.talk?.share == null && file.canShare && file.ready && !file.making) choice(stringResource(Res.string.page_share_send_copy), Nadi2Icons.Share) { file.share(anchor) }
            choice(stringResource(Res.string.page_reload), Nadi2Icons.RefreshCw, startsGroup = file.ready) { scope.launch { host.load(again = true) } }
        }
    }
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
            is Nadi2Result.Success -> {
                val draft = host.talk?.comments?.draft
                val web = LocalPageWeb.current
                when {
                    draft != null -> DraftedPage(host, host.talk!!.comments!!, draft)
                    web == null && !pageWebAvailable -> InBrowser(host)
                    else -> TalkingPage(host, page.value, web)
                }
            }
        }
    }
}

/** The page with all it can do here, or only as it was drawn where it cannot be answered. */
@Composable
private fun TalkingPage(host: PageHost, page: SavedPage, web: DrawnPage?) {
    // Not one kept from a page that has been closed. One that loaded again unchanged may still be the former object here.
    val talk = host.talk?.takeIf { it.page == page }
    val quote = stringResource(Res.string.page_quote).takeIf { host.messageBox != null && talk?.request?.shared == false }
    val comment = stringResource(Res.string.page_comment)
    val touch = !Nadi2Theme.isDesktop
    val document = remember(talk, quote, comment, touch) { talk?.document(quote, comment, touch) }
    val modifier = Modifier.fillMaxSize().background(Color.White)
    val bridge = talk?.bridge.takeIf { document != null }
    key(talk, document != null) {
        if (web != null) web(document ?: page.html, modifier, bridge) { host.paper = it } else PageWeb(document ?: page.html, modifier, bridge = bridge) { host.paper = it }
    }
}

/** A new version the bot made, to look at before it takes the page's place. Only its boards are answered. */
@Composable
private fun DraftedPage(host: PageHost, comments: PageCommentsModel, shown: ShownDraft) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxSize()) {
        FlowRow(
            Modifier.fillMaxWidth().background(colors.muted).padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(Res.string.page_draft_title), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.foreground, style = Nadi2Theme.type.secondary)
            Nadi2Button(
                stringResource(Res.string.page_draft_back),
                {
                    comments.leaveDraft()
                    host.panel = PagePanelPart.COMMENTS
                },
                variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = !comments.publishing,
            )
            Nadi2Button(stringResource(Res.string.page_draft_publish), comments::publish, size = ButtonSize.SMALL, busy = comments.publishing)
        }
        val modifier = Modifier.weight(1f).fillMaxWidth().background(Color.White)
        val web = LocalPageWeb.current
        val touch = !Nadi2Theme.isDesktop
        val boards = remember(host.talk, shown) { host.talk?.draftBoards() }
        val document = remember(boards, touch) { shown.draft.document?.let { boards?.document(it, touch) } }
        val bridge = boards?.bridge.takeIf { document != null }
        val html = document ?: shown.draft.html
        key(shown, bridge) { if (web != null) web(html, modifier, bridge) {} else if (pageWebAvailable) PageWeb(html, modifier, locked = true, bridge = bridge) }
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
private fun PageButton(icon: ImageVector, label: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
