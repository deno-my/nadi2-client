package com.nadi2.client.ui.boards

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.BoardChoice
import com.nadi2.client.data.boards.BoardItem
import com.nadi2.client.data.boards.StatusGroup
import com.nadi2.client.data.boards.byStatus
import com.nadi2.client.data.boards.choice
import com.nadi2.client.ui.accessibilityActions
import com.nadi2.client.ui.artifacts.ArtifactBots
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.opensMenu
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.board_add_to
import com.nadi2.client.ui.resources.board_card_place
import com.nadi2.client.ui.resources.board_item_menu
import com.nadi2.client.ui.resources.board_move_here
import com.nadi2.client.ui.resources.board_move_to
import com.nadi2.client.ui.resources.board_new_in
import com.nadi2.client.ui.resources.board_no_status
import com.nadi2.client.ui.resources.board_open_item
import com.nadi2.client.ui.resources.item_delete
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The space at the sides of an open board on a computer. */
internal val PageInset = 28.dp

internal const val KANBAN_COLUMN_TAG = "kanban-column-"

/** A board as its views draw it: the items that are looked for, and what can be done with them. */
@Stable
internal class ShownBoard(
    val board: Board,
    val items: List<BoardItem>,
    val words: BoardWords,
    val bots: ArtifactBots,
    val canEdit: Boolean,
    /** The items whose change could not be saved. */
    val notSaved: Set<String> = emptySet(),
    /** The item open beside the board. */
    val openItem: String? = null,
    val onOpen: (BoardItem) -> Unit,
    /** Moves an item to a status; null for none. */
    val onMove: (BoardItem, String?) -> Unit,
    /** Asks for a new item, with the status [String] when one is given. */
    val onNew: (statusId: String?) -> Unit,
    /** Adds an item called so. */
    val onAdd: (name: String) -> Unit,
    val onDelete: (BoardItem) -> Unit,
    /** Hears which status a phone shows, as a new item starts with it. */
    val onStatus: (String?) -> Unit = {},
    /** The board is open beside a chat or over it. */
    val beside: BesideChat? = null,
) {
    /** The space at the sides on a computer. */
    val inset: Dp get() = if (beside == null) PageInset else PanelInset

    /** A required status cannot be taken away. */
    val movesToNone: Boolean get() = board.statusColumn?.required != true
}

/** What can be done with [item], in the menu of a right-click or a long press. */
@Composable
internal fun ShownBoard.menuOf(item: BoardItem): List<MenuItem> {
    val status = board.statusColumn
    val now = status?.let { item.choice(it) }
    val none = stringResource(Res.string.board_no_status)
    return listOfNotNull(
        MenuItem(stringResource(Res.string.board_open_item), Nadi2Icons.ArrowUpRight) { onOpen(item) },
        MenuItem(
            stringResource(Res.string.board_move_to), Nadi2Icons.Kanban,
            children = status?.choices.orEmpty().map { choice -> MenuItem(choice.label, checked = choice.id == now?.id) { if (choice.id != now?.id) onMove(item, choice.id) } } +
                listOfNotNull(MenuItem(none, checked = now == null) { if (now != null) onMove(item, null) }.takeIf { movesToNone }),
        ).takeIf { canEdit && status != null },
        MenuItem(stringResource(Res.string.item_delete), Nadi2Icons.Trash2, startsGroup = true, destructive = true) { onDelete(item) }.takeIf { canEdit },
    )
}

/** Opens [item] when pressed, and its menu from a right-click or a long press. On touch the menu begins at Move to on a Kanban ([moves]). */
@Composable
internal fun Modifier.opensItem(shown: ShownBoard, item: BoardItem, moves: Boolean = false, preview: @Composable () -> Unit): Modifier {
    val menus = LocalMenuHost.current
    val title = stringResource(Res.string.board_item_menu, shown.words.title(item, shown.board))
    val items = shown.menuOf(item)
    val open = item.id == shown.openItem
    return opensMenu(title) { anchor, at -> menus.open(MenuRequest(title, items, anchor, at, preview, openAt = items.firstOrNull { it.children.isNotEmpty() }.takeIf { moves }, key = item.id)) }
        .clickable(role = Role.Button) { shown.onOpen(item) }
        .semantics {
            customActions = accessibilityActions(items.drop(1))
            if (open) selected = true
        }
}

