package com.nadi2.client.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.pages.PageSummary
import com.nadi2.client.data.pages.PagesState
import com.nadi2.client.ui.PanelTitleTop
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.accessibilityActions
import com.nadi2.client.ui.keyboardOutline
import com.nadi2.client.ui.artifacts.rowTime
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.GroupAvatar
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.opensMenu
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_delete
import com.nadi2.client.ui.resources.artifact_delete_title
import com.nadi2.client.ui.resources.boards_pinned
import com.nadi2.client.ui.resources.page_pins_failed
import com.nadi2.client.ui.resources.page_pins_menu
import com.nadi2.client.ui.resources.page_pins_open
import com.nadi2.client.ui.resources.page_pins_pin
import com.nadi2.client.ui.resources.page_pins_remove_failed
import com.nadi2.client.ui.resources.page_pins_title
import com.nadi2.client.ui.resources.page_pins_unpin
import com.nadi2.client.ui.resources.page_share_menu
import com.nadi2.client.ui.resources.page_shared_tab
import com.nadi2.client.ui.resources.pages_choose
import com.nadi2.client.ui.resources.pages_delete_failed
import com.nadi2.client.ui.resources.pages_delete_text
import com.nadi2.client.ui.resources.pages_gone
import com.nadi2.client.ui.resources.pages_load_failed
import com.nadi2.client.ui.resources.pages_no_match
import com.nadi2.client.ui.resources.pages_none
import com.nadi2.client.ui.resources.pages_none_in
import com.nadi2.client.ui.resources.pages_none_text
import com.nadi2.client.ui.resources.pages_search
import com.nadi2.client.ui.resources.pages_search_in
import com.nadi2.client.ui.resources.pages_shared_note
import com.nadi2.client.ui.spaces.LocalSpaceName
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** The list of the Space's pages on a computer, with its search over it. [rows] are the Space's chats, which made them. */
@Composable
internal fun PagesSidebar(model: PagesPlaceModel?, rows: List<ChatRow>) = Column(Modifier.fillMaxSize()) {
    PagesTitle(stringResource(Res.string.page_pins_title))
    // Until the Space and what its server can do are known.
    if (model == null) return@Column Spinner()
    key(model) {
        LifecycleResumeEffect(model) {
            model.start()
            onPauseOrDispose { }
        }
        val state by model.state.collectAsState()
        if (state.pages.isNotEmpty() || state.query.isNotEmpty() || model.query.text.isNotEmpty()) SearchField(
            model.query, Modifier.padding(horizontal = Nadi2Spacing.md), placeholder = spaceWords(Res.string.pages_search, Res.string.pages_search_in), onClear = { model.query.clearText() },
        )
        PinProblem(model)
        when {
            state.error != null -> RetryLine(stringResource(Res.string.pages_load_failed), model::refresh)
            state.pages.isNotEmpty() -> PagesRows(model, state, rows)
            !state.ready || state.loading -> Spinner()
            state.query.isNotEmpty() -> ListLine(stringResource(Res.string.pages_no_match, state.query))
            else -> ListLine(spaceWords(Res.string.pages_none, Res.string.pages_none_in))
        }
        PageQuestions(model)
    }
}

/** The title over a list of pages. */
@Composable
private fun PagesTitle(title: String) = Text(
    title, Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = PanelTitleTop, bottom = Nadi2Spacing.md).semantics { heading() },
    color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.title, maxLines = 1,
)

@Composable
private fun ListLine(words: String) = Text(
    words, Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md).semantics { liveRegion = LiveRegionMode.Polite },
    color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
)

/** Says for a moment that a pin could not be changed. */
@Composable
internal fun PinProblem(model: PagesPlaceModel) {
    val pinning = model.pinFailed ?: return
    LaunchedEffect(pinning) {
        delay(NOTICE_MS)
        model.pinFailed = null
    }
    Text(
        stringResource(if (pinning) Res.string.page_pins_failed else Res.string.page_pins_remove_failed),
        Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Polite },
        color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption,
    )
}

private const val NOTICE_MS = 4_000L

