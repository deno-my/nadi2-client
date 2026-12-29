package com.nadi2.client.ui.components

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.NeedsYouWords
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_unread
import com.nadi2.client.ui.resources.home_working
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * A list heading such as "Pinned" or a space's name: muted, semibold on touch and medium on
 * desktop, with an optional icon before it, and after it how many it holds ([count]) and a chevron
 * for sections that fold: down when open, to the side when [folded].
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    collapsible: Boolean = false,
    folded: Boolean = false,
    count: Int? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val style = if (desktop) {
        Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium)
    } else {
        Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold)
    }
    val iconSize = if (desktop) 12.dp else 14.dp
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(
                start = if (desktop) 20.dp else Nadi2Spacing.lg,
                end = if (desktop) 20.dp else Nadi2Spacing.lg,
                top = if (desktop) 14.dp else Nadi2Spacing.lg,
                bottom = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Nadi2Icon(icon, iconSize, colors.mutedForeground)
        Text(title, color = colors.mutedForeground, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null) Text(count.toString(), color = colors.faintForeground, style = style.copy(fontWeight = FontWeight.Normal))
        if (collapsible) {
            Nadi2Icon(if (folded) Nadi2Icons.ChevronRight else Nadi2Icons.ChevronDown, iconSize, colors.faintForeground)
        }
    }
}

/**
 * One chat in a list: avatar, name, the time on the right, and the last message below. An
 * unread chat shows a bolder name, a blue dot after the time and its last message in full colour. On desktop
 * the row is an inset pill that takes the selected fill when [selected]. While the bot is
 * [working] the last message gives way to "Working…". A resting bot in [avatar] turns toward the
 * pointer while it is over the row.
 *
 * On a computer [hoverAction] takes the time's place while the pointer is over the row, and
 * [menuOpen] gives the row whose menu is open the selected fill.
 */
@Composable
fun ChatRowItem(
    name: String,
    preview: String,
    time: String,
    unread: Boolean,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    working: Boolean = false,
    menuOpen: Boolean = false,
    hoverAction: (@Composable () -> Unit)? = null,
    /** One line high: the name, with no time and no last message. */
    compact: Boolean = false,
    /** A card in the chat waits for the person: the row says so in place of the last message, until it is answered. */
    needsYou: Boolean = false,
    /** Where the chat is, after its name, in a list that mixes organizations. */
    origin: String? = null,
    /** The words searched for, brought out of [preview], which then takes two lines on a phone. */
    highlight: String = "",
    onClick: () -> Unit = {},
    avatar: @Composable () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val dimens = Nadi2Theme.dimens
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pointer = remember { HoverPointer() }
    val fill = when {
        selected || menuOpen -> colors.sidebarAccent
        hovered && desktop -> colors.sidebarHover
        else -> Color.Transparent
    }
    val showUnread = unread && !selected
    val nameWeight = if (showUnread) FontWeight.SemiBold else FontWeight.Medium
    val nameStyle = if (desktop) (if (compact) type.body.copy(lineHeight = 20.sp) else type.cardTitle).copy(fontWeight = nameWeight) else type.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = nameWeight)
    val timeStyle = if (desktop) type.footnote else type.caption
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = dimens.chatRowInset)
            .clip(RoundedCornerShape(if (desktop) Nadi2Radius.row else 0.dp))
            .background(fill)
            .hoverable(interaction)
            .followedByAvatars(pointer)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(if (compact) PaddingValues(horizontal = 10.dp, vertical = 4.dp) else dimens.chatRowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HoverFollow(pointer, avatar)
        Spacer(Modifier.width(if (compact && desktop) 10.dp else dimens.chatRowGap))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f, fill = false), color = colors.foreground, style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (origin != null) {
                        Text(origin, Modifier.weight(1f, fill = false).padding(start = 6.dp), color = colors.mutedForeground, style = timeStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (hoverAction != null && hovered && desktop) {
                    Spacer(Modifier.width(Nadi2Spacing.sm))
                    // Taller than the line it is on; the row keeps its height.
                    Box(Modifier.height(with(LocalDensity.current) { nameStyle.lineHeight.toDp() }).wrapContentHeight(unbounded = true)) { hoverAction() }
                } else if (time.isNotEmpty() && !compact) {
                    Spacer(Modifier.width(Nadi2Spacing.sm))
                    Text(time, color = if (selected || menuOpen) colors.sidebarAccentFaint else colors.faintForeground, style = timeStyle, maxLines = 1, softWrap = false)
                }
                if (showUnread) {
                    Spacer(Modifier.width(Nadi2Spacing.sm))
                    UnreadDot()
                }
            }
            // A compact row keeps only the state that matters.
            if (compact && !working && !needsYou) return@Column
            if (!desktop) Spacer(Modifier.height(Nadi2Spacing.xxs))
            if (needsYou) {
                NeedsYouWords(type.secondary, if (desktop) 13.dp else 15.dp)
                return@Column
            }
            Text(
                if (working) AnnotatedString(stringResource(Res.string.home_working)) else highlighted(preview, highlight, SpanStyle(color = colors.foreground, fontWeight = FontWeight.SemiBold)),
                color = when {
                    working -> colors.statusWorking
                    showUnread -> colors.foreground
                    else -> colors.mutedForeground
                },
                style = if (working) type.secondary.copy(fontWeight = FontWeight.SemiBold) else type.secondary,
                maxLines = if (highlight.isNotEmpty() && !desktop) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** [text] with each place [words] is found, in any case, in [style]. */
internal fun highlighted(text: String, words: String, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text)
    if (words.isEmpty()) return@buildAnnotatedString
    var at = text.indexOf(words, ignoreCase = true)
    while (at >= 0) {
        addStyle(style, at, at + words.length)
        at = text.indexOf(words, at + words.length, ignoreCase = true)
    }
}

/** The unread dot of a row that says nothing else about it, named for screen readers. */
@Composable
internal fun NamedUnreadDot() {
    val said = stringResource(Res.string.common_unread)
    UnreadDot(Modifier.semantics { contentDescription = said })
}

/** The unread dot: 8 points, the one blue in the inbox. */
@Composable
fun UnreadDot(modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).clip(CircleShape).background(Nadi2Theme.colors.unread))
}
