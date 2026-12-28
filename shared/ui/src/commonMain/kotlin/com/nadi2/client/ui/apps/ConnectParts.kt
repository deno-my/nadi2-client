package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_more
import com.nadi2.client.ui.resources.tag_app
import com.nadi2.client.ui.resources.tag_channel
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What a name in App Connect is, where an app and a chat app can share one: Slack. */
internal enum class ConnectTag { APP, CHANNEL }

@Composable
internal fun TagChip(tag: ConnectTag) {
    val colors = Nadi2Theme.colors
    Text(
        stringResource(if (tag == ConnectTag.APP) Res.string.tag_app else Res.string.tag_channel),
        Modifier.clip(RoundedCornerShape(5.dp)).background(colors.mutedForeground.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 1.dp),
        color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1,
    )
}

/** A name with its [tag] after it. A long name is cut, never the tag. */
@Composable
internal fun TaggedName(name: String, tag: ConnectTag?, medium: Boolean, modifier: Modifier = Modifier) {
    val style = Nadi2Theme.type.body
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            name, Modifier.weight(1f, fill = false), color = Nadi2Theme.colors.foreground,
            style = if (medium) style.copy(fontWeight = FontWeight.Medium) else style, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (tag != null) TagChip(tag)
    }
}

/** The top of an app's page on a phone: its picture, name and line. */
@Composable
internal fun PageHead(name: String, line: String?, logo: String?, below: @Composable ColumnScope.() -> Unit = {}) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        AppLogo(name, logo, 76.dp)
        Spacer(Modifier.height(10.dp))
        Text(name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title, textAlign = TextAlign.Center)
        if (line != null) Text(line, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        below()
    }
}

/** Rows that belong together: filled on a phone, outlined in the computer's sheet. */
@Composable
internal fun ConnectGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.card else Nadi2Radius.group)
    Column(modifier.fillMaxWidth().clip(shape).then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(colors.card)), content = content)
}

private val rowInset get() = @Composable { if (Nadi2Theme.isDesktop) 14.dp else Nadi2Spacing.lg }

/** The line between two rows of a [ConnectGroup]. */
@Composable
internal fun GroupLine() {
    val colors = Nadi2Theme.colors
    HorizontalDivider(Modifier.padding(start = rowInset()), thickness = 0.5.dp, color = if (Nadi2Theme.isDesktop) colors.cardOutline else colors.border)
}

/** One line of a [ConnectGroup]: its words, a value at the end, and what it opens. */
@Composable
internal fun GroupLineRow(
    label: String,
    value: String? = null,
    icon: ImageVector? = null,
    /** Before the words. */
    leading: ImageVector? = null,
    action: Boolean = false,
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClick: (() -> Unit)? = null,
) {
    val colors = Nadi2Theme.colors
    val ink = if (action) colors.link else colors.foreground
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(enabled = enabled, role = role, onClick = onClick) else Modifier)
            .heightIn(min = if (Nadi2Theme.isDesktop) 42.dp else 52.dp).padding(horizontal = rowInset()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        if (leading != null) Nadi2Icon(leading, if (Nadi2Theme.isDesktop) 15.dp else 20.dp, ink)
        Text(label, if (value == null) Modifier.weight(1f) else Modifier, color = ink, style = Nadi2Theme.type.body)
        if (value != null) Text(value, Modifier.weight(1f), color = colors.mutedForeground, style = Nadi2Theme.type.body, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (icon != null) Nadi2Icon(icon, if (Nadi2Theme.isDesktop) 14.dp else 16.dp, colors.faintForeground)
    }
}

/** One thing to pick from a [PickerRow]. */
internal class Pick(val id: String, val label: String, val detail: String? = null)

/** A row that opens a menu of [picks] from its end: "Bot, Writer ⌄". With one choice it only says it. [shown] stands in the row instead of the choice's own words. */
@Composable
internal fun PickerRow(label: String, picks: List<Pick>, chosen: String?, enabled: Boolean = true, shown: String? = null, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val value = shown ?: picks.firstOrNull { it.id == chosen }?.label
    val choice = picks.size > 1 || picks.size == 1 && value == null
    Box(Modifier.fillMaxWidth()) {
        GroupLineRow(label, value.orEmpty(), Nadi2Icons.ChevronDown.takeIf { choice }, enabled = enabled, role = Role.DropdownList, onClick = if (choice) ({ open = true }) else null)
        Box(Modifier.align(Alignment.BottomEnd)) { PickMenu(open, picks, chosen, { open = false }, onPick) }
    }
}

@Composable
internal fun PickMenu(open: Boolean, picks: List<Pick>, chosen: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    if (open) CoversNativeViews()
    Nadi2Dropdown(open, onDismiss, minWidth = 200.dp) {
        picks.forEach { pick ->
            DropdownChoice(pick.label, detail = pick.detail, checked = pick.id == chosen, picks = true) {
                onDismiss()
                onPick(pick.id)
            }
        }
    }
}

/** An account's first line in a [ConnectGroup]: its letter, name and state, a fix when it needs one, and "…" with [menu]. */
@Composable
internal fun AccountLine(name: String, of: String, status: AccountStatus, tools: Int?, menu: List<MenuItem>, fix: @Composable () -> Unit = {}) {
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().padding(horizontal = rowInset(), vertical = if (desktop) 10.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        AccountInitial(name.removePrefix("@"))
        Column(Modifier.weight(1f)) {
            Text(name, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            AccountStatusLine(status, tools)
        }
        fix()
        if (menu.isNotEmpty()) MoreMenu("$of, $name", menu)
    }
}

@Composable
private fun MoreMenu(title: String, items: List<MenuItem>) {
    val menus = LocalMenuHost.current
    var anchor by remember { mutableStateOf(Rect.Zero) }
    Nadi2IconButton(
        Nadi2Icons.Ellipsis, stringResource(Res.string.account_more, title),
        onClick = { menus.open(MenuRequest(title, items, anchor)) },
        modifier = Modifier.onGloballyPositioned { anchor = it.boundsInRoot() },
        tint = Nadi2Theme.colors.mutedForeground, iconSize = if (Nadi2Theme.isDesktop) 16.dp else 20.dp, square = Nadi2Theme.isDesktop,
    )
}

/** Quiet words under a button or a group. */
@Composable
internal fun PageNote(text: String, color: Color = Nadi2Theme.colors.mutedForeground) = Text(
    text, Modifier.widthIn(max = 560.dp).padding(horizontal = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg), color = color, style = Nadi2Theme.type.secondary,
)