/** The bot or the group of [this] that made [page]; null once it is gone. */
internal fun List<ChatRow>.makerOf(page: PageSummary): ChatRow? =
    firstOrNull { if (page.groupId != null) it.kind == ChatRow.Kind.GROUP && it.id == page.groupId else it.kind == ChatRow.Kind.BOT && it.id == page.botId }

@Composable
private fun PagesRows(model: PagesPlaceModel, state: PagesState, rows: List<ChatRow>) {
    val list = rememberLazyListState()
    val atEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index == list.layoutInfo.totalItemsCount - 1 } }
    LaunchedEffect(atEnd, state.more, state.loading, state.loadingMore) { if (atEnd && state.more && !state.moreFailed) model.loadMore() }
    // What was found starts at its top.
    LaunchedEffect(state.query) { list.scrollToItem(0) }
    // At its top the list stays there when a page comes before the first, as when one is pinned. This must run before the list is laid out.
    DisposableEffect(state.pages.firstOrNull()?.id) {
        if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.requestScrollToItem(0)
        onDispose { }
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(state.pages, key = { it.id }) { page ->
            PageListRow(model, page, rows.makerOf(page))
        }
        if (state.moreFailed) item { RetryLine(stringResource(Res.string.pages_load_failed), model::loadMore) } else if (state.loadingMore) item { Spinner() }
    }
}

@Composable
private fun PageListRow(model: PagesPlaceModel, page: PageSummary, maker: ChatRow?) {
    val colors = Nadi2Theme.colors
    val menus = LocalMenuHost.current
    val open = model.host.request?.pageId == page.id
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val title = stringResource(Res.string.page_pins_menu, page.title)
    val items = listOfNotNull(
        MenuItem(stringResource(Res.string.page_pins_open), Nadi2Icons.FileText) { model.open(page) },
        MenuItem(stringResource(Res.string.page_share_menu), Nadi2Icons.Share) { model.share(page) }.takeIf { model.canShare },
        MenuItem(stringResource(if (page.pinned) Res.string.page_pins_unpin else Res.string.page_pins_pin), if (page.pinned) Nadi2Icons.PinOff else Nadi2Icons.Pin) { model.setPinned(page, !page.pinned) }.takeIf { model.canPin },
        MenuItem(stringResource(Res.string.artifact_delete), Nadi2Icons.Trash2, startsGroup = true, destructive = true) { model.askToDelete(page) },
    )
    val menuKey = "page-${page.id}"
    val pinned = stringResource(Res.string.boards_pinned)
    val content: @Composable RowScope.() -> Unit = {
        PageTile(page)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(page.title, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (maker != null) {
                    if (maker.kind == ChatRow.Kind.GROUP) GroupAvatar(maker.memberIds.zip(maker.memberColors, ::AvatarMember), 15.dp) else BotAvatar(maker.color, maker.id, 14.dp)
                    Text(maker.name, Modifier.weight(1f, fill = false), color = colors.faintForeground, style = Nadi2Theme.type.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(rowTime(page.updatedAt), color = colors.faintForeground, style = Nadi2Theme.type.footnote, maxLines = 1)
            }
        }
        if (page.pinned) Nadi2Icon(Nadi2Icons.Pin, 13.dp, colors.faintForeground)
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.row))
            .background(if (open || menus.request?.key == menuKey) colors.sidebarAccent else if (hovered) colors.sidebarHover else Color.Transparent)
            .keyboardOutline(interaction, RoundedCornerShape(Nadi2Radius.row)).hoverable(interaction)
            .opensMenu(title) { anchor, at -> menus.open(MenuRequest(title, items, anchor, at, key = menuKey)) }
            .clickable(interaction, indication = null, role = Role.Button) { model.open(page) }
            .semantics {
                selected = open
                if (page.pinned) stateDescription = pinned
                customActions = accessibilityActions(items)
            }
            .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

/** The page's own icon in white on its colour, as it looks on a home screen. */
@Composable
private fun PageTile(page: PageSummary) = Box(
    Modifier.size(30.dp).clip(RoundedCornerShape(6.75.dp)).background(Brush.verticalGradient(pageColors(page.iconColor, page.id))), contentAlignment = Alignment.Center,
) { Nadi2Icon(PageIcons.of(page.icon), 16.dp, Color.White) }

/** What may be asked about a page of the list. */
@Composable
internal fun PageQuestions(model: PagesPlaceModel) {
    model.sharing?.let { if (Nadi2Theme.isDesktop) PageShareDialog(it) { model.sharing = null } else PageShareSheet(it, { model.sharing = null }, onSendCopy = null) }
    model.deleting?.let { page ->
        Nadi2Dialog(model::keep) {
            ConfirmContent(
                stringResource(Res.string.artifact_delete_title, page.title), stringResource(Res.string.pages_delete_text), stringResource(Res.string.artifact_delete),
                onConfirm = model::delete, onDismiss = model::keep, destructive = true, busy = model.deleteBusy,
                error = if (model.deleteFailed) stringResource(Res.string.pages_delete_failed) else null,
            )
        }
    }
}

/** What stands beside the list of the Space's pages: the open one, or what there is to do. */
@Composable
internal fun PagesPane(model: PagesPlaceModel?, modifier: Modifier = Modifier) {
    if (model == null) return
    // Each Space has its own open page, and nothing of the one before shows while it loads.
    key(model) {
        val state by model.state.collectAsState()
        val gone = model.host.gone
        LaunchedEffect(gone) { if (gone) model.openIsGone() }
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                gone -> PageIsGone()
                model.host.request != null -> PageBesideList(model.host, Modifier.fillMaxSize())
                !state.ready || state.error != null -> Unit
                state.pages.isNotEmpty() -> EmptyLine(stringResource(Res.string.pages_choose))
                state.query.isEmpty() && !state.loading -> EmptyState(spaceWords(Res.string.pages_none, Res.string.pages_none_in), stringResource(Res.string.pages_none_text), icon = Nadi2Icons.FileText, compact = true)
            }
        }
    }
}

