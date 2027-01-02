package com.nadi2.client.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.NeedsYouNameDot
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import com.nadi2.client.ui.theme.nadi2DialogProperties
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** One choice of a menu. With [children] it opens those instead of doing something. */
class MenuItem(
    val label: String,
    val icon: ImageVector? = null,
    /** Said at the end of the row, such as the time a snooze ends. */
    val detail: String? = null,
    /** On a computer, a line parts this choice from the one before. */
    val startsGroup: Boolean = false,
    /** The one in force among its neighbours, with a check. */
    val checked: Boolean = false,
    /** Deletes something for good: in red. */
    val destructive: Boolean = false,
    val children: List<MenuItem> = emptyList(),
    /** Said under the [children], such as what they cost. */
    val note: String? = null,
    /** This choice is a Space, with its marks. */
    val space: SpaceMark? = null,
    val onClick: () -> Unit = {},
)

/** What the row of a Space says in a menu: its [unread] chats, a red dot when something in it [needsYou], and the [words] for both, with its name. */
@Immutable
class SpaceMark(val words: String, val unread: Int, val needsYou: Boolean)

/** A menu to show over the app. */
class MenuRequest(
    /** What the menu is for, said by screen readers. */
    val title: String,
    val items: List<MenuItem>,
    /** What it opens from, in the root's coordinates. */
    val anchor: Rect,
    /** On a computer, where the pointer was. */
    val at: Offset = anchor.bottomLeft,
    /** On touch, what was pressed, shown above the menu. */
    val preview: (@Composable () -> Unit)? = null,
    /** On touch, the [preview] is as large as it is and stays where it was pressed; otherwise it is as wide as the screen. */
    val previewInPlace: Boolean = false,
    /** On touch, over the choices, such as the emoji to react with. It gets what closes the menu. */
    val top: (@Composable (close: () -> Unit) -> Unit)? = null,
    /** On touch, the choice whose [MenuItem.children] show first. */
    val openAt: MenuItem? = null,
    /** Names what the menu is open for, so it can be marked meanwhile. */
    val key: Any? = null,
    /** On a computer, room for longer choices. */
    val roomy: Boolean = false,
    /** It opens from a title: on touch the menu is under its middle, and a long one scrolls on a computer too. */
    val underTitle: Boolean = false,
)

/** Holds the menu that is open, if any. [MenuLayer] draws it. */
class MenuHost {
    var request: MenuRequest? by mutableStateOf(null)
        private set

    fun open(menu: MenuRequest) {
        request = menu
    }

    fun close() {
        request = null
    }
}

val LocalMenuHost = staticCompositionLocalOf { MenuHost() }

internal const val MENU_LAYER_TAG = "menu-layer"

internal const val SUBMENU_TAG = "submenu"

private val MENU_WIDTH = 188.dp

/** The width of a [MenuRequest.roomy] menu and its submenu. */
private val ROOMY_WIDTH = 232.dp
private val SUBMENU_WIDTH = 178.dp
private val TOUCH_MENU_WIDTH = 262.dp

/** The height a pressed thing keeps over a long menu. */
private val PREVIEW_LEAST = 96.dp

/** The card every menu sits on. */
@Composable
internal fun Modifier.menuSurface(): Modifier {
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.control else Nadi2Radius.card)
    return menuShadow(shape)
        .clip(shape)
        .background(Nadi2Theme.colors.dialog)
        .border(Nadi2Layout.hairline, Nadi2Theme.colors.border, shape)
        .padding(if (desktop) 5.dp else 0.dp)
}

/**
 * One row of a menu: the icon before the words on a computer, after them on touch. The row under
 * the pointer, pressed or focused is white on blue on a computer and takes the accent fill on touch, or the
 * one a menu with keys of its own has [highlighted] does.
 */
