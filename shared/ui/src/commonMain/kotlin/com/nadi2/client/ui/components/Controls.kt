package com.nadi2.client.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Elevation
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme

/**
 * An on/off switch: the success green when on, the input grey when off, with a white thumb. 51 by
 * 31 points on touch (the iOS size), 32 by 18 on desktop.
 */
@Composable
fun Nadi2Switch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = Nadi2Theme.colors
    val dimens = Nadi2Theme.dimens
    val inset = 2.dp
    val track by animateColorAsState(if (checked) colors.successFill else colors.input, tween(Nadi2Motion.COLOR_MS))
    val travel = dimens.switchWidth - dimens.switchThumb - inset * 2
    val x by animateDpAsState(if (checked) travel else 0.dp, tween(Nadi2Motion.PANEL_MS))
    Box(
        modifier
            .size(dimens.switchWidth, dimens.switchHeight)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(CircleShape)
            .background(track)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(inset),
    ) {
        Box(Modifier.offset(x = x).size(dimens.switchThumb).clip(CircleShape).background(Color.White))
    }
}

/** A checkbox with what it is for, and more about that under it. The whole row can be pressed. */
@Composable
fun CheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, detail: String? = null, enabled: Boolean = true, style: TextStyle = Nadi2Theme.type.body) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) 4.dp else 6.dp)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.6f)
            // The box's outline shows the pointer and the focus, as a fill behind the row would have hard edges.
            .toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(if (desktop) 16.dp else 22.dp)
                .clip(shape)
                .then(if (checked) Modifier.background(colors.primary) else Modifier.hairline(if (hovered || focused) colors.foreground else colors.input, shape)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Nadi2Icon(Nadi2Icons.Check, if (desktop) 11.dp else 15.dp, colors.primaryForeground) }
        Column(Modifier.weight(1f)) {
            Text(label, color = colors.foreground, style = style)
            detail?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
        }
    }
}

/** One choice of a [SegmentedControl]. */
data class Segment<T>(val value: T, val label: String, val icon: ImageVector? = null)

/**
 * A segmented control, such as Appearance's System, Light and Dark: equal segments on the muted
 * track; the selected one lifts onto the page colour (with a faint shadow) in light mode and onto
 * the input grey in dark mode.
 */
@Composable
fun <T> SegmentedControl(
    segments: List<Segment<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    labelStyle: TextStyle = if (Nadi2Theme.isDesktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary,
    /** The fill behind the segments; on a menu or sheet the secondary fill shows better. */
    track: Color = Nadi2Theme.colors.muted,
    height: Dp = Nadi2Theme.dimens.segmentHeight,
    /** Shares the width by label length rather than equally, for one long label beside a short one. */
    widthByLabel: Boolean = false,
    /** Each segment is at least as wide as its words, and the row scrolls when they do not all fit. */
    scrolls: Boolean = false,
) {
    val around = modifier.clip(RoundedCornerShape(Nadi2Theme.dimens.controlRadius)).background(track).padding(2.dp)
    @Composable
    fun Button(segment: Segment<T>, own: Modifier) = SegmentButton(segment, segment.value == selected, labelStyle, height, if (scrolls) 10.dp else 6.dp, own) { onSelect(segment.value) }
    if (scrolls) {
        BoxWithConstraints(around) {
            WideEnough(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), constraints.minWidth) {
                segments.forEach { segment ->
                    val shown = remember { BringIntoViewRequester() }
                    LaunchedEffect(selected) { if (segment.value == selected) shown.bringIntoView() }
                    Button(segment, Modifier.bringIntoViewRequester(shown))
                }
            }
        }
    } else {
        Row(around.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            segments.forEach { Button(it, Modifier.weight(if (widthByLabel) it.label.length + 4f else 1f)) }
        }
    }
}

@Composable
private fun SegmentButton(segment: Segment<*>, on: Boolean, labelStyle: TextStyle, height: Dp, inset: Dp, modifier: Modifier, onSelect: () -> Unit) {
    val colors = Nadi2Theme.colors
    val haptics = LocalHaptics.current
    val shape = RoundedCornerShape(Nadi2Theme.dimens.controlRadius - 2.dp)
    val fill by animateColorAsState(
        if (!on) Color.Transparent else if (colors.isDark) colors.input else colors.primaryForeground,
        tween(Nadi2Motion.COLOR_MS),
    )
    Row(
        modifier
            .height(height)
            .then(if (on && !colors.isDark) Modifier.dropShadow(shape, Nadi2Elevation.segment) else Modifier)
            .clip(shape)
            .background(fill)
            .selectable(on, role = Role.Tab, onClick = {
                if (!on) haptics.perform(HapticMoment.SELECTION)
                onSelect()
            })
            .padding(horizontal = inset),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (on) colors.foreground else colors.mutedForeground
        segment.icon?.let { Nadi2Icon(it, 15.dp, ink) }
        Text(
            segment.label,
            color = ink,
            style = labelStyle.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A row whose children are as wide as they need, and share what is left of [minWidth] equally. */
@Composable
private fun WideEnough(modifier: Modifier, minWidth: Int, content: @Composable () -> Unit) = Layout(content, modifier) { children, constraints ->
    val gap = 2.dp.roundToPx()
    val widths = children.map { it.maxIntrinsicWidth(constraints.maxHeight) }
    val gaps = gap * (children.size - 1).coerceAtLeast(0)
    val spare = (minWidth - widths.sum() - gaps).coerceAtLeast(0)
    val placed = children.mapIndexed { at, child ->
        child.measure(Constraints.fixedWidth(widths[at] + spare / children.size + if (at < spare % children.size) 1 else 0))
    }
    layout(placed.sumOf { it.width } + gaps, placed.maxOfOrNull { it.height } ?: 0) {
        var x = 0
        placed.forEach {
            it.placeRelative(x, 0)
            x += it.width + gap
        }
    }
}
