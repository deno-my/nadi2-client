package com.nadi2.client.ui.organization

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.dollars
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.org_more
import com.nadi2.client.ui.theme.LocalNadi2Colors
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.min
import org.jetbrains.compose.resources.stringResource

/** The small grey word after a name, such as Admin. */
@Composable
internal fun Tag(text: String) = Text(
    text, Modifier.clip(RoundedCornerShape(5.dp)).background(Nadi2Theme.colors.muted).padding(horizontal = if (Nadi2Theme.isDesktop) 5.dp else 7.dp, vertical = 1.dp),
    color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold), maxLines = 1,
)

/** How much of something is used; amber close to the end, as on the Usage page. */
@Composable
internal fun Meter(share: Float, modifier: Modifier = Modifier, height: Dp = if (Nadi2Theme.isDesktop) 4.dp else 6.dp) = Box(modifier.height(height).clip(CircleShape).background(Nadi2Theme.colors.border)) {
    Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(if (share >= NEARLY_ALL) Nadi2Theme.colors.warning else Nadi2Theme.colors.link))
}

private const val NEARLY_ALL = 0.8f

/** A name with a [tag] beside it, and what is under them. */
@Composable
internal fun Named(name: String, under: String?, modifier: Modifier = Modifier, tag: String? = null, lines: Int = 1) = Column(modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f, fill = false), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = if (under != null) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
        tag?.let { Tag(it) }
    }
    under?.let { Text(it, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = lines, overflow = TextOverflow.Ellipsis) }
}

/** A row of a settings card with parts of its own. */
@Composable
internal fun PartsRow(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = 16.dp, vertical = if (Nadi2Theme.isDesktop) 8.dp else 10.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = content,
)

@Composable
internal fun GoOn() = Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, Nadi2Theme.colors.faintForeground)

@Composable
internal fun Quiet(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)

/** What was done, said once to screen readers. */
@Composable
internal fun Said(text: String) = Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)

/** The button with three dots at the end of a row, and its menu. Without [items] only its room is kept. */
@Composable
internal fun RowMenu(name: String, items: List<MenuItem>) {
    if (items.isEmpty()) return Spacer(Modifier.width(28.dp))
    val menus = LocalMenuHost.current
    val label = stringResource(Res.string.org_more, name)
    var anchor by remember { mutableStateOf(Rect.Zero) }
    Nadi2IconButton(
        Nadi2Icons.Ellipsis, label, { menus.open(MenuRequest(label, items, anchor)) }, Modifier.onGloballyPositioned { anchor = it.boundsInRoot() },
        tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = if (Nadi2Theme.isDesktop) 28.dp else 40.dp, square = true,
    )
}

/** The form at the end of a page: fields in a settings card, whose fill they do not share on a phone. */
@Composable
internal fun FormCard(title: String?, footer: String? = null, content: @Composable ColumnScope.() -> Unit) = SettingsSection(title, footer = footer) {
    custom {
        val colors = Nadi2Theme.colors
        CompositionLocalProvider(LocalNadi2Colors provides if (Nadi2Theme.isDesktop) colors else colors.copy(secondary = colors.background)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 14.dp else 12.dp), content = content)
        }
    }
}

/** Two fields beside each other on a computer, and under each other on a phone. */
@Composable
internal fun SideBySide(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (Nadi2Theme.isDesktop) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        first(Modifier.weight(1f))
        second(Modifier.weight(1f))
    } else {
        first(Modifier)
        second(Modifier)
    }
}

/** "$18.20" from dollars, and the same from cents. */
internal fun money(usd: Double): String = "$" + dollars(usd)

internal fun money(cents: Long): String = money(cents / 100.0)
