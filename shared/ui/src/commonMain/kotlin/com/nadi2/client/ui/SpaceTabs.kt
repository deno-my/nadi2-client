package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.ui.components.CountBadge
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.NeedsYouNameDot
import com.nadi2.client.data.needsyou.NeedsYouState
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_all_chats
import com.nadi2.client.ui.resources.home_more_spaces
import com.nadi2.client.ui.resources.home_more_spaces_unread
import com.nadi2.client.ui.resources.home_space_unread
import com.nadi2.client.ui.resources.home_spaces
import com.nadi2.client.ui.resources.needs_you_more_spaces
import com.nadi2.client.ui.resources.needs_you_more_spaces_unread
import com.nadi2.client.ui.resources.needs_you_space
import com.nadi2.client.ui.resources.needs_you_space_unread
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.time.Instant

/** Where a tab is in the row's content, in pixels, how many of its chats are unread, and whether something in it needs the person. */
@Immutable
internal data class TabPlace(val start: Int, val end: Int, val unread: Int, val needsYou: Boolean = false)

/**
 * What the scrolled row hides at each side: the unread total of the badges out of view, or null
 * where no tab is hidden, and whether the red dot of a tab is out of view there.
 */
@Immutable
internal data class HiddenTabs(val before: Int?, val after: Int?, val needsYouBefore: Boolean = false, val needsYouAfter: Boolean = false)

/**
 * The unread chats out of view at each side of a row scrolled by [scroll] of at most [maxScroll],
 * [viewport] wide, whose edge buttons cover [edge] on a side that hides something. A tab's badge is
 * at its end, so a tab cut off there counts as hidden, and one cut off at its start does not.
 * [badge] is how wide a badge is. Each tab counts at one side at most. A red dot is [dot] wide and
 * stands before the badge, so it can be out of view at the start while the badge is not.
 */
internal fun hiddenTabs(places: List<TabPlace>, scroll: Int, maxScroll: Int, viewport: Int, edge: Int, badge: Int, dot: Int = 0): HiddenTabs {
    val from = scroll + edge
    val to = scroll + viewport - edge
    val before = if (scroll > 0) places.filter { it.end - badge < from } else null
    val after = if (scroll < maxScroll) places.filter { it.end > to && (before == null || it !in before) } else null
    return HiddenTabs(
        before?.sumOf { it.unread }, after?.sumOf { it.unread },
        needsYouBefore = scroll > 0 && places.any { it.needsYou && it.end - (if (it.unread > 0) badge else 0) - dot < from },
        needsYouAfter = after.orEmpty().any { it.needsYou },
    )
}

/** The picture of a space: a person for the account's first, a grid for the others, as the server gives spaces none of their own. */
internal val ChatSpace.icon: ImageVector get() = if (isDefault) Nadi2Icons.UserRound else Nadi2Icons.LayoutGrid

/**
 * The account's spaces as tabs over the chat list, each with how many of its chats are unread, and
 * a red dot where [needsYou] says that something in it waits for the person.
 * When they do not fit, the row scrolls sideways and fades at its edges, where a button says how
 * many unread chats are out of view, has the dot of a tab out of view, and scrolls to them. While spaces of several organizations are listed ([origins] names them), a first tab,
 * "All", stands for every chat together, chosen when [selected] is null; [all] is false on a page of one Space alone.
 * With one space there is nothing to choose, so the list leaves this out. [inStrip] is the row in the top strip of a
 * computer's window, where the chosen tab's line lies on the panel's edge.
 */
