package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.needsyou.NeedsYouState
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SpaceMark
import com.nadi2.client.ui.components.UnreadDot
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.NeedsYouNameDot
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_all_chats
import com.nadi2.client.ui.resources.home_space_menu
import com.nadi2.client.ui.resources.home_space_menu_unread
import com.nadi2.client.ui.resources.home_space_unread
import com.nadi2.client.ui.resources.home_spaces
import com.nadi2.client.ui.resources.needs_you_space
import com.nadi2.client.ui.resources.needs_you_space_menu
import com.nadi2.client.ui.resources.needs_you_space_menu_unread
import com.nadi2.client.ui.resources.needs_you_space_unread
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource

/** For tests: the blue dot beside the name has no words of its own. */
internal const val UNREAD_ELSEWHERE_TAG = "unread elsewhere"

/** The picture of a space: a person for the account's first, a grid for the others, as the server gives spaces none of their own. */
internal val ChatSpace.icon: ImageVector get() = if (isDefault) Nadi2Icons.UserRound else Nadi2Icons.LayoutGrid

/** What a screen reader says of a Space to choose: its name [title], and what is in it. */
@Composable
internal fun spaceRowWords(title: String, unread: Int, needsYou: Boolean): String = when {
    needsYou && unread > 0 -> stringResource(Res.string.needs_you_space_unread, title, unread.toString())
    needsYou -> stringResource(Res.string.needs_you_space, title)
    unread > 0 -> stringResource(Res.string.home_space_unread, title, unread.toString())
    else -> title
}

/** The [SpaceSwitcher] of [list]. Every page that is of one Space has the same. */
@Composable
internal fun HomeSpaceSwitcher(list: ChatList, selected: String?, needsYou: NeedsYouState, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, all: Boolean = list.origins.isNotEmpty(), inStrip: Boolean = false) {
    val now by rememberNow(list)
    SpaceSwitcher(list.spaces, selected, now, onSelect, modifier, list.origins, needsYou::needsYou, all, inStrip)
}

/**
 * The name of the Space that shows, in the middle of a phone's top bar, or [inStrip], with its icon, in the top strip of
 * a wide window. It opens a menu of every Space with its unread chats and its red dot, and with [all] first "All", for
 * every chat together, which is chosen while [selected] is null. [origins] names the Spaces while those of several
 * organizations are listed. One dot beside the name tells of the Spaces that do not show: red when something in one
 * waits for the person, or else blue when one has unread chats. With one Space there is nothing to choose, and no name.
 */
@Composable
internal fun SpaceSwitcher(spaces: List<ChatSpace>, selected: String?, now: Instant, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, origins: Map<String, String> = emptyMap(), needsYou: (ChatSpace) -> Boolean = { false }, all: Boolean = origins.isNotEmpty(), inStrip: Boolean = false) {
    val colors = Nadi2Theme.colors
    val menus = LocalMenuHost.current
    val desktopStrip = inStrip && Nadi2Theme.isDesktop
    val menuGap = with(LocalDensity.current) { Nadi2Spacing.xs.toPx() }
    var anchor by remember { mutableStateOf(Rect.Zero) }
    val allChats = stringResource(Res.string.home_all_chats)
    val shown = spaces.firstOrNull { it.spaceId == selected }
    val title = shown?.let { origins[it.spaceId] ?: it.title } ?: allChats
    // "All" shows every Space, so there is none elsewhere.
    val elsewhere = if (shown == null) emptyList() else spaces.filter { it.spaceId != selected }
    val unread = elsewhere.sumOf { it.unread(now) }
    val waits = elsewhere.any(needsYou)
    val said = when {
        waits && unread > 0 -> stringResource(Res.string.needs_you_space_menu_unread, title, unread.toString())
        waits -> stringResource(Res.string.needs_you_space_menu, title)
        unread > 0 -> stringResource(Res.string.home_space_menu_unread, title, unread.toString())
        else -> stringResource(Res.string.home_space_menu, title)
    }
    val menu = stringResource(Res.string.home_spaces)
    val everySpace = spaceRowWords(allChats, spaces.sumOf { it.unread(now) }, spaces.any(needsYou))
    val choices = spaces.map { it to spaceRowWords(origins[it.spaceId] ?: it.title, it.unread(now), needsYou(it)) }
    val open = {
        menus.open(
            MenuRequest(
                menu,
                listOfNotNull(
                    if (all) MenuItem(allChats, Nadi2Icons.Inbox, checked = shown == null, space = SpaceMark(everySpace, spaces.sumOf { it.unread(now) }, spaces.any(needsYou))) { onSelect(null) } else null,
                ) + choices.map { (space, words) ->
                    MenuItem(origins[space.spaceId] ?: space.title, space.icon, checked = space == shown, space = SpaceMark(words, space.unread(now), needsYou(space))) { onSelect(space.spaceId) }
                },
                anchor,
                at = if (inStrip) anchor.bottomLeft + Offset(0f, menuGap) else anchor.bottomLeft,
                roomy = inStrip,
                underTitle = true,
            ),
        )
    }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier
            .onGloballyPositioned { anchor = it.boundsInRoot() }
            .then(
                // As the sidebar button beside it.
                if (desktopStrip) Modifier.clip(RoundedCornerShape(Nadi2Radius.control)).background(if (hovered) colors.accent else Color.Transparent).keyboardOutline(interaction, RoundedCornerShape(Nadi2Radius.control)).hoverable(interaction).clickable(interaction, indication = null, role = Role.DropdownList, onClick = open)
                else Modifier.clip(CircleShape).clickable(role = Role.DropdownList, onClick = open),
            )
            .semantics(mergeDescendants = true) { contentDescription = said }
            .heightIn(min = if (desktopStrip) Nadi2Theme.dimens.iconButton else Nadi2Layout.touchTarget)
            .padding(horizontal = if (inStrip) 10.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (inStrip) Nadi2Icon(shown?.icon ?: Nadi2Icons.Inbox, if (desktopStrip) 14.dp else 17.dp, colors.foreground)
        Text(
            title,
            Modifier.weight(1f, fill = false),
            color = colors.foreground,
            style = (if (desktopStrip) Nadi2Theme.type.control else Nadi2Theme.type.cardTitle).copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Nadi2Icon(Nadi2Icons.ChevronDown, if (desktopStrip) 14.dp else 16.dp, colors.mutedForeground)
        if (waits) NeedsYouNameDot() else if (unread > 0) UnreadDot(Modifier.testTag(UNREAD_ELSEWHERE_TAG))
    }
}
