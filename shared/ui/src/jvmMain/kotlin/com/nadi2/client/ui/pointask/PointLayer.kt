package com.nadi2.client.ui.pointask

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.point.PointHover
import com.nadi2.client.data.point.PointNote
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointRole
import com.nadi2.client.data.point.Pointing
import com.nadi2.client.data.point.PointingState
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.shownLabel
import com.nadi2.client.ui.KeyCap
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.computers.permissionName
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.pointask_area_failed
import com.nadi2.client.ui.resources.pointask_area_needs
import com.nadi2.client.ui.resources.pointask_area_no_password
import com.nadi2.client.ui.resources.pointask_area_no_private
import com.nadi2.client.ui.resources.pointask_area_without
import com.nadi2.client.ui.resources.pointask_box_failed
import com.nadi2.client.ui.resources.pointask_box_without
import com.nadi2.client.ui.resources.pointask_hint_ask
import com.nadi2.client.ui.resources.pointask_hint_bot
import com.nadi2.client.ui.resources.pointask_hint_click
import com.nadi2.client.ui.resources.pointask_hint_close
import com.nadi2.client.ui.resources.pointask_hint_drag
import com.nadi2.client.ui.resources.pointask_hint_mark
import com.nadi2.client.ui.resources.pointask_hint_more
import com.nadi2.client.ui.resources.pointask_hint_pick
import com.nadi2.client.ui.resources.pointask_kind
import com.nadi2.client.ui.resources.pointask_kind_cell
import com.nadi2.client.ui.resources.pointask_kind_event
import com.nadi2.client.ui.resources.pointask_kind_heading
import com.nadi2.client.ui.resources.pointask_kind_image
import com.nadi2.client.ui.resources.pointask_kind_link
import com.nadi2.client.ui.resources.pointask_kind_message
import com.nadi2.client.ui.resources.pointask_kind_paragraph
import com.nadi2.client.ui.resources.pointask_kind_row
import com.nadi2.client.ui.resources.pointask_no_more
import com.nadi2.client.ui.resources.pointask_no_own
import com.nadi2.client.ui.resources.pointask_no_password
import com.nadi2.client.ui.resources.pointask_no_permission
import com.nadi2.client.ui.resources.pointask_no_private
import com.nadi2.client.ui.resources.pointask_no_secret
import com.nadi2.client.ui.resources.pointask_no_unclear
import com.nadi2.client.ui.resources.pointask_no_unreadable
import com.nadi2.client.ui.resources.pointask_open_settings
import com.nadi2.client.ui.resources.pointask_sends_area
import com.nadi2.client.ui.resources.pointask_sends_this
import com.nadi2.client.ui.resources.sharing_not_now
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.filledWith
import com.nadi2.client.ui.theme.menuShadow
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What the person can do about a picture that Nadi Bot is not allowed to take. */
class PictureNeed(val systemVersion: Int, val openSettings: () -> Unit, val later: () -> Unit)

/**
 * What the clear layer over [screen] shows: outlines, what is under the pointer, the bot's own pointer and the
 * keys, and then the question [box]. Only one screen is [here], the one with the keyboard. [pointer] is from the corner of [screen], and null while the pointer is on another one; it is read
 * only to place things, so a pointer that moves composes nothing again. Everything here is drawn over other
 * apps, so nothing in it needs more than a glance.
 */
@Composable
fun PointLayer(state: PointingState, screen: ScreenBox, pointer: () -> DpOffset?, here: Boolean, manyBots: Boolean, iconOf: suspend (processId: Long) -> ImageBitmap?, box: PointBox, need: PictureNeed? = null) {
    val color = botLook(state.bot.color, state.bot.id).color
    Box(Modifier.fillMaxSize()) {
        for (pick in state.picks) Outline(pick.box, screen, color)
        val hover = state.hover
        if (hover is PointHover.Thing) {
            if (state.picks.none(hover.pick::isSameThing)) Outline(hover.pick.box, screen, color)
            if (hover.pick.box.within(screen) != null && here) PickLabel(hover.pick, screen, iconOf, overName = true)
        }
        state.taking?.let {
            Outline(it.box, screen, color)
            if (it.box.within(screen) != null && here) PickLabel(it, screen, iconOf, overName = !box.writing.open)
        }
        state.note?.let {
            Outline(it.box, screen, color)
            if (it.at in screen && !box.writing.open) NoPicture(it, DpOffset((it.at.x - screen.x).dp, (it.at.y - screen.y).dp), need)
        }
        if (!here) return@Box
        val about = state.picks.lastOrNull()?.takeIf { it.box.within(screen) != null }
        QuestionBox(box, state.bot, state.picks, state.taking, state.note?.why, need, Modifier.asked(box.writing.about?.takeIf { it.within(screen) != null } ?: about?.box, screen, pointer))
        if (box.writing.open) {
            if (state.taking == null) about?.let { PickLabel(it, screen, iconOf, overName = false) }
            return@Box
        }
        Hints(manyBots, asks = state.picks.isNotEmpty(), Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp))
        when (hover) {
            is PointHover.Refused -> Notice(refusalText(hover.why), pointer)
            PointHover.TooMany -> Notice(stringResource(Res.string.pointask_no_more, Pointing.MOST_PICKS), pointer)
            else -> Unit
        }
        BotPointer(state.bot.name, color, pointer)
    }
}

