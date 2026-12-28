package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.settings_selected
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What sits at the end of a settings row. */
sealed interface SettingsTrailing {
    /** Opens a page. */
    data object Chevron : SettingsTrailing

    /** The chosen item of a list, such as the app's language. */
    data object Check : SettingsTrailing

    data class Value(val text: String) : SettingsTrailing

    /** A value and the chevron of the page that changes it. */
    data class ValueChevron(val text: String) : SettingsTrailing

    data class Switch(val checked: Boolean, val enabled: Boolean, val onCheckedChange: (Boolean) -> Unit) : SettingsTrailing {
        constructor(checked: Boolean, onCheckedChange: (Boolean) -> Unit) : this(checked, enabled = true, onCheckedChange)
    }

    /** A small secondary button, the desktop's stand-in for a chevron (Edit, Change). */
    data class Button(val label: String, val onClick: () -> Unit) : SettingsTrailing

    data class Custom(val content: @Composable RowScope.() -> Unit) : SettingsTrailing
}

/** Collects the rows of one [SettingsSection]. */
class SettingsSectionScope internal constructor() {
    internal class Entry(val hasIcon: Boolean, val content: @Composable () -> Unit)

    internal val entries = mutableListOf<Entry>()

    /** A row: optional icon or leading content, a title, an optional subtitle, and a trailing part. */
    fun row(
        title: String,
        icon: ImageVector? = null,
        subtitle: String? = null,
        titleColor: Color? = null,
        iconTint: Color? = null,
        trailing: SettingsTrailing? = null,
        onClick: (() -> Unit)? = null,
        leading: (@Composable () -> Unit)? = null,
        /** Cuts a subtitle that is a taste of something longer. */
        subtitleLines: Int = Int.MAX_VALUE,
        modifier: Modifier = Modifier,
        /** A [Nadi2Dropdown] that hangs from the row. */
        menu: (@Composable () -> Unit)? = null,
    ) {
        entries += Entry(icon != null) {
            Box {
                SettingsRow(title, icon, subtitle, titleColor, iconTint, trailing, onClick, leading, modifier, subtitleLines)
                menu?.invoke()
            }
        }
    }

    /**
     * One choice of a list where exactly one is chosen, such as the app's language: a check marks it. A dot says that another is [unread].
     * A [value], such as a price, stands before the check, in the same place on every row.
     */
    fun choice(title: String, selected: Boolean, unread: Boolean = false, value: (@Composable () -> Unit)? = null, onSelect: () -> Unit) {
        entries += Entry(false) {
            SettingsRow(
                title, icon = null, subtitle = null, titleColor = null, iconTint = null,
                // The row itself says it is selected; a described check would replace the row's name.
                trailing = when {
                    value != null -> SettingsTrailing.Custom {
                        value()
                        if (selected) Nadi2Icon(Nadi2Icons.Check, 20.dp, Nadi2Theme.colors.foreground) else Spacer(Modifier.width(20.dp))
                    }
                    selected -> SettingsTrailing.Custom { Nadi2Icon(Nadi2Icons.Check, 20.dp, Nadi2Theme.colors.foreground) }
                    unread -> SettingsTrailing.Custom { NamedUnreadDot() }
                    else -> null
                },
                onClick = null, leading = null,
                rowModifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onSelect),
            )
        }
    }

    /** A row with free content, such as a segmented control under a label. */
    fun custom(content: @Composable () -> Unit) {
        entries += Entry(false) { content() }
    }
}

/**
 * One section of the settings list (style A: one list of sections, no sidebar). On touch the
 * rows sit on a filled card with 16-point corners and inset hairlines, under a small muted label;
 * on desktop they sit in a 1-point outlined card with full-width lines, under a semibold heading.
 * A [footer] explains the section below it.
 */
@Composable
fun SettingsSection(
    title: String?,
    modifier: Modifier = Modifier,
    footer: String? = null,
    content: SettingsSectionScope.() -> Unit,
) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val scope = SettingsSectionScope().apply(content)
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            if (desktop) {
                Text(title, Modifier.padding(bottom = 10.dp), color = colors.foreground, style = type.headline)
            } else {
                Text(title, Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = 6.dp), color = colors.mutedForeground, style = type.caption)
            }
        }
        val shape = RoundedCornerShape(if (desktop) Nadi2Radius.card else Nadi2Radius.group)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(colors.card)),
        ) {
            scope.entries.forEachIndexed { index, entry ->
                if (index > 0) {
                    val inset: Dp = when {
                        desktop -> 0.dp
                        entry.hasIcon && scope.entries[index - 1].hasIcon -> 52.dp
                        else -> Nadi2Spacing.lg
                    }
                    HorizontalDivider(Modifier.padding(start = inset), thickness = Nadi2Layout.hairline, color = if (desktop) colors.cardOutline else colors.border)
                }
                entry.content()
            }
        }
        if (footer != null) {
            Text(
                footer,
                Modifier.padding(start = if (desktop) 0.dp else Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = if (desktop) Nadi2Spacing.sm else 6.dp),
                color = colors.mutedForeground,
                style = type.caption,
            )
        }
    }
}

@Composable
private fun SettingsRow(
    title: String,
    icon: ImageVector?,
    subtitle: String?,
    titleColor: Color?,
    iconTint: Color?,
    trailing: SettingsTrailing?,
    onClick: (() -> Unit)?,
    leading: (@Composable () -> Unit)?,
    rowModifier: Modifier = Modifier,
    subtitleLines: Int = Int.MAX_VALUE,
) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier
            .fillMaxWidth()
            .then(rowModifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = Nadi2Theme.dimens.settingsRowHeight)
            .padding(horizontal = Nadi2Spacing.lg, vertical = if (desktop) Nadi2Spacing.sm else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        if (leading != null) leading()
        // On touch the title starts 52 points in, where the line between two rows with icons does.
        if (icon != null) Nadi2Icon(icon, if (desktop) 18.dp else 22.dp, iconTint ?: colors.mutedForeground, Modifier.padding(end = if (desktop) 0.dp else Nadi2Spacing.xxs))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = titleColor ?: colors.foreground,
                style = if (subtitle != null) type.control.copy(fontWeight = FontWeight.SemiBold) else type.control,
            )
            if (subtitle != null) Text(subtitle, color = colors.mutedForeground, style = type.caption, maxLines = subtitleLines, overflow = TextOverflow.Ellipsis)
        }
        when (trailing) {
            null -> Unit
            SettingsTrailing.Chevron -> Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
            SettingsTrailing.Check -> Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.link, contentDescription = stringResource(Res.string.settings_selected))
            is SettingsTrailing.Value -> Text(trailing.text, color = colors.mutedForeground, style = type.secondary)
            is SettingsTrailing.ValueChevron -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(trailing.text, color = colors.mutedForeground, style = type.secondary)
                Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
            }
            is SettingsTrailing.Switch -> Nadi2Switch(trailing.checked, trailing.onCheckedChange, enabled = trailing.enabled)
            is SettingsTrailing.Button -> Nadi2Button(trailing.label, trailing.onClick, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
            is SettingsTrailing.Custom -> trailing.content(this)
        }
    }
}