@Composable
fun SpaceTabs(spaces: List<ChatSpace>, selected: String?, now: Instant, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, origins: Map<String, String> = emptyMap(), needsYou: (ChatSpace) -> Boolean = { false }, all: Boolean = origins.isNotEmpty(), inStrip: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val places = remember { mutableStateMapOf<String, TabPlace>() }
    // Wide enough for the dot at both sides, so nothing moves as tabs with one go in and out of view.
    val edgeWidth = if (spaces.any(needsYou)) (if (desktop) 64.dp else 80.dp) else if (desktop) 46.dp else 58.dp
    val edge = with(density) { edgeWidth.roundToPx() }
    val badge = with(density) { (if (desktop) 24.dp else 32.dp).roundToPx() }
    val dot = with(density) { (if (desktop) 13.dp else 18.dp).roundToPx() }
    val label = stringResource(Res.string.home_spaces)
    // The chosen tab scrolls clear of the edge buttons.
    LaunchedEffect(selected, scroll.maxValue) {
        val place = places[selected] ?: return@LaunchedEffect
        val most = place.start - edge
        val least = place.end - scroll.viewportSize + edge
        if (scroll.value > most) scroll.animateScrollTo(most.coerceAtLeast(0)) else if (scroll.value < least) scroll.animateScrollTo(least)
    }
    Box(modifier.fillMaxWidth().height(if (desktop) 36.dp else Nadi2Layout.touchTarget)) {
        Row(
            Modifier
                .fillMaxHeight()
                .horizontalScroll(scroll)
                .padding(horizontal = 6.dp)
                .selectableGroup()
                .semantics { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(if (inStrip) 8.dp else if (desktop) 2.dp else 4.dp),
        ) {
            if (all) {
                SpaceTab(stringResource(Res.string.home_all_chats), Nadi2Icons.Inbox, spaces.sumOf { it.unread(now) }, spaces.any(needsYou), selected == null, onClick = { onSelect(null) }, Modifier)
            }
            spaces.forEachIndexed { i, space ->
                val unread = space.unread(now)
                val waits = needsYou(space)
                SpaceTab(
                    origins[space.spaceId] ?: space.title, space.icon, unread, waits, space.spaceId == selected,
                    onClick = { onSelect(space.spaceId) },
                    modifier = Modifier.onPlaced {
                        val start = it.positionInParent().x.roundToInt()
                        places[space.spaceId] = TabPlace(start, start + it.size.width, unread, waits)
                    },
                )
            }
        }
        if (!inStrip) HorizontalDivider(Modifier.align(Alignment.BottomCenter), Nadi2Layout.hairline, if (desktop) colors.paneDivider else colors.border)
        val under = if (inStrip) colors.rail else colors.background
        if (scroll.maxValue in 1..<Int.MAX_VALUE) {
            val hidden = hiddenTabs(
                spaces.mapNotNull { s -> places[s.spaceId]?.copy(unread = s.unread(now), needsYou = needsYou(s)) },
                scroll.value, scroll.maxValue, scroll.viewportSize, edge, badge, dot,
            )
            fun scrollBy(part: Float) = scope.launch { scroll.animateScrollTo((scroll.value + scroll.viewportSize * part).roundToInt()) }
            hidden.before?.let { EdgeButton(it, hidden.needsYouBefore, start = true, under, Modifier.align(Alignment.CenterStart).width(edgeWidth)) { scrollBy(-SCROLL_PART) } }
            hidden.after?.let { EdgeButton(it, hidden.needsYouAfter, start = false, under, Modifier.align(Alignment.CenterEnd).width(edgeWidth)) { scrollBy(SCROLL_PART) } }
        }
    }
}

/**
 * The [SpaceTabs] of [list], each with its own count. [selected] is the space that shows, or null
 * for the unified inbox's "All". Every page that is of one space is under the same row.
 */
@Composable
internal fun HomeSpaceTabs(list: ChatList, selected: String?, needsYou: NeedsYouState, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, all: Boolean = list.origins.isNotEmpty(), inStrip: Boolean = false) {
    val now by rememberNow(list)
    SpaceTabs(list.spaces, selected, now, onSelect, modifier, list.origins, needsYou::needsYou, all, inStrip)
}

/** The widest a name in a tab gets, so that a long one leaves room for the tabs beside it. */
private val TabTitleWidth = 220.dp

/** How much of the row's width an edge button scrolls by. */
private const val SCROLL_PART = 0.6f

@Composable
private fun SpaceTab(title: String, icon: ImageVector, unread: Int, needsYou: Boolean, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val ink = if (selected || (hovered && desktop)) colors.foreground else colors.mutedForeground
    val weight = if (selected) FontWeight.SemiBold else FontWeight.Medium
    val said = when {
        needsYou && unread > 0 -> stringResource(Res.string.needs_you_space_unread, title, unread.toString())
        needsYou -> stringResource(Res.string.needs_you_space, title)
        unread > 0 -> stringResource(Res.string.home_space_unread, title, unread.toString())
        else -> title
    }
    val inset = if (desktop) 5.dp else 10.dp
    Box(modifier) {
        Box(
            Modifier
                .fillMaxHeight()
                .background(if (pressed && desktop) colors.accent else Color.Transparent)
                .hoverable(interaction)
                .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = said },
        ) {
            Row(
                Modifier.align(Alignment.Center).padding(horizontal = inset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (desktop) 5.dp else 6.dp),
            ) {
                Nadi2Icon(icon, if (desktop) 14.dp else 17.dp, ink)
                Text(
                    title,
                    Modifier.widthIn(max = TabTitleWidth),
                    color = ink,
                    style = if (desktop) Nadi2Theme.type.control.copy(fontWeight = weight) else Nadi2Theme.type.secondary.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = weight),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (needsYou) NeedsYouNameDot()
                if (unread > 0) CountBadge(unread)
            }
            if (selected) {
                Spacer(
                    Modifier
                        .matchParentSize()
                        .padding(horizontal = inset)
                        .wrapContentHeight(Alignment.Bottom)
                        .height(2.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.foreground),
                )
            }
        }
    }
}

/** "+8" and an arrow over a fade, at an edge with more tabs past it, with the red dot when one of them [needsYou]. */
@Composable
private fun EdgeButton(unread: Int, needsYou: Boolean, start: Boolean, page: Color, modifier: Modifier, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val clear = page.copy(alpha = 0f)
    val said = when {
        needsYou && unread > 0 -> stringResource(Res.string.needs_you_more_spaces_unread, unread.toString())
        needsYou -> stringResource(Res.string.needs_you_more_spaces)
        unread > 0 -> stringResource(Res.string.home_more_spaces_unread, unread.toString())
        else -> stringResource(Res.string.home_more_spaces)
    }
    // The last of the width is the fade; the rest is solid, so the count is read over nothing.
    val stops = if (start) arrayOf(0.75f to page, 1f to clear) else arrayOf(0f to clear, 0.25f to page)
    Row(
        modifier
            .fillMaxHeight()
            .padding(bottom = Nadi2Layout.hairline)
            .background(Brush.horizontalGradient(*stops))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = said }
            .padding(start = if (start) 2.dp else 0.dp, end = if (start) 0.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (start) Arrangement.Start else Arrangement.End,
    ) {
        val arrow = if (Nadi2Theme.isDesktop) 14.dp else 18.dp
        if (start) Nadi2Icon(Nadi2Icons.ChevronLeft, arrow, colors.mutedForeground)
        if (needsYou) NeedsYouNameDot(Modifier.padding(end = if (unread > 0) 4.dp else 0.dp))
        if (unread > 0) CountBadge(unread, more = true)
        if (!start) Nadi2Icon(Nadi2Icons.ChevronRight, arrow, colors.mutedForeground)
    }
}
