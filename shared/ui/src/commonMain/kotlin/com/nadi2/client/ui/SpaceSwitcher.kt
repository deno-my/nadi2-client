package com.nadi2.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.nadi2.client.ui.resources.home_spaces
import com.nadi2.client.ui.resources.needs_you_space_menu
import com.nadi2.client.ui.resources.needs_you_space_menu_unread
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource

/** For tests: the blue dot beside the name has no words of its own. */
internal const val UNREAD_ELSEWHERE_TAG = "unread elsewhere"

/** The [SpaceSwitcher] of [list], as [HomeSpaceTabs] is its tabs. */
@Composable
internal fun HomeSpaceSwitcher(list: ChatList, selected: String?, needsYou: NeedsYouState, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, all: Boolean = list.origins.isNotEmpty()) {
    val now by rememberNow(list)
    SpaceSwitcher(list.spaces, selected, now, onSelect, modifier, list.origins, needsYou::needsYou, all)
}

/**
 * The name of the Space that shows, in the middle of a phone's top bar. It opens a menu of what [SpaceTabs] has on a
 * computer: every Space with its unread chats and its red dot, and with [all] first "All", which is chosen while
 * [selected] is null. One dot beside the name tells of the Spaces that do not show: red when something in one waits
 * for the person, or else blue when one has unread chats.
 */
@Composable
internal fun SpaceSwitcher(spaces: List<ChatSpace>, selected: String?, now: Instant, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, origins: Map<String, String> = emptyMap(), needsYou: (ChatSpace) -> Boolean = { false }, all: Boolean = origins.isNotEmpty()) {
    val colors = Nadi2Theme.colors
    val menus = LocalMenuHost.current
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
    val everySpace = spaceTabWords(allChats, spaces.sumOf { it.unread(now) }, spaces.any(needsYou))
    val choices = spaces.map { it to spaceTabWords(origins[it.spaceId] ?: it.title, it.unread(now), needsYou(it)) }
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
                underTitle = true,
            ),
        )
    }
    Row(
        modifier
            .onGloballyPositioned { anchor = it.boundsInRoot() }
            .clip(CircleShape)
            .clickable(role = Role.DropdownList, onClick = open)
            .semantics(mergeDescendants = true) { contentDescription = said }
            .heightIn(min = Nadi2Layout.touchTarget)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            title,
            Modifier.weight(1f, fill = false),
            color = colors.foreground,
            style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Nadi2Icon(Nadi2Icons.ChevronDown, 16.dp, colors.mutedForeground)
        if (waits) NeedsYouNameDot() else if (unread > 0) UnreadDot(Modifier.testTag(UNREAD_ELSEWHERE_TAG))
    }
}
