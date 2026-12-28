package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** How many chats are unread, white on the unread blue. [more] writes it as "+8", for a count out of view. */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier, more: Boolean = false) {
    val desktop = Nadi2Theme.isDesktop
    val size = if (desktop) 18.dp else 22.dp
    val shown = if (count > MAX_SHOWN) "$MAX_SHOWN+" else count.toString()
    Box(
        modifier.height(size).widthIn(min = size).clip(CircleShape).background(Nadi2Theme.colors.unread).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (more) "+$shown" else shown,
            color = Color.White,
            style = Nadi2Theme.type.caption.copy(
                fontSize = if (desktop) 11.sp else 13.sp, lineHeight = if (desktop) 14.sp else 18.sp,
                fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

private const val MAX_SHOWN = 99

/** A sentence in a [HoverLabel] goes on to the next line here. */
private val LongLabelWidth = 420.dp

/** The side of a control its [HoverLabel] shows at. */
enum class HoverLabelPlace { BELOW, END }

/**
 * Names a control when the pointer rests on it, as macOS does. With no [text] it is only the control.
 * [long] is for whole sentences: wider, and in sight over a live page or screen too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoverLabel(text: String?, place: HoverLabelPlace, modifier: Modifier = Modifier, long: Boolean = false, content: @Composable () -> Unit) {
    if (text == null) {
        Box(modifier) { content() }
        return
    }
    val colors = Nadi2Theme.colors
    val gap = with(LocalDensity.current) { (if (place == HoverLabelPlace.END) Nadi2Spacing.sm else Nadi2Spacing.xxs).roundToPx() }
    val position = remember(gap, place) { BesideAnchor(gap, place) }
    // The box outside is what the caller places; a tooltip's own box takes its modifier further in.
    Box(modifier) { TooltipBox(
        positionProvider = position,
        tooltip = {
            if (long) CoversNativeViews()
            PlainTooltip(maxWidth = if (long) LongLabelWidth else TooltipDefaults.plainTooltipMaxWidth, containerColor = colors.foreground, contentColor = colors.background) { Text(text, style = Nadi2Theme.type.caption) }
        },
        state = rememberTooltipState(),
        content = content,
    ) }
}

/** A small card of facts beside a control while the pointer rests on it. The control's own name has to say the same. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HoverCard(card: @Composable () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val gap = with(LocalDensity.current) { Nadi2Spacing.sm.roundToPx() }
    val position = remember(gap) { BesideAnchor(gap, HoverLabelPlace.END) }
    Box(modifier) { TooltipBox(
        positionProvider = position,
        tooltip = {
            CoversNativeViews()
            card()
        },
        state = rememberTooltipState(),
        content = content,
    ) }
}

/** Centred on the anchor, just past the side it names, and inside the window. */
private class BesideAnchor(private val gap: Int, private val place: HoverLabelPlace) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val (x, y) = when {
            place == HoverLabelPlace.BELOW -> anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2 to anchorBounds.bottom + gap
            layoutDirection == LayoutDirection.Ltr -> anchorBounds.right + gap to anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
            else -> anchorBounds.left - gap - popupContentSize.width to anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
        }
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
        )
    }
}

/** A small word on a row, tinted when it matters. */
@Composable
internal fun Chip(text: String, icon: ImageVector? = null, color: Color = Nadi2Theme.colors.mutedForeground) = Row(
    Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
) {
    if (icon != null) Nadi2Icon(icon, 12.dp, color)
    Text(text, color = color, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
}