internal val ColumnGap = 8.dp

/** The narrowest a column gets before the Kanban scrolls sideways. */
private val ColumnMin = 148.dp

/** The same beside a chat, where the last column is cut instead and says that there is more. */
private val PanelColumnMin = 264.dp

/** The card that is being dragged: where it is, and over which column. */
@Stable
private class CardDrag {
    var item: BoardItem? by mutableStateOf(null)
    var size: Size by mutableStateOf(Size.Zero)

    /** The pointer, and where in the card it holds it. In the root's coordinates. */
    var pointer: Offset by mutableStateOf(Offset.Zero)
    var held: Offset by mutableStateOf(Offset.Zero)
    val columns = HashMap<String?, Rect>()

    /** The column under the pointer; false first when there is none. */
    val over: Pair<Boolean, String?>
        get() = columns.entries.firstOrNull { (_, bounds) -> pointer.x >= bounds.left && pointer.x < bounds.right }?.let { true to it.key } ?: (false to null)
}

/** A board as a computer's Kanban: a column for each status, and cards that are dragged between them. */
@Composable
internal fun KanbanBoard(shown: ShownBoard, modifier: Modifier = Modifier) {
    val groups = remember(shown.board, shown.items) { shown.board.byStatus(shown.items) }
    val drag = remember(shown.board.id) { CardDrag() }
    val scroll = rememberScrollState()
    val origin = remember { arrayOf(Rect.Zero) }
    val lists = remember(shown.board.id) { HashMap<String?, LazyListState>() }
    drag.columns.keys.retainAll(groups.map { it.choice?.id }.toSet())
    ScrollsAtEdges(drag, scroll) { origin[0] }
    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { origin[0] = it.boundsInRoot() }) {
        val beside = shown.beside
        val inset = shown.inset
        val room = maxWidth - inset * 2
        val width = ((room - ColumnGap * (groups.size - 1)) / groups.size.coerceAtLeast(1)).coerceAtLeast(if (beside == null) ColumnMin else PanelColumnMin)
        val across = with(LocalDensity.current) { Pair((width + ColumnGap).roundToPx(), inset.roundToPx()) }
        ShowsChanged(beside) { itemId, still ->
            val (group, at) = groups.placeOf(itemId) ?: return@ShowsChanged
            val (step, side) = across
            val start = step * group
            // All of the column, with the space beside it where that fits too.
            val end = start + step + side - scroll.viewportSize
            val to = if (scroll.value > start) start else if (scroll.value < end) minOf(end, start) else scroll.value
            if (to != scroll.value) if (still) scroll.scrollTo(to) else scroll.animateScrollTo(to)
            lists[groups[group].choice?.id]?.showWhole(at, still)
        }
        Row(Modifier.fillMaxSize().horizontalScroll(scroll).padding(start = inset, end = inset, top = if (beside == null) 20.dp else 14.dp, bottom = if (beside == null) 20.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(ColumnGap)) {
            for (group in groups) KanbanColumn(shown, group, drag, lists, Modifier.width(width))
        }
        drag.item?.let { item ->
            val density = LocalDensity.current
            val at = drag.pointer - drag.held - origin[0].topLeft
            Box(
                Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }.width(with(density) { drag.size.width.toDp() })
                    .rotate(3f).menuShadow(RoundedCornerShape(Nadi2Radius.inset)).clearAndSetSemantics {},
            ) { ItemCard(item, shown.board, shown.words, shown.bots) }
        }
    }
}

/** Brings the columns past the edge in while a card is held there. */
@Composable
private fun ScrollsAtEdges(drag: CardDrag, scroll: ScrollState, bounds: () -> Rect) {
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    val dragging = drag.item != null
    LaunchedEffect(dragging) {
        while (dragging) {
            withFrameNanos {}
            val area = bounds()
            val step = when {
                drag.pointer.x < area.left + edge -> -edge / 6
                drag.pointer.x > area.right - edge -> edge / 6
                else -> 0f
            }
            if (step != 0f) scroll.scrollTo((scroll.value + step).roundToInt().coerceIn(0, scroll.maxValue))
        }
    }
}

