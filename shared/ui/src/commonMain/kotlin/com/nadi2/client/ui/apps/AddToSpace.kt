package com.nadi2.client.ui.apps

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.PluginPlace
import com.nadi2.client.data.apps.PluginRow
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.place_add
import com.nadi2.client.ui.resources.place_add_all_bots
import com.nadi2.client.ui.resources.place_add_choose_bots
import com.nadi2.client.ui.resources.place_add_keeps
import com.nadi2.client.ui.resources.place_add_said
import com.nadi2.client.ui.resources.place_add_title
import com.nadi2.client.ui.resources.place_add_to
import com.nadi2.client.ui.resources.place_added
import com.nadi2.client.ui.resources.place_count
import com.nadi2.client.ui.resources.place_two
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** "Add to Work" at the end of a row, or "Add" where that is too long for the [room] there is. */
@Composable
internal fun AddToSpace(model: AppsViewModel, row: PluginRow, spaces: NamedSpaces, room: Dp) {
    if (row.item == null) return
    val busy = row.key in model.places.state.collectAsState().value.changing
    val name = spaces.shown.name
    val desktop = Nadi2Theme.isDesktop
    val style = (if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary).copy(fontWeight = FontWeight.Medium)
    // Less what is at the sides of the words in either button.
    val whole = stringResource(Res.string.place_add_to, name).takeIf { fits(it, name, style, room - 26.dp) }
    val words = whole ?: stringResource(Res.string.place_add)
    val said = stringResource(Res.string.place_add_said, row.name, name)
    val ask = { model.places.ask(row) }
    if (desktop) Nadi2Button(words, ask, Modifier.semantics { contentDescription = said }, variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL, enabled = !busy)
    else RowPill(ask, said, height = 32.dp, largeHeight = 40.dp, inset = 13.dp, enabled = !busy) {
        Text(words, color = Nadi2Theme.colors.foreground, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small button at the end of a phone's row. A finger has more room than it shows, as beside it is the row, which opens the plugin. */
@Composable
internal fun RowPill(onClick: () -> Unit, said: String, height: Dp, largeHeight: Dp, inset: Dp, enabled: Boolean = true, role: Role = Role.Button, content: @Composable RowScope.() -> Unit) {
    val large = LocalDensity.current.fontScale > LARGE_ROW_TEXT
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier.clickable(interaction, indication = null, enabled = enabled, role = role, onClick = onClick).semantics { contentDescription = said }.heightIn(min = 44.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.heightIn(min = if (large) largeHeight else height).clip(CircleShape).background(if (pressed) colors.accent else colors.secondary).padding(horizontal = inset).alpha(if (enabled) 1f else 0.5f),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = content,
        )
    }
}

/** The question before a plugin is added, and what a screen reader says once it was. */
@Composable
internal fun AddToSpaceDialog(model: AppsViewModel) {
    val spaces = LocalNamedSpaces.current ?: return
    val state by model.places.state.collectAsState()
    state.added?.let { row ->
        val said = stringResource(Res.string.place_added, row.name, spaces.shown.name)
        Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = said })
    }
    val row = state.adding ?: return
    val name = spaces.shown.name
    val who = when (row.botsPerSpace) {
        false -> stringResource(Res.string.place_add_all_bots, name)
        true -> stringResource(Res.string.place_add_choose_bots, name)
        null -> null
    }
    val keeps = (row.place as? PluginPlace.Spaces)?.ids.orEmpty().distinct().let { ids ->
        val names = spaces.all.filter { it.id in ids }.map { it.name }
        when {
            // One of them may be in an organization whose Spaces this person's list does not have.
            names.size != ids.size || ids.size > 2 -> stringResource(Res.string.place_add_keeps, pluralStringResource(Res.plurals.place_count, ids.size, ids.size))
            ids.size == 2 -> stringResource(Res.string.place_add_keeps, stringResource(Res.string.place_two, names[0], names[1]))
            else -> names.firstOrNull()?.let { stringResource(Res.string.place_add_keeps, it) }
        }
    }
    ConfirmDialog(
        stringResource(Res.string.place_add_title, row.name, name), listOfNotNull(who, keeps).joinToString(" "), stringResource(Res.string.place_add),
        onConfirm = { model.places.add(row, alone = spaces.chooses) }, onDismiss = { model.places.ask(null) },
    )
}

/** Whether a row is the one just added, and its light, which fades. */
internal class Lit(val on: Boolean, val fill: Color)

@Composable
internal fun lit(model: AppsViewModel, row: PluginRow): Lit {
    val on = model.places.state.collectAsState().value.added?.key == row.key
    val color = Nadi2Theme.colors.accent
    val fill by animateColorAsState(if (on) color else color.copy(alpha = 0f), if (LocalReduceMotion.current) snap() else tween(400))
    return Lit(on, fill)
}
