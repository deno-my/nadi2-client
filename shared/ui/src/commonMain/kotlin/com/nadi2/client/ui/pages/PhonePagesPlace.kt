package com.nadi2.client.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.pages.PageSummary
import com.nadi2.client.data.pages.SharedPage
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.OffersSearch
import com.nadi2.client.ui.PagePlaces
import com.nadi2.client.ui.PhoneSavedPage
import com.nadi2.client.ui.PhoneSearch
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.accessibilityActions
import com.nadi2.client.ui.artifacts.rowTime
import com.nadi2.client.ui.boards.GroupLabel
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.GroupAvatar
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.components.opensMenu
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pagePlacesOn
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_delete
import com.nadi2.client.ui.resources.boards_pinned
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.home_all_spaces
import com.nadi2.client.ui.resources.page_pins_menu
import com.nadi2.client.ui.resources.page_pins_pin
import com.nadi2.client.ui.resources.page_pins_title
import com.nadi2.client.ui.resources.page_pins_unpin
import com.nadi2.client.ui.resources.page_share_menu
import com.nadi2.client.ui.resources.page_shared_comments
import com.nadi2.client.ui.resources.page_shared_failed
import com.nadi2.client.ui.resources.page_shared_no_match
import com.nadi2.client.ui.resources.page_shared_search
import com.nadi2.client.ui.resources.page_shared_tab
import com.nadi2.client.ui.resources.pages_all
import com.nadi2.client.ui.resources.pages_load_failed
import com.nadi2.client.ui.resources.pages_no_match
import com.nadi2.client.ui.resources.pages_none
import com.nadi2.client.ui.resources.pages_none_in
import com.nadi2.client.ui.resources.pages_none_text
import com.nadi2.client.ui.resources.pages_search
import com.nadi2.client.ui.resources.pages_search_in
import com.nadi2.client.ui.resources.pages_shared_none
import com.nadi2.client.ui.resources.pages_shared_none_text
import com.nadi2.client.ui.resources.pages_shared_note
import com.nadi2.client.ui.resources.pages_this_space
import com.nadi2.client.ui.spaces.LocalSpaceName
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * Which place pages are in, which depends on the window. A computer has one for those of the Space and one for
 * those others shared. A phone has both in Pages, and a tablet has the second in Artifacts.
 */
internal class PagesWay {
    /** Pages was left because a phone was turned on its side, where there is no such place. */
    private var turned = false

    /** Where the person is who is at, or asked for, [asked]. The same until the server has said what it has. */
    fun to(asked: Destination, routes: Set<ServerRoute>, desktop: Boolean, wide: Boolean, shared: SharedPagesModel?): Destination {
        val has = pagePlacesOn(routes)
        if (asked == Destination.SHARED_PAGES && asked in has && shared == null || asked in PagePlaces && routes.isEmpty()) return asked
        if (desktop && wide) {
            val showsShared = shared?.chosen == true
            shared?.chosen = false
            return when {
                asked == Destination.PAGES && showsShared && Destination.SHARED_PAGES in has -> Destination.SHARED_PAGES
                asked in PagePlaces && asked !in has -> Destination.ARTIFACTS
                else -> asked
            }
        }
        if (asked == Destination.SHARED_PAGES && asked in has) shared?.chosen = true
        if (wide) {
            if (asked != Destination.ARTIFACTS) turned = asked == Destination.PAGES
            return if (asked in PagePlaces) Destination.ARTIFACTS else asked
        }
        val back = turned && asked == Destination.ARTIFACTS
        turned = false
        return if (back || asked in PagePlaces) Destination.PAGES.takeIf { it in has } ?: Destination.ARTIFACTS else asked
    }
}

/** The lists of pages a phone shows, and the page that is open over them. */
internal class PhoneListedPages(/** Null until the Space is known, and where its pages do not show. */ val model: PagesPlaceModel?, val shared: SharedPagesModel?, private val spaceId: State<String?>) {
    private val sharedShow: Boolean get() = shared?.chosen == true
    val host: PageHost? get() = if (sharedShow) shared?.host else model?.host

    /** What tells the open page from others in the stack; null while none is. */
    val open: String? get() = if (host?.request == null) null else if (sharedShow) "shared page" else "page of ${model?.spaceId}"

    /** Another Space shows by now, and this is only still sliding away. */
    val left: Boolean get() = !sharedShow && model != null && model.spaceId != spaceId.value

    fun close() = host?.close()