@Composable
private fun KanbanColumn(shown: ShownBoard, group: StatusGroup, drag: CardDrag, lists: MutableMap<String?, LazyListState>, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val id = group.choice?.id
    val list = rememberLazyListState()
    SideEffect { lists[id] = list }
    val name = group.choice?.label ?: stringResource(Res.string.board_no_status)
    val status = shown.board.statusColumn
    val held = drag.item
    val target = held != null && status != null && drag.over == (true to id) && held.choice(status)?.id != id && (id != null || shown.movesToNone)
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val place = pluralStringResource(Res.plurals.board_card_place, group.items.size, name, group.items.size)
    Column(
        modifier.fillMaxHeight().testTag(KANBAN_COLUMN_TAG + (id ?: "none")).onGloballyPositioned { drag.columns[id] = it.boundsInRoot() }.clip(shape).background(colors.boardColumn)
            .then(if (target) Modifier.background(colors.link.copy(alpha = if (colors.isDark) 0.04f else 0.08f)).hairline(colors.link, shape, 1.5.dp) else Modifier)
            .padding(horizontal = 7.dp).padding(top = 7.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(28.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                Modifier.weight(1f).clearAndSetSemantics {
                    contentDescription = place
                    heading()
                },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Dot(shown.board.tintOf(group.choice))
                Line(name, Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), colors.foreground, Modifier.weight(1f, fill = false))
                Text("${group.items.size}", color = colors.mutedForeground, style = Nadi2Theme.type.control)
            }
            if (shown.canEdit) Nadi2IconButton(Nadi2Icons.Plus, stringResource(Res.string.board_new_in, name), { shown.onNew(id) }, tint = colors.mutedForeground, square = true)
        }
        if (target) Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(44.dp).dashed(colors.link), contentAlignment = Alignment.Center) {
            Line(stringResource(Res.string.board_move_here, name), Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), colors.link)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(group.items, key = { it.id }) { item -> DraggedCard(shown, item, drag) }
        }
    }
}

@Composable
private fun DraggedCard(shown: ShownBoard, item: BoardItem, drag: CardDrag) {
    val now by rememberUpdatedState(item)
    val board by rememberUpdatedState(shown)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val lifted = drag.item?.id == item.id
    val drags = shown.canEdit && Nadi2Theme.isDesktop
    val card = @Composable { ItemCard(item, shown.board, shown.words, shown.bots, selected = item.id == shown.openItem, notSaved = item.id in shown.notSaved, working = item.id in shown.beside?.adding.orEmpty()) }
    Box(
        Modifier
            .onGloballyPositioned { place[0] = it }
            .then(
                if (!drags) Modifier else Modifier.pointerInput(item.id) {
                    detectDragGestures(
                        onDragStart = { at ->
                            val on = place[0]?.takeIf { it.isAttached } ?: return@detectDragGestures
                            drag.size = Size(size.width.toFloat(), size.height.toFloat())
                            drag.held = at
                            drag.pointer = on.localToRoot(at)
                            drag.item = now
                        },
                        onDragEnd = {
                            val moved = drag.item
                            val (onColumn, to) = drag.over
                            drag.item = null
                            val status = board.board.statusColumn
                            if (moved != null && onColumn && status != null && moved.choice(status)?.id != to && (to != null || board.movesToNone)) board.onMove(moved, to)
                        },
                        onDragCancel = { drag.item = null },
                    ) { change, _ ->
                        change.consume()
                        place[0]?.takeIf { it.isAttached }?.let { drag.pointer = it.localToRoot(change.position) }
                    }
                },
            )
            .clip(RoundedCornerShape(Nadi2Radius.inset))
            .then(if (lifted) Modifier.dashed(Nadi2Theme.colors.input) else Modifier.opensItem(shown, item, preview = card)),
    ) { Box(Modifier.alpha(if (lifted) 0.3f else 1f)) { card() } }
}