@Composable
internal fun MenuChoice(
    icon: ImageVector?,
    label: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    opensMore: Boolean = false,
    highlighted: Boolean? = null,
    /** The choice that is on now: a check at the end. */
    checked: Boolean = false,
    /** Deletes something: the words and icon in red. */
    destructive: Boolean = false,
    /** Has something new: a dot at the end. */
    unread: Boolean = false,
    /** The choice is a Space: its icon comes first on touch too, and its marks stand in line whether or not it is [checked]. */
    space: SpaceMark? = null,
    onClick: () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val lit = pressed || (highlighted ?: (hovered || focused))
    val onBlue = lit && desktop
    val ink = if (onBlue) Color.White else if (destructive) colors.destructive else colors.foreground
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (desktop) Nadi2Layout.controlHeightXs else Nadi2Layout.touchTarget)
            .clip(RoundedCornerShape(if (desktop) Nadi2Radius.mark else 0.dp))
            .background(if (!lit) Color.Transparent else if (desktop) colors.menuHighlight else colors.accent)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .then(if (space == null) Modifier else Modifier.clearAndSetSemantics {
                contentDescription = space.words
                selected = checked
            })
            .padding(horizontal = if (desktop) 6.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if ((desktop || space != null) && icon != null) Nadi2Icon(icon, if (desktop) 14.dp else 20.dp, ink, contentDescription = null)
        Text(label, Modifier.weight(1f), color = ink, style = if (desktop) Nadi2Theme.type.control.copy(lineHeight = 16.sp) else Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, color = if (onBlue) ink else colors.mutedForeground, style = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary, maxLines = 1)
        if (opensMore) Nadi2Icon(Nadi2Icons.ChevronRight, if (desktop) 12.dp else 15.dp, if (onBlue) ink else colors.faintForeground)
        if (unread) NamedUnreadDot()
        if (space?.needsYou == true) NeedsYouNameDot()
        if (space != null && space.unread > 0) CountBadge(space.unread)
        if (checked) Nadi2Icon(Nadi2Icons.Check, if (desktop) 13.dp else 18.dp, if (desktop) ink else colors.link)
        else if (space != null) Spacer(Modifier.width(if (desktop) 13.dp else 18.dp))
        if (!desktop && space == null && icon != null) Nadi2Icon(icon, 20.dp, ink, contentDescription = null)
    }
}

/**
 * The open menu over the whole app, until a choice, a press outside or Escape closes it. On a
 * computer it opens at the pointer, with a submenu beside it and the arrow keys working. On touch
 * the app dims, what was pressed stays bright, and the menu is under it; a submenu takes the
 * menu's place, with a way back.
 */
@Composable
fun MenuLayer(host: MenuHost) {
    val request = host.request ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    val focus = remember { FocusRequester() }
    val still = LocalReduceMotion.current || Nadi2Theme.isDesktop
    val shown = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(Nadi2Motion.DIALOG_MS)) }
    LaunchedEffect(request) { focus.requestFocus() }
    val keys = remember(request) { MenuKeys(request.items) }
    Box(
        Modifier
            .fillMaxSize()
            .testTag(MENU_LAYER_TAG)
            .onGloballyPositioned { origin = it.positionInRoot() }
            .graphicsLayer { alpha = shown.value }
            .semantics { paneTitle = request.title }
            .onKeyEvent { if (it.type == KeyEventType.KeyDown) keys.press(it.key, host::close) else false }
            .focusRequester(focus)
            .focusable()
            .pointerInput(host) {
                awaitEachGesture {
                    if (!awaitFirstDown().isConsumed) host.close()
                }
            }
            .then(if (Nadi2Theme.isDesktop) Modifier else Modifier.background(Nadi2Theme.colors.overlay)),
    ) {
        if (Nadi2Theme.isDesktop) PointerMenu(request, origin, keys, host::close) else TouchMenu(request, origin, host::close)
    }
}

/**
 * Gives a bottom sheet's [content] menus of its own, over the sheet. The app's [MenuLayer] is under
 * every sheet, so a menu opened there from inside one would not be seen.
 */
@Composable
internal fun SheetMenus(content: @Composable () -> Unit) {
    val menus = remember { MenuHost() }
    CompositionLocalProvider(LocalMenuHost provides menus, content = content)
    if (menus.request != null) Dialog(onDismissRequest = menus::close, properties = nadi2DialogProperties()) { MenuLayer(menus) }
}

/** Which row the keys or the pointer are on, and whether the submenu is open. */
private class MenuKeys(private val items: List<MenuItem>) {
    var row by mutableStateOf<Int?>(null)
    var opened by mutableStateOf<Int?>(null)
    var subRow by mutableStateOf<Int?>(null)