@Composable
internal fun Outline(box: ScreenBox, screen: ScreenBox, color: Color, corner: Dp = 6.dp) {
    val shape = RoundedCornerShape(corner)
    Box(
        Modifier.offset((box.x - screen.x).dp, (box.y - screen.y).dp).size(box.width.dp, box.height.dp)
            .background(color.copy(alpha = 0.15f), shape).border(2.dp, color, shape),
    )
}

/** Where the label of a thing starts: above it. Without room there it is inside a large one, and below a small one and the bot's name ([overName]), so that it covers neither. */
private fun labelTop(edge: Dp, height: Dp, overName: Boolean): Dp = when {
    edge >= LABEL_HEIGHT + LABEL_GAP -> edge - LABEL_HEIGHT - LABEL_GAP
    height >= LABEL_HEIGHT * 3 -> edge + LABEL_GAP
    else -> edge + height + (if (overName) BADGE_TOP + BADGE_HEIGHT else 0.dp) + LABEL_GAP
}

@Composable
private fun PickLabel(pick: PointPick, screen: ScreenBox, iconOf: suspend (Long) -> ImageBitmap?, overName: Boolean) {
    val label = pick.source.shownLabel
    val detail = when {
        pick.source.text == null -> stringResource(if (pick.marked) Res.string.pointask_sends_area else Res.string.pointask_sends_this)
        label == pick.source.app -> null
        else -> kindName(pick.source.role)?.let { stringResource(Res.string.pointask_kind, it, label) } ?: label
    }
    AppLabel(pick.processId, pick.source.app, detail, pick.box, screen, iconOf, overName)
}