internal fun Modifier.dashed(color: Color): Modifier = drawBehind {
    drawRoundRect(color, cornerRadius = CornerRadius(Nadi2Radius.inset.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
}

/** A board as a phone's Kanban: one status at a time, with a swipe or a press on its name to the next. */
@Composable
internal fun PhoneKanban(shown: ShownBoard, modifier: Modifier = Modifier) {
    val groups = remember(shown.board, shown.items) { shown.board.byStatus(shown.items) }
    if (groups.isEmpty()) return
    val pager = rememberPagerState { groups.size }
    val showing = groups.getOrNull(pager.currentPage)?.choice?.id
    LaunchedEffect(showing) { shown.onStatus(showing) }
    val scope = rememberCoroutineScope()
    val still = LocalReduceMotion.current
    val haptics = LocalHaptics.current
    val lists = remember(shown.board.id) { HashMap<String?, LazyListState>() }
    ShowsChanged(shown.beside) { itemId, instant ->
        val (group, at) = groups.placeOf(itemId) ?: return@ShowsChanged
        if (group != pager.currentPage) if (instant) pager.scrollToPage(group) else pager.animateScrollToPage(group)
        lists[groups[group].choice?.id]?.showWhole(at, instant)
    }
    Column(modifier.fillMaxSize()) {
        StatusPills(shown.board, groups, pager.targetPage.coerceIn(groups.indices)) { at ->
            haptics.perform(HapticMoment.SELECTION)
            scope.launch { if (still) pager.scrollToPage(at) else pager.animateScrollToPage(at) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // The next status looks in at the edge, to say that a swipe leads there.
            val peek = if (groups.size > 1) 24.dp else Nadi2Spacing.lg
            HorizontalPager(
                pager, Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Nadi2Spacing.lg, end = peek), pageSpacing = 10.dp,
                pageSize = PageSize.Fill, beyondViewportPageCount = 1, key = { at -> groups.getOrNull(at)?.choice?.let { "choice ${it.id}" } ?: "none" }, verticalAlignment = Alignment.Top,
            ) { at -> groups.getOrNull(at)?.let { StatusPage(shown, it, lists) } }
        }
    }
}

@Composable
private fun StatusPills(board: Board, groups: List<StatusGroup>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = Nadi2Theme.colors
    val none = stringResource(Res.string.board_no_status)
    val scroll = rememberScrollState()
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).selectableGroup().padding(horizontal = Nadi2Spacing.lg, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        groups.forEachIndexed { at, group ->
            val on = at == selected
            val name = group.choice?.label ?: none
            val place = pluralStringResource(Res.plurals.board_card_place, group.items.size, name, group.items.size)
            Row(
                Modifier.clip(CircleShape).background(if (on) colors.primary else colors.secondary).selectable(on, role = Role.Tab) { onSelect(at) }
                    .semantics(mergeDescendants = true) { contentDescription = place }
                    .height(36.dp).padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (!on) Dot(board.tintOf(group.choice))
                Text(name, Modifier.clearAndSetSemantics {}, color = if (on) colors.primaryForeground else colors.foreground, style = Nadi2Theme.type.controlSmall.copy(fontWeight = FontWeight.Medium), maxLines = 1)
                Text("${group.items.size}", Modifier.clearAndSetSemantics {}, color = if (on) colors.primaryForeground.copy(alpha = 0.7f) else colors.mutedForeground, style = Nadi2Theme.type.controlSmall, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StatusPage(shown: ShownBoard, group: StatusGroup, lists: MutableMap<String?, LazyListState>) {
    val list = rememberLazyListState()
    SideEffect { lists[group.choice?.id] = list }
    val name = group.choice?.label ?: stringResource(Res.string.board_no_status)
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(group.items, key = { it.id }) { item ->
            val card = @Composable { ItemCard(item, shown.board, shown.words, shown.bots, notSaved = item.id in shown.notSaved, working = item.id in shown.beside?.adding.orEmpty()) }
            Box(Modifier.clip(RoundedCornerShape(Nadi2Radius.card)).opensItem(shown, item, moves = true, preview = card)) { card() }
        }
        if (shown.canEdit) item("add") { AddTo(group.choice, name) { shown.onNew(group.choice?.id) } }
    }
}

@Composable
private fun AddTo(choice: BoardChoice?, name: String, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(
        Modifier.fillMaxWidth().clip(shape).hairline(colors.border, shape).clickable(role = Role.Button, onClick = onClick).height(48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Nadi2Icon(Nadi2Icons.Plus, 16.dp, colors.mutedForeground)
        Line(if (choice == null) name else stringResource(Res.string.board_add_to, name), Nadi2Theme.type.secondary, colors.mutedForeground)
    }
}