    /** The open page is not there any more. */
    fun gone() {
        if (sharedShow) shared?.host?.request?.let { shared.gone(it.pageId) } else model?.openIsGone()
    }
}

/** The lists on a phone that is [inPages] or [inArtifacts]. Leaving them closes what is open, and so does each new [asked]. Turning the phone does not. */
@Composable
internal fun phoneListedPages(inPages: Boolean, inArtifacts: Boolean, spaceId: String?, asked: Int): PhoneListedPages {
    val model = pagesPlace(spaceId.takeIf { inPages && LocalPageHost.current?.desk?.lists == true })
    val shared = if (inPages) sharedPages() else if (inArtifacts) sharedPagesInArtifacts() else null
    val last = remember { arrayOf(model, shared, asked) }
    LaunchedEffect(model, shared, asked) {
        val again = last[2] != asked
        (last[0] as PagesPlaceModel?)?.takeIf { again || it !== model }?.host?.close()
        (last[1] as SharedPagesModel?)?.takeIf { again || it !== shared }?.host?.close()
        last[0] = model
        last[1] = shared
        last[2] = asked
    }
    val shownSpace = rememberUpdatedState(spaceId)
    return remember(model, shared) { PhoneListedPages(model, shared, shownSpace) }
}

/** The open page of a list on a phone, full screen with a way back to the list. */
@Composable
internal fun PhoneListedPage(pages: PhoneListedPages) {
    val host = remember { pages.host } ?: return
    val gone = host.gone
    LaunchedEffect(gone) { if (gone) pages.gone() }
    if (pages.left) Box(Modifier.fillMaxSize()) else PhoneSavedPage(host, listed = true)
}

/** In the place of the Space's name over what is of no Space. */
@Composable
internal fun AllSpacesTitle() = Text(
    stringResource(Res.string.home_all_spaces), Modifier.semantics { heading() },
    color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold), maxLines = 1,
)

/** Pages on a phone: those of the shown Space, and those others shared. [search] is in the top bar; null where that is not the home's. A tap opens a page full screen. */
@Composable
internal fun PhonePagesPlace(pages: PhoneListedPages, rows: List<ChatRow>, search: PhoneSearch?) {
    val shared = pages.shared
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        if (shared != null) SegmentedControl(
            listOf(Segment(false, stringResource(Res.string.pages_this_space)), Segment(true, stringResource(Res.string.page_shared_tab))), shared.chosen,
            {
                search?.close()
                // One may be open from when the window was wide.
                if (it != shared.chosen) shared.host.close()
                shared.chosen = it
            },
            Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg).padding(top = if (search != null) Nadi2Spacing.md else 2.dp),
        )
        when {
            shared?.chosen == true -> PhoneSharedPages(shared, search)
            pages.model == null -> Spinner()
            else -> key(pages.model) { PhoneSpacePages(pages.model, rows, search) }
        }
    }
}

/** A phone's Pages over the chat that led to it, with a way back. */
@Composable
internal fun PhonePagesPage(pages: PhoneListedPages, rows: List<ChatRow>, onBack: () -> Unit) = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
    TopBar(
        leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) },
        center = { TopBarTitle(stringResource(Res.string.page_pins_title)) },
    )
    PhonePagesPlace(pages, rows, search = null)
}

/** The search of a list: in the top bar, or over the list where there is no such bar. */
@Composable
private fun ListSearch(search: PhoneSearch?, text: TextFieldState, words: String) {
    if (search != null) OffersSearch(search, text, words)
    else SearchField(text, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = Nadi2Spacing.md), placeholder = words, onClear = { text.clearText() })
}

/** Whether the end of [this] is in sight. */
@Composable
private fun LazyListState.atEnd(): Boolean = remember(this) { derivedStateOf { layoutInfo.visibleItemsInfo.lastOrNull()?.index == layoutInfo.totalItemsCount - 1 } }.value