/** Says of which app the thing in [box] is, with its icon, and what it is. */
@Composable
internal fun AppLabel(processId: Long?, app: String, detail: String?, box: ScreenBox, screen: ScreenBox, iconOf: suspend (Long) -> ImageBitmap?, overName: Boolean) {
    val colors = Nadi2Theme.colors
    val left = (box.x - screen.x).dp
    val top = labelTop((box.y - screen.y).dp, box.height.dp, overName)
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.placed { DpOffset(left, top) }.menuShadow(shape).background(colors.popover, shape).border(Nadi2Layout.hairline, colors.glassStroke, shape)
            .height(LABEL_HEIGHT).padding(horizontal = Nadi2Spacing.sm).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        AppIcon(processId, iconOf)
        // Not known yet for an area that began between things.
        if (app.isNotEmpty()) Text(app, Modifier.widthIn(max = 180.dp), color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        detail?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** Nothing for an app that gives none. */
@Composable
internal fun AppIcon(processId: Long?, iconOf: suspend (Long) -> ImageBitmap?, size: Dp = 18.dp) {
    var icon by remember(processId) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(processId) { icon = processId?.let { iconOf(it) } }
    icon?.let { Image(it, null, Modifier.size(size)) }
}

/** A word for the kind where it helps to tell what is picked: a row is more than the words one points at. */
@Composable
private fun kindName(role: PointRole): String? = when (role) {
    PointRole.MESSAGE -> Res.string.pointask_kind_message
    PointRole.CELL -> Res.string.pointask_kind_cell
    PointRole.ROW -> Res.string.pointask_kind_row
    PointRole.PARAGRAPH -> Res.string.pointask_kind_paragraph
    PointRole.EVENT -> Res.string.pointask_kind_event
    PointRole.HEADING -> Res.string.pointask_kind_heading
    PointRole.LINK -> Res.string.pointask_kind_link
    PointRole.IMAGE -> Res.string.pointask_kind_image
    PointRole.CONTROL, PointRole.TEXT, PointRole.REGION -> null
}?.let { stringResource(it) }

@Composable
private fun refusalText(why: PointRefusal): String = stringResource(
    when (why) {
        PointRefusal.PASSWORD -> Res.string.pointask_no_password
        PointRefusal.PRIVATE -> Res.string.pointask_no_private
        PointRefusal.SECRET -> Res.string.pointask_no_secret
        PointRefusal.OWN_WINDOW -> Res.string.pointask_no_own
        PointRefusal.UNCLEAR -> Res.string.pointask_no_unclear
        PointRefusal.NO_PERMISSION -> Res.string.pointask_no_permission
        PointRefusal.LOCKED, PointRefusal.UNREADABLE, PointRefusal.NO_RECORDING -> Res.string.pointask_no_unreadable
    },
)

/** Why there is no picture of an area, where the person let go of it. */
@Composable
private fun NoPicture(note: PointNote, at: DpOffset, need: PictureNeed?) {
    if (note.why != PointRefusal.NO_RECORDING) return Notice(noPictureText(note.why, Res.string.pointask_area_failed), pointer = { at })
    need ?: return
    Notice(needText(need), pointer = { at }) {
        Text(stringResource(Res.string.pointask_area_without), Modifier.padding(top = Nadi2Spacing.xs), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.control)
        NeedButtons(need)
    }
}

/** [failed] is said where nothing better is known. */
@Composable
private fun noPictureText(why: PointRefusal, failed: StringResource): String = when (why) {
    PointRefusal.PASSWORD -> stringResource(Res.string.pointask_area_no_password)
    PointRefusal.PRIVATE -> stringResource(Res.string.pointask_area_no_private)
    PointRefusal.UNREADABLE, PointRefusal.LOCKED, PointRefusal.NO_RECORDING -> stringResource(failed)
    else -> refusalText(why)
}

@Composable
private fun needText(need: PictureNeed) = stringResource(Res.string.pointask_area_needs, permissionName(ComputerPermission.SCREEN_RECORDING, need.systemVersion))

/** The keyboard stays where the question is written. */
@Composable
private fun NeedButtons(need: PictureNeed) = Row(Modifier.padding(top = 10.dp, bottom = Nadi2Spacing.xs).focusProperties { canFocus = false }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Nadi2Button(stringResource(Res.string.pointask_open_settings), need.openSettings, size = ButtonSize.SMALL)
    Nadi2Button(stringResource(Res.string.sharing_not_now), need.later, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
}

/** Why the question has no picture, in the box in the place of that. */
@Composable
internal fun WithoutPicture(why: PointRefusal, need: PictureNeed?) = Row(
    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 2.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
) {
    val allow = need.takeIf { why == PointRefusal.NO_RECORDING }
    Nadi2Icon(Nadi2Icons.TriangleAlert, 15.dp, Nadi2Theme.colors.warning, Modifier.padding(top = 1.dp))
    Column {
        Text(allow?.let { needText(it) } ?: noPictureText(why, Res.string.pointask_box_failed), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
        Text(stringResource(Res.string.pointask_box_without), Modifier.padding(top = Nadi2Spacing.xs), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.control)
        allow?.let { NeedButtons(it) }
    }
}

/** Why the thing under the pointer cannot be picked, below the pointer. */
@Composable
internal fun Notice(text: String, pointer: () -> DpOffset?, more: @Composable () -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.placed { pointer()?.let { DpOffset(it.x + BADGE_LEFT, it.y + BADGE_TOP + BADGE_HEIGHT + 8.dp) } }.menuShadow(shape).background(colors.popover, shape)
            .border(Nadi2Layout.hairline, colors.glassStroke, shape).widthIn(max = 340.dp).padding(horizontal = 10.dp, vertical = Nadi2Spacing.sm)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Nadi2Icon(Nadi2Icons.TriangleAlert, 15.dp, colors.warning, Modifier.padding(top = 1.dp))
        Column {
            Text(text, color = colors.foreground, style = Nadi2Theme.type.control)
            more()
        }
    }
}

/** The bot's own pointer in place of the system's, with its name. */
@Composable
internal fun BotPointer(name: String, color: Color, pointer: () -> DpOffset?) {
    val badge = filledWith(color)
    Canvas(Modifier.placed(clamped = false) { pointer() }.size(ARROW_SIZE)) {
        scale(density, pivot = Offset.Zero) {
            // Its white edge needs one of its own on a white page.
            drawPath(ARROW, Color.Black.copy(alpha = 0.2f), style = Stroke(5f, join = StrokeJoin.Round))
            drawPath(ARROW, Color.White, style = Stroke(3.5f, join = StrokeJoin.Round))
            drawPath(ARROW, color)
        }
    }
    Box(
        Modifier.placed { pointer()?.let { DpOffset(it.x + BADGE_LEFT, it.y + BADGE_TOP) } }.background(badge.background, CircleShape).height(BADGE_HEIGHT).widthIn(max = 220.dp).padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, color = badge.foreground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What the mouse and the keys do. */
@Composable
private fun Hints(manyBots: Boolean, asks: Boolean, modifier: Modifier) {
    val hints = listOfNotNull(
        stringResource(Res.string.pointask_hint_click) to Res.string.pointask_hint_pick,
        stringResource(Res.string.pointask_hint_drag) to Res.string.pointask_hint_mark,
        "Shift" to Res.string.pointask_hint_more,
        ("Enter" to Res.string.pointask_hint_ask).takeIf { asks },
        ("Tab" to Res.string.pointask_hint_bot).takeIf { manyBots },
        "Esc" to Res.string.pointask_hint_close,
    )
    HintBar(modifier) { for ((key, does) in hints) Hint(key, stringResource(does)) }
}

@Composable
internal fun HintBar(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        modifier.menuShadow(CircleShape).background(colors.popover, CircleShape).border(Nadi2Layout.hairline, colors.glassStroke, CircleShape).height(40.dp).padding(horizontal = Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        content = content,
    )
}

@Composable
internal fun Hint(key: String, does: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    val colors = Nadi2Theme.colors
    KeyCap(key, fill = colors.secondary)
    Text(does, color = colors.mutedForeground, style = Nadi2Theme.type.control, maxLines = 1)
}

/** Puts it [at] a place of the layer, moved only as far as it takes to be all in sight. Not drawn without a place. */
private fun Modifier.placed(clamped: Boolean = true, at: () -> DpOffset?): Modifier = layout { measurable, room ->
    val shown = measurable.measure(Constraints(maxWidth = room.maxWidth, maxHeight = room.maxHeight))
    layout(room.maxWidth, room.maxHeight) {
        val place = at() ?: return@layout
        fun fit(wanted: Dp, size: Int, all: Int, edge: Int = EDGE.roundToPx()): Int {
            val pixels = wanted.toPx().roundToInt()
            return if (clamped) pixels.coerceIn(edge, maxOf(edge, all - size - edge)) else pixels
        }
        shown.place(fit(place.x, shown.width, room.maxWidth), fit(place.y, shown.height, room.maxHeight))
    }
}

/** Puts the question under the thing it is [about], above it where there is no room, and otherwise at the pointer. */
private fun Modifier.asked(about: ScreenBox?, screen: ScreenBox, pointer: () -> DpOffset?): Modifier = layout { measurable, room ->
    val shown = measurable.measure(Constraints(maxWidth = room.maxWidth, maxHeight = room.maxHeight))
    layout(room.maxWidth, room.maxHeight) {
        val height = shown.height.toDp()
        val left: Dp
        val top: Dp
        if (about != null) {
            val edge = (about.y - screen.y).dp
            val label = labelTop(edge, about.height.dp, overName = false)
            val under = maxOf(edge + about.height.dp, label + LABEL_HEIGHT) + BOX_GAP
            left = (about.x - screen.x).dp
            top = if (under + height + EDGE <= room.maxHeight.toDp()) under else minOf(edge, label) - BOX_GAP - height
        } else {
            val at = pointer() ?: DpOffset.Zero
            left = at.x
            top = at.y
        }
        // Neither has room beside something as high as the screen, and then it is over its lower end.
        val lowest = room.maxHeight.toDp() - height - EDGE
        shown.place(left.coerceIn(EDGE, maxOf(EDGE, room.maxWidth.toDp() - shown.width.toDp() - EDGE)).roundToPx(), (if (top < EDGE) lowest else minOf(top, lowest)).coerceAtLeast(EDGE).roundToPx())
    }
}

private val BOX_GAP = 12.dp
private val LABEL_HEIGHT = 32.dp
private val LABEL_GAP = 7.dp
private val BADGE_LEFT = 14.dp
private val BADGE_TOP = 17.dp
private val BADGE_HEIGHT = 22.dp
private val EDGE = 6.dp
private val ARROW_SIZE = 24.dp

/** Its point is where the pointer is. */
private val ARROW = Path().apply {
    moveTo(0f, 0f)
    lineTo(15.4f, 8.6f)
    lineTo(8.4f, 10.6f)
    lineTo(4.4f, 16.8f)
    close()
}