    /** The row the keys went to last, which a menu that scrolls brings into view; the pointer's is in view. */
    var reached by mutableStateOf<Int?>(null)
        private set

    /** The row that is being scrolled to. The rows that pass under a pointer at rest meanwhile are not pointed at. */
    private var coming: Int? = null

    suspend fun bring(index: Int, view: BringIntoViewRequester) {
        coming = index
        try {
            view.bringIntoView()
            withFrameNanos {}
        } finally {
            if (coming == index) coming = null
        }
    }

    fun over(index: Int) {
        if (coming != null) return
        row = index
        reached = null
        opened = index.takeIf { items[it].children.isNotEmpty() }
        subRow = null
    }

    fun press(key: Key, close: () -> Unit): Boolean {
        val children = opened?.let { items[it].children }
        val inSubmenu = children != null && subRow != null
        when (key) {
            Key.Escape -> close()
            Key.DirectionDown, Key.DirectionUp -> {
                val step = if (key == Key.DirectionDown) 1 else -1
                if (inSubmenu) {
                    subRow = (subRow!! + step).mod(children.size)
                } else {
                    opened = null
                    row = row?.let { (it + step).mod(items.size) } ?: if (step > 0) 0 else items.lastIndex
                    reached = row
                }
            }
            Key.DirectionRight -> openSubmenu()
            Key.DirectionLeft -> {
                opened = null
                subRow = null
            }
            Key.Enter, Key.NumPadEnter, Key.Spacebar -> when {
                inSubmenu -> {
                    close()
                    children[subRow!!].onClick()
                }
                row != null && items[row!!].children.isNotEmpty() -> openSubmenu()
                row != null -> {
                    close()
                    items[row!!].onClick()
                }
            }
            else -> return false
        }
        return true
    }

    private fun openSubmenu() {
        val on = row?.takeIf { items[it].children.isNotEmpty() } ?: return
        opened = on
        subRow = 0
    }
}

/** Keeps presses on a panel from closing the menu. */
private fun Modifier.keepsMenuOpen() = pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }

