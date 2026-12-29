package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.needs_you
import com.nadi2.client.ui.resources.needs_you_count
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/*
 * How "Needs you" looks, the same in every place: something waits for the person, and nothing goes
 * on without them. Red with a hand. Blue stays for what is unread.
 */

/** Its words and its icon. */
internal val Nadi2Colors.needsYou: Color get() = destructive

/** The dot and the count, under white. */
internal val Nadi2Colors.needsYouFill: Color get() = destructiveFill

/** Behind the notice and the button. */
internal val Nadi2Colors.needsYouTint: Color get() = destructive.copy(alpha = 0.10f)

/** How many cards wait, white on the red. As large as [com.nadi2.client.ui.components.CountBadge], which counts what is unread. */
@Composable
internal fun NeedsYouCount(count: Int, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    val size = if (desktop) 18.dp else 22.dp
    Box(modifier.height(size).widthIn(min = size).clip(CircleShape).background(Nadi2Theme.colors.needsYouFill).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
        Text(
            count.toString(), color = Color.White, maxLines = 1,
            style = Nadi2Theme.type.caption.copy(fontSize = if (desktop) 11.sp else 13.sp, lineHeight = if (desktop) 14.sp else 18.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
        )
    }
}

/** The dot on an icon, cut out of the [surface] behind it. The icon's control says it in words. */
@Composable
internal fun NeedsYouDot(surface: Color, modifier: Modifier = Modifier) {
    Box(modifier.testTag(NEEDS_YOU_DOT_TAG).size(12.dp).clip(CircleShape).background(surface), contentAlignment = Alignment.Center) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Nadi2Theme.colors.needsYouFill))
    }
}

/** The dot beside a name, on the page and not on an icon. The control it is in says it in words. */
@Composable
internal fun NeedsYouNameDot(modifier: Modifier = Modifier) {
    Box(modifier.testTag(NEEDS_YOU_NAME_DOT_TAG).size(8.dp).clip(CircleShape).background(Nadi2Theme.colors.needsYouFill))
}

/** For tests: a dot has no words of its own. */
internal const val NEEDS_YOU_NAME_DOT_TAG = "needs you name dot"
internal const val NEEDS_YOU_DOT_TAG = "needs you dot"

/** The icon and the words, as a chat's row and the page's title have them. */
@Composable
internal fun NeedsYouWords(style: TextStyle, icon: Dp, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (icon > 15.dp) 8.dp else 5.dp)) {
        Nadi2Icon(Nadi2Icons.Hand, icon, colors.needsYou)
        Text(stringResource(Res.string.needs_you), color = colors.needsYou, style = style.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What a card wears for a moment after the notice led to it, placed as the ring of a message that was jumped to. */
@Composable
internal fun Modifier.needsYouRing(): Modifier {
    val ring = Nadi2Theme.colors.needsYou
    return testTag(NEEDS_YOU_RING_TAG).drawBehind {
        fun around(gap: Float, width: Float, color: Color) = drawRoundRect(
            color, Offset(-gap, -gap), Size(size.width + 2 * gap, size.height + 2 * gap), CornerRadius(Nadi2Radius.card.toPx() + gap), Stroke(width),
        )
        around(3.dp.toPx(), 2.dp.toPx(), ring)
        around(6.dp.toPx(), 4.dp.toPx(), ring.copy(alpha = 0.22f))
    }
}

/** For tests: a ring is only drawn. */
internal const val NEEDS_YOU_RING_TAG = "needs you ring"

/** Opens the page of what waits in the Space: over the list of chats, which scrolls under it. */
@Composable
internal fun NeedsYouButton(count: Int, isOpen: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val said = pluralStringResource(Res.plurals.needs_you_count, count, count)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = if (desktop) 8.dp else 12.dp, vertical = if (desktop) 4.dp else 8.dp)
            .clip(RoundedCornerShape(Nadi2Radius.row)).background(if (isOpen) colors.sidebarAccent else colors.needsYouTint)
            .background(if (hovered && !isOpen) colors.needsYouTint else Color.Transparent)
            .hoverable(interaction).clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = said
                role = Role.Button
                selected = isOpen
                onClick {
                    onClick()
                    true
                }
            }
            .heightIn(min = if (desktop) 36.dp else 48.dp).padding(horizontal = if (desktop) 12.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 10.dp else 12.dp),
    ) {
        Nadi2Icon(Nadi2Icons.Hand, if (desktop) 16.dp else 20.dp, colors.needsYou)
        Text(
            stringResource(Res.string.needs_you), Modifier.weight(1f), color = colors.needsYou,
            style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold, fontSize = if (desktop) 14.sp else 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        NeedsYouCount(count)
    }
}