@Composable
private fun PhoneSpacePages(model: PagesPlaceModel, rows: List<ChatRow>, search: PhoneSearch?) {
    LifecycleResumeEffect(model) {
        model.start()
        onPauseOrDispose { }
    }
    val state by model.state.collectAsState()
    if (state.pages.isNotEmpty() || state.query.isNotEmpty() || model.query.text.isNotEmpty()) ListSearch(search, model.query, spaceWords(Res.string.pages_search, Res.string.pages_search_in))
    PinProblem(model)
    // What is found scrolls by itself, so the pages are where they were once the search ends.
    val all = rememberLazyListState()
    val found = rememberLazyListState()
    val list = if (state.answered.isEmpty()) all else found
    val atEnd = list.atEnd()
    LaunchedEffect(atEnd, state.more, state.loading, state.loadingMore) { if (atEnd && state.more && !state.loadingMore && !state.moreFailed) model.loadMore() }
    LaunchedEffect(state.answered) { found.scrollToItem(0) }
    val (pinned, others) = remember(state.pages) { state.pages.partition { it.pinned } }
    // At its top the list stays there when something comes before the first page, as when one is pinned. This must run before the list is laid out.
    DisposableEffect(state.pages.firstOrNull()?.id, pinned.isEmpty()) {
        if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.requestScrollToItem(0)
        onDispose { }
    }
    when {
        state.error != null -> RetryLine(stringResource(Res.string.pages_load_failed), model::refresh)
        state.pages.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 20.dp)) {
            if (pinned.isNotEmpty()) item("pinned") { GroupLabel(stringResource(Res.string.boards_pinned)) }
            cards(pinned, { it.id }) { SpacePageRow(model, it, rows.makerOf(it)) }
            if (others.isNotEmpty()) item("others") { if (pinned.isNotEmpty()) GroupLabel(stringResource(Res.string.pages_all)) else Box(Modifier.padding(top = Nadi2Spacing.lg)) }
            cards(others, { it.id }) { SpacePageRow(model, it, rows.makerOf(it)) }
            if (state.moreFailed) item { RetryLine(stringResource(Res.string.pages_load_failed), model::loadMore) } else if (state.loadingMore) item { Spinner() }
        }
        !state.ready || state.loading -> Spinner()
        state.query.isNotEmpty() -> Said(stringResource(Res.string.pages_no_match, state.query))
        else -> NoPages(spaceWords(Res.string.pages_none, Res.string.pages_none_in), stringResource(Res.string.pages_none_text))
    }
    PageQuestions(model)
}

@Composable
private fun NoPages(title: String, text: String) = EmptyState(title, text, Modifier.fillMaxWidth().padding(top = 100.dp), icon = Nadi2Icons.FileText)