@Composable
private fun PointerMenu(request: MenuRequest, origin: Offset, keys: MenuKeys, close: () -> Unit) {
    // Where each row that opens a submenu is in the menu, so its submenu opens beside that row.
    val submenuTops = remember(request) { mutableStateMapOf<Int, Float>() }
    // The keys move the highlight themselves; the rows take no focus of their own.
    val row = Modifier.focusProperties { canFocus = false }
    val opened = keys.opened?.let { request.items[it] }
    val submenuTop = keys.opened?.let { submenuTops[it] } ?: 0f
    Layout(
        content = {
            Column(Modifier.width(if (request.roomy) ROOMY_WIDTH else MENU_WIDTH).testTag(MENU_TAG).keepsMenuOpen().menuSurface().then(if (request.underTitle) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
                request.items.forEachIndexed { i, item ->
                    if (item.startsGroup) MenuLine()
                    val view = remember { BringIntoViewRequester() }
                    if (keys.reached == i) LaunchedEffect(Unit) { keys.bring(i, view) }
                    MenuChoice(
                        item.icon, item.label,
                        row.bringIntoViewRequester(view).onPointerEnter { keys.over(i) }.onPlaced { if (item.children.isNotEmpty()) submenuTops[i] = it.positionInParent().y },
                        detail = item.detail, opensMore = item.children.isNotEmpty(), highlighted = keys.row == i, checked = item.checked, destructive = item.destructive, space = item.space,
                    ) {
                        if (item.children.isEmpty()) {
                            close()
                            item.onClick()
                        } else {
                            keys.over(i)
                        }
                    }
                }
            }
            if (opened != null) {
                Column(Modifier.width(if (request.roomy) ROOMY_WIDTH else SUBMENU_WIDTH).testTag(SUBMENU_TAG).keepsMenuOpen().menuSurface().verticalScroll(rememberScrollState())) {
                    opened.children.forEachIndexed { i, item ->
                        if (item.startsGroup) MenuLine()
                        MenuChoice(
                            item.icon, item.label, row.onPointerEnter { keys.subRow = i },
                            detail = item.detail, highlighted = keys.subRow == i, checked = item.checked, destructive = item.destructive,
                        ) {
                            close()
                            item.onClick()
                        }
                    }
                    opened.note?.let { MenuNote(it) }
                }
            }
        },
    ) { measurables, constraints ->
        val margin = 8.dp.roundToPx()
        val panels = measurables.map { it.measure(Constraints(maxHeight = (constraints.maxHeight - margin * 2).coerceAtLeast(0))) }
        val (width, height) = constraints.maxWidth to constraints.maxHeight
        fun top(y: Float, panelHeight: Int) = y.roundToInt().coerceAtMost(height - margin - panelHeight).coerceAtLeast(margin)
        layout(width, height) {
            val menu = panels[0]
            val at = request.at - origin
            val left = at.x.roundToInt().let { if (it + menu.width + margin <= width) it else it - menu.width }.coerceAtLeast(margin)
            val top = top(at.y, menu.height)
            menu.place(left, top)
            panels.getOrNull(1)?.let { submenu ->
                // Against the menu's right edge, or its left one when there is no room on the right.
                val beside = left + menu.width
                val x = if (beside + submenu.width + margin <= width) beside else (left - submenu.width).coerceAtLeast(margin)
                // Its first row is level with the row it opens from, higher only where the window ends.
                submenu.place(x, top(top + submenuTop, submenu.height))
            }
        }
    }
}

/** Words under a menu's choices. */
@Composable
private fun MenuNote(text: String) {
    val desktop = Nadi2Theme.isDesktop
    if (desktop) MenuLine() else HorizontalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
    Text(text, Modifier.padding(horizontal = if (desktop) 6.dp else 16.dp, vertical = if (desktop) 4.dp else 10.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
}

@Composable
private fun TouchMenu(request: MenuRequest, origin: Offset, close: () -> Unit) {
    val colors = Nadi2Theme.colors
    var submenu by remember(request) { mutableStateOf(request.openAt) }
    Layout(
        content = {
            val shape = RoundedCornerShape(Nadi2Radius.card + 2.dp)
            Box(Modifier.keepsMenuOpen().clip(shape).background(colors.dialog)) { request.preview?.invoke() }
            Column(Modifier.width(TOUCH_MENU_WIDTH).testTag(MENU_TAG).keepsMenuOpen().menuSurface().verticalScroll(rememberScrollState())) {
                val open = submenu
                if (open == null) request.top?.invoke(close)
                if (open != null) {
                    val back = stringResource(Res.string.common_back)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(Nadi2Layout.touchTarget)
                            .clickable(role = Role.Button) { submenu = null }
                            .semantics { contentDescription = "$back, ${open.label}" }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Nadi2Icon(Nadi2Icons.ChevronLeft, 16.dp, colors.mutedForeground)
                        Text(open.label, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                    }
                }
                (open?.children ?: request.items).forEachIndexed { i, item ->
                    if (item.startsGroup) {
                        // A band between groups, as iOS menus have.
                        Box(Modifier.fillMaxWidth().height(8.dp).background(colors.accent))
                    } else if (i > 0 || open != null) {
                        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
                    }
                    MenuChoice(item.icon, item.label, detail = item.detail, opensMore = item.children.isNotEmpty(), checked = item.checked, destructive = item.destructive, space = item.space) {
                        if (item.children.isEmpty()) {
                            close()
                            item.onClick()
                        } else {
                            submenu = item
                        }
                    }
                }
                open?.note?.let { MenuNote(it) }
            }
        },
    ) { measurables, constraints ->
        val side = 12.dp.roundToPx()
        // Clear of the status bar and the home indicator.
        val margin = 48.dp.roundToPx()
        val gap = 10.dp.roundToPx()
        if (request.previewInPlace) {
            val room = constraints.maxHeight - margin * 2 - gap
            val menu = measurables[1].measure(Constraints(maxHeight = (room - PREVIEW_LEAST.roundToPx()).coerceAtLeast(0)))
            val preview = measurables[0].measure(Constraints(maxWidth = (constraints.maxWidth - side * 2).coerceAtLeast(0), maxHeight = (room - menu.height).coerceAtLeast(0)))
            return@Layout layout(constraints.maxWidth, constraints.maxHeight) {
                val x = (request.anchor.left - origin.x).roundToInt().coerceAtMost(constraints.maxWidth - side - preview.width).coerceAtLeast(side)
                val y = (request.anchor.top - origin.y).roundToInt().coerceAtMost(constraints.maxHeight - margin - menu.height - gap - preview.height).coerceAtLeast(margin)
                preview.place(x, y)
                // From the picture's left edge, or its right one where there is no room.
                val fits = x + menu.width <= constraints.maxWidth - side
                menu.place((if (fits) x else x + preview.width - menu.width).coerceAtLeast(side), y + preview.height + gap)
            }
        }
        val preview = measurables[0].measure(Constraints.fixedWidth((constraints.maxWidth - side * 2).coerceAtLeast(0)))
        val menu = measurables[1].measure(Constraints(maxHeight = (constraints.maxHeight - margin * 2 - gap - preview.height).coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val lowest = constraints.maxHeight - margin - menu.height - gap - preview.height
            // Under a button, and to its side of the screen; over anything as wide as the screen.
            val anchor = request.anchor
            if (request.underTitle) {
                val under = (anchor.bottom - origin.y).roundToInt() + 6.dp.roundToPx()
                val x = (anchor.center.x - origin.x).roundToInt() - menu.width / 2
                menu.place(x.coerceIn(side, (constraints.maxWidth - side - menu.width).coerceAtLeast(side)), under.coerceAtMost(constraints.maxHeight - margin - menu.height).coerceAtLeast(margin))
                return@layout
            }
            val button = anchor.width < constraints.maxWidth / 2
            val top = ((if (button) anchor.bottom else anchor.top) - origin.y).roundToInt().coerceAtMost(lowest).coerceAtLeast(margin)
            val right = constraints.maxWidth - side - menu.width
            val left = if (button && anchor.center.x - origin.x > constraints.maxWidth / 2) (anchor.right - origin.x).roundToInt() - menu.width else side
            preview.place(side, top)
            menu.place(left.coerceIn(side, right.coerceAtLeast(side)), top + preview.height + (if (button) 0 else gap))
        }
    }
}

/**
 * Opens a menu for what this is on: from a right-click on a computer, from a long press on touch.
 * [open] gets the bounds it opens from and where it was pressed, in the root's coordinates.
 */
@Composable
internal fun Modifier.opensMenu(label: String, open: (anchor: Rect, at: Offset) -> Unit): Modifier {
    val latest by rememberUpdatedState(open)
    val haptics = LocalHaptics.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun openAt(position: Offset?) {
        val on = place[0]?.takeIf { it.isAttached } ?: return
        val bounds = on.boundsInRoot()
        latest(bounds, position?.let(on::localToRoot) ?: bounds.center)
    }
    return onGloballyPositioned { place[0] = it }
        .semantics { onLongClick(label) { openAt(null); true } }
        .then(
            if (Nadi2Theme.isDesktop) {
                Modifier.onSecondaryPress { openAt(it) }
            } else {
                Modifier.onLongPress {
                    haptics.perform(HapticMoment.IMPACT)
                    openAt(null)
                }
            },
        )
}

@Composable
private fun Modifier.onPointerEnter(action: () -> Unit): Modifier {
    val latest by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) if (awaitPointerEvent().type == PointerEventType.Enter) latest()
        }
    }
}

/** Takes the right-click before what is inside does, such as a text selection with a menu of its own, but not where [leaves] says so. */
@Composable
internal fun Modifier.onSecondaryPress(leaves: (Offset) -> Boolean = { false }, action: (Offset) -> Unit): Modifier {
    val latest by rememberUpdatedState(action)
    val left by rememberUpdatedState(leaves)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed && !left(event.changes.first().position)) {
                    event.changes.forEach { it.consume() }
                    latest(event.changes.first().position)
                }
            }
        }
    }
}

/** A long press anywhere, also on a link or a button inside, which then does not act on the release, but not where [leaves] says so. */
@Composable
internal fun Modifier.onLongPress(leaves: (Offset) -> Boolean = { false }, action: () -> Unit): Modifier {
    val latest by rememberUpdatedState(action)
    val left by rememberUpdatedState(leaves)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!left(down.position) && awaitLongPressOrCancellation(down.id) != null) {
                latest()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }
}
