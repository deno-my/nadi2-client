package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_menu
import com.nadi2.client.ui.resources.home_profile
import com.nadi2.client.ui.resources.settings_sign_out
import com.nadi2.client.ui.resources.settings_signing_out
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** A row of the phone's menu: the place it opens, named as that place is, and its icon. */
@Immutable
data class PhoneMenuItem(val destination: Destination, val icon: ImageVector)

/** The rows under the profile, in order. The space after them is for more. */
val PhoneMenuTopItems: List<PhoneMenuItem> = listOf(
    PhoneMenuItem(Destination.USAGE, Nadi2Icons.Gauge),
    PhoneMenuItem(Destination.ARTIFACTS, Nadi2Icons.Layers),
)

/** The rows at the bottom, over Sign out. */
val PhoneMenuBottomItems: List<PhoneMenuItem> = listOf(
    PhoneMenuItem(Destination.CONNECT, Nadi2Icons.Blocks),
    PhoneMenuItem(Destination.SETTINGS, Nadi2Icons.Settings),
)

/** The icon [destination] has on a phone, in the menu and on its page. */
internal val Destination.phoneIcon: ImageVector
    get() = (PhoneMenuTopItems + PhoneMenuBottomItems).firstOrNull { it.destination == this }?.icon ?: Nadi2Icons.CircleUser

/** The phone's menu, behind the chat list: the profile, the places, and Sign out at the very bottom. */
@Composable
fun PhoneMenu(account: Account, signingOut: Boolean, onSelect: (Destination) -> Unit, onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val title = stringResource(Res.string.home_menu)
    Column(
        modifier
            .fillMaxSize()
            .semantics { paneTitle = title }
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = Nadi2Spacing.sm, end = Nadi2Spacing.sm, top = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm),
    ) {
        ProfileRow(account) { onSelect(Destination.PROFILE) }
        Spacer(Modifier.height(Nadi2Spacing.lg))
        PhoneMenuTopItems.forEach { item -> PlaceRow(item, onSelect) }
        Spacer(Modifier.weight(1f))
        PhoneMenuBottomItems.forEach { item -> PlaceRow(item, onSelect) }
        HorizontalDivider(Modifier.padding(horizontal = Nadi2Spacing.md, vertical = Nadi2Spacing.sm), thickness = Nadi2Layout.hairline, color = colors.border)
        IconRow(stringResource(if (signingOut) Res.string.settings_signing_out else Res.string.settings_sign_out), Nadi2Icons.LogOut, enabled = !signingOut, onClick = onSignOut)
    }
}

@Composable
private fun ProfileRow(account: Account, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val detail = (account.email ?: account.server).takeIf { it != account.displayName }
    val label = listOfNotNull(stringResource(Res.string.home_profile), account.displayName, detail).joinToString()
    PressRow(onClick, Modifier.semantics { contentDescription = label }, minHeight = 68.dp, gap = Nadi2Spacing.md) {
        PersonAvatar(account.displayName, 48.dp, fill = colors.railAccent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(account.displayName, color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, color = colors.mutedForeground, style = type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 18.dp, colors.mutedForeground)
    }
}

@Composable
private fun PlaceRow(item: PhoneMenuItem, onSelect: (Destination) -> Unit) =
    IconRow(stringResource(item.destination.title), item.icon) { onSelect(item.destination) }

@Composable
private fun IconRow(title: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    PressRow(onClick, enabled = enabled) {
        Nadi2Icon(icon, 22.dp, colors.mutedForeground)
        Text(title, Modifier.weight(1f), color = if (enabled) colors.foreground else colors.mutedForeground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A row of the menu, filled while it is pressed. */
@Composable
private fun PressRow(onClick: () -> Unit, modifier: Modifier = Modifier, minHeight: Dp = 52.dp, gap: Dp = 14.dp, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(if (pressed) Nadi2Theme.colors.accent else Color.Transparent)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = minHeight)
            .padding(horizontal = Nadi2Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}
