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
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.ui.components.CountBadge
import com.nadi2.client.ui.components.HoverLabel
import com.nadi2.client.ui.components.HoverLabelPlace
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_all_chats
import com.nadi2.client.ui.resources.home_more_spaces
import com.nadi2.client.ui.resources.home_more_spaces_unread
import com.nadi2.client.ui.resources.home_space_unread
import com.nadi2.client.ui.resources.home_spaces
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.time.Instant

/** Where a tab is in the row's content, in pixels, and how many of its chats are unread. */
@Immutable
internal data class TabPlace(val start: Int, val end: Int, val unread: Int)

/** What the scrolled row hides at each side: the unread total of the badges out of view, or null where no tab is hidden. */
@Immutable
internal data class HiddenTabs(val before: Int?, val after: Int?)

/**
 * The unread chats out of view at each side of a row scrolled by [scroll] of at most [maxScroll],
 * [viewport] wide, whose edge buttons cover [edge] on a side that hides something. A tab's badge is
 * at its end, so a tab cut off there counts as hidden, and one cut off at its start does not.
 * [badge] is how wide a badge is. Each tab counts at one side at most.
 */
internal fun hiddenTabs(places: List<TabPlace>, scroll: Int, maxScroll: Int, viewport: Int, edge: Int, badge: Int): HiddenTabs {
    val from = scroll + edge
    val to = scroll + viewport - edge
    val before = if (scroll > 0) places.filter { it.end - badge < from } else null
    val after = if (scroll < maxScroll) places.filter { it.end > to && (before == null || it !in before) } else null
    return HiddenTabs(before?.sumOf { it.unread }, after?.sumOf { it.unread })
}

/** The picture of a space: a person for the account's first, a grid for the others, as the server gives spaces none of their own. */
internal val ChatSpace.icon: ImageVector get() = if (isDefault) Nadi2Icons.UserRound else Nadi2Icons.LayoutGrid

/**
 * The account's spaces as tabs over the chat list, each with how many of its chats are unread.
 * When they do not fit, the row scrolls sideways and fades at its edges, where a button says how
 * many unread chats are out of view and scrolls to them. On a computer a tab's tooltip has its
 * shortcut. While spaces of several organizations are listed ([origins] names them), a first tab,
 * "All", stands for every chat together, chosen when [selected] is null. With one space there is nothing to choose, so the list leaves this out.
 */
@Composable
fun SpaceTabs(spaces: List<ChatSpace>, selected: String?, now: Instant, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, origins: Map<String, String> = emptyMap()) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val places = remember { mutableStateMapOf<String, TabPlace>() }
    val edgeWidth = if (desktop) 46.dp else 58.dp
    val edge = with(density) { edgeWidth.roundToPx() }
    val badge = with(density) { (if (desktop) 24.dp else 32.dp).roundToPx() }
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
            horizontalArrangement = Arrangement.spacedBy(if (desktop) 2.dp else 4.dp),
        ) {
            if (origins.isNotEmpty()) {
                SpaceTab(stringResource(Res.string.home_all_chats), Nadi2Icons.Inbox, spaces.sumOf { it.unread(now) }, selected == null, shortcut = null, onClick = { onSelect(null) }, Modifier)
            }
            spaces.forEachIndexed { i, space ->
                val unread = space.unread(now)
                SpaceTab(
                    origins[space.spaceId] ?: space.title, space.icon, unread, space.spaceId == selected, shortcut = if (desktop && i < MAX_SHORTCUTS) "\u2318${i + 1}" else null,
                    onClick = { onSelect(space.spaceId) },
                    modifier = Modifier.onPlaced {
                        val start = it.positionInParent().x.roundToInt()
                        places[space.spaceId] = TabPlace(start, start + it.size.width, unread)
                    },
                )
            }
        }
        HorizontalDivider(Modifier.align(Alignment.BottomCenter), Nadi2Layout.hairline, if (desktop) colors.paneDivider else colors.border)
        if (scroll.maxValue in 1..<Int.MAX_VALUE) {
            val hidden = hiddenTabs(
                spaces.mapNotNull { s -> places[s.spaceId]?.copy(unread = s.unread(now)) },
                scroll.value, scroll.maxValue, scroll.viewportSize, edge, badge,
            )
            fun scrollBy(part: Float) = scope.launch { scroll.animateScrollTo((scroll.value + scroll.viewportSize * part).roundToInt()) }
            hidden.before?.let { EdgeButton(it, start = true, Modifier.align(Alignment.CenterStart).width(edgeWidth)) { scrollBy(-SCROLL_PART) } }
            hidden.after?.let { EdgeButton(it, start = false, Modifier.align(Alignment.CenterEnd).width(edgeWidth)) { scrollBy(SCROLL_PART) } }
        }
    }
}

/** How much of the row's width an edge button scrolls by. */
private const val SCROLL_PART = 0.6f

/** Command-1 to Command-9 choose the first nine spaces. */
const val MAX_SHORTCUTS: Int = 9

@Composable
private fun SpaceTab(title: String, icon: ImageVector, unread: Int, selected: Boolean, shortcut: String?, onClick: () -> Unit, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val ink = if (selected || (hovered && desktop)) colors.foreground else colors.mutedForeground
    val weight = if (selected) FontWeight.SemiBold else FontWeight.Medium
    val said = if (unread > 0) stringResource(Res.string.home_space_unread, title, unread.toString()) else title
    val inset = if (desktop) 5.dp else 10.dp
    HoverLabel(if (shortcut != null) "$title $shortcut" else null, HoverLabelPlace.BELOW, modifier) {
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
                    color = ink,
                    style = if (desktop) Nadi2Theme.type.control.copy(fontWeight = weight) else Nadi2Theme.type.secondary.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = weight),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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

/** "+8" and an arrow over a fade, at an edge with more tabs past it. */
@Composable
private fun EdgeButton(unread: Int, start: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val page = colors.background
    val clear = page.copy(alpha = 0f)
    val said = if (unread > 0) stringResource(Res.string.home_more_spaces_unread, unread.toString()) else stringResource(Res.string.home_more_spaces)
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
        if (unread > 0) CountBadge(unread, more = true)
        if (!start) Nadi2Icon(Nadi2Icons.ChevronRight, arrow, colors.mutedForeground)
    }
}