/** In the place of a page of a list that was deleted, or that the person may not open any more. */
@Composable
internal fun PageIsGone(modifier: Modifier = Modifier) = Box(modifier, contentAlignment = Alignment.Center) { EmptyLine(stringResource(Res.string.pages_gone)) }

@Composable
private fun EmptyLine(words: String) = Text(
    words, Modifier.padding(Nadi2Spacing.xl).semantics { liveRegion = LiveRegionMode.Polite },
    color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center,
)

/** The list of what others shared with the person, which is of no Space. */
@Composable
internal fun SharedPagesSidebar(shared: SharedPagesModel?) = Column(Modifier.fillMaxSize()) {
    PagesTitle(stringResource(Res.string.page_shared_tab))
    if (shared == null) return@Column Spinner()
    // With one Space there is nothing to tell apart.
    if (LocalSpaceName.current != null) Text(
        stringResource(Res.string.pages_shared_note), Modifier.padding(horizontal = Nadi2Spacing.lg).padding(bottom = Nadi2Spacing.md),
        color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption,
    )
    SharedPagesList(shared)
}

/** The colours of a page's icon, from top to bottom. One without a colour always gets the same of these, as on the web. */
internal fun pageColors(name: String?, pageId: String): List<Color> =
    COLORS[name] ?: COLORS.values.elementAt((pageId.fold(0u) { hash, char -> hash * 31u + char.code.toUInt() } % COLORS.size.toUInt()).toInt())

/** In the server's order, by which a page without a colour finds its own. */
private val COLORS: Map<String, List<Color>> = linkedMapOf(
    "blue" to listOf(Color(0xFF60A5FA), Color(0xFF2563EB)),
    "indigo" to listOf(Color(0xFF818CF8), Color(0xFF4F46E5)),
    "purple" to listOf(Color(0xFFC084FC), Color(0xFF7C3AED)),
    "pink" to listOf(Color(0xFFF472B6), Color(0xFFDB2777)),
    "red" to listOf(Color(0xFFF87171), Color(0xFFDC2626)),
    "orange" to listOf(Color(0xFFFB923C), Color(0xFFEA580C)),
    "yellow" to listOf(Color(0xFFFCD34D), Color(0xFFD97706)),
    "green" to listOf(Color(0xFF34D399), Color(0xFF059669)),
    "teal" to listOf(Color(0xFF2DD4BF), Color(0xFF0D9488)),
    "gray" to listOf(Color(0xFF9CA3AF), Color(0xFF4B5563)),
)