@Composable
private fun Said(words: String) = Text(
    words, Modifier.padding(horizontal = 20.dp, vertical = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
)

/** Rows that look like one card, and are still made one by one. */
private fun <T> LazyListScope.cards(rows: List<T>, id: (T) -> Any, row: @Composable (T) -> Unit) = itemsIndexed(rows, key = { _, one -> id(one) }) { at, one ->
    val corner = Nadi2Radius.group
    val top = if (at == 0) corner else 0.dp
    val bottom = if (at == rows.lastIndex) corner else 0.dp
    Column(Modifier.padding(horizontal = Nadi2Spacing.lg).clip(RoundedCornerShape(top, top, bottom, bottom)).background(Nadi2Theme.colors.card)) {
        if (at > 0) HorizontalDivider(Modifier.padding(start = 68.dp), thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
        row(one)
    }
}

@Composable
private fun SpacePageRow(model: PagesPlaceModel, page: PageSummary, maker: ChatRow?) {
    val menus = LocalMenuHost.current
    val title = stringResource(Res.string.page_pins_menu, page.title)
    val pinned = stringResource(Res.string.boards_pinned)
    val items = listOfNotNull(
        MenuItem(stringResource(Res.string.page_share_menu), Nadi2Icons.Share) { model.share(page) }.takeIf { model.canShare },
        MenuItem(stringResource(if (page.pinned) Res.string.page_pins_unpin else Res.string.page_pins_pin), if (page.pinned) Nadi2Icons.PinOff else Nadi2Icons.Pin) { model.setPinned(page, !page.pinned) }.takeIf { model.canPin },
        MenuItem(stringResource(Res.string.artifact_delete), Nadi2Icons.Trash2, startsGroup = true, destructive = true) { model.askToDelete(page) },
    )
    val row: @Composable (Modifier) -> Unit = { around ->
        PhonePageRow({ Nadi2Icon(PageIcons.of(page.icon), 21.dp, Color.White) }, Brush.verticalGradient(pageColors(page.iconColor, page.id)), page.title, around, time = rowTime(page.updatedAt), maker = {
            if (maker != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (maker.kind == ChatRow.Kind.GROUP) GroupAvatar(maker.memberIds.zip(maker.memberColors, ::AvatarMember), 18.dp) else BotAvatar(maker.color, maker.id, 16.dp)
                Text(maker.name, Modifier.weight(1f, fill = false), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        })
    }
    row(
        Modifier.opensMenu(title) { anchor, at -> menus.open(MenuRequest(title, items, anchor, at, { row(Modifier) }, key = "page-${page.id}")) }
            .clickable(role = Role.Button) { model.open(page) }
            .semantics {
                if (page.pinned) stateDescription = pinned
                customActions = accessibilityActions(items)
            },
    )
}

private const val LARGE_TEXT = 1.2f

/** A page in a phone's list: its icon on its colour, its title, and a line under it. */
@Composable
private fun PhonePageRow(icon: @Composable () -> Unit, tile: Brush, title: String, modifier: Modifier, comments: Int = 0, maker: @Composable () -> Unit, time: String?) {
    val colors = Nadi2Theme.colors
    val large = LocalDensity.current.fontScale > LARGE_TEXT
    Row(
        modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = Nadi2Spacing.lg, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(tile), contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
            val said: @Composable () -> Unit = { if (time != null) Text(time, color = colors.faintForeground, style = Nadi2Theme.type.secondary, maxLines = 1) }
            // With large text the time goes under a maker it has no room beside, and neither is cut.
            if (large) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) { maker(); said() }
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.weight(1f, fill = false)) { maker() }; said() }
        }
        if (comments > 0) {
            val said = stringResource(Res.string.page_shared_comments, comments)
            Row(Modifier.clearAndSetSemantics { contentDescription = said }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Nadi2Icon(Nadi2Icons.MessageSquare, 14.dp, colors.mutedForeground)
                Text("$comments", color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

/**
 * What others shared with the person, which is of no Space. The top bar names none while it shows. The server does not
 * search these, so the rest of them is read while the person searches. They can only be opened: a page is its owner's to share, pin and delete.
 */
@Composable
private fun PhoneSharedPages(shared: SharedPagesModel, search: PhoneSearch?) {
    LaunchedEffect(shared) { shared.load(openFirst = false) }
    val none = shared.pages?.isEmpty() == true && !shared.hasMore
    if (shared.pages != null && !none) ListSearch(search, shared.query, stringResource(Res.string.page_shared_search))
    // With one Space there is nothing to tell apart.
    if (LocalSpaceName.current != null && !none) Text(
        stringResource(Res.string.pages_shared_note), Modifier.padding(horizontal = 20.dp).padding(top = Nadi2Spacing.md),
        color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
    )
    val searching = shared.query.text.isNotBlank()
    val all = rememberLazyListState()
    val found = rememberLazyListState()
    val list = if (searching) found else all
    val shown = shared.shown
    val wants = list.atEnd() || searching || shown.isEmpty()
    LaunchedEffect(wants, shared.hasMore, shared.loadingMore, shared.moreFailed) { if (wants && shared.hasMore && !shared.loadingMore && !shared.moreFailed) shared.loadMore() }
    LaunchedEffect(shared.query.text.toString()) { found.scrollToItem(0) }
    when {
        shared.failed -> RetryLine(stringResource(Res.string.page_shared_failed)) { shared.load(openFirst = false) }
        shared.pages == null -> Spinner()
        none -> NoPages(stringResource(Res.string.pages_shared_none), stringResource(Res.string.pages_shared_none_text))
        shown.isEmpty() -> if (shared.moreFailed) RetryLine(stringResource(Res.string.page_shared_failed), shared::loadMore) else if (shared.hasMore) Spinner() else Said(stringResource(Res.string.page_shared_no_match))
        else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = Nadi2Spacing.md, bottom = 20.dp)) {
            cards(shown, { it.id }) { page -> SharedPageRow(page) { shared.open(page) } }
            if (shared.moreFailed) item { RetryLine(stringResource(Res.string.page_shared_failed), shared::loadMore) } else if (shared.loadingMore) item { Spinner() }
        }
    }
}

/** The server does not say which icon and colour a shared page has. */
@Composable
private fun SharedPageRow(page: SharedPage, onOpen: () -> Unit) = PhonePageRow(
    { Nadi2Icon(Nadi2Icons.FileText, 20.dp, Nadi2Theme.colors.foreground) }, SolidColor(Nadi2Theme.colors.secondary), page.title,
    Modifier.clickable(role = Role.Button, onClick = onOpen), page.comments, time = page.updatedAt?.let { rowTime(it) },
    maker = { page.owner?.let { Text(it, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
)
