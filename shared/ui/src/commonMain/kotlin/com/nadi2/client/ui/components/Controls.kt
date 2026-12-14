package com.nadi2.client.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    val track by animateColorAsState(if (checked) colors.success else colors.input, tween(Nadi2Motion.COLOR_MS))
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
) {
    val colors = Nadi2Theme.colors
    val dimens = Nadi2Theme.dimens
    Row(
        modifier
            .clip(RoundedCornerShape(dimens.controlRadius))
            .background(colors.muted)
            .padding(2.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        segments.forEach { segment ->
            val on = segment.value == selected
            val shape = RoundedCornerShape(dimens.controlRadius - 2.dp)
            val fill by animateColorAsState(
                if (!on) Color.Transparent else if (colors.isDark) colors.input else colors.primaryForeground,
                tween(Nadi2Motion.COLOR_MS),
            )
            Row(
                Modifier
                    .weight(1f)
                    .height(dimens.segmentHeight)
                    .then(if (on && !colors.isDark) Modifier.dropShadow(shape, Nadi2Elevation.segment) else Modifier)
                    .clip(shape)
                    .background(fill)
                    .selectable(on, role = Role.Tab, onClick = { onSelect(segment.value) }),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ink = if (on) colors.foreground else colors.mutedForeground
                segment.icon?.let { Nadi2Icon(it, 15.dp, ink) }
                Text(segment.label, color = ink, style = (if (Nadi2Theme.isDesktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary).copy(fontWeight = FontWeight.Medium), maxLines = 1)
            }
        }
    }
}
