package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.LibrarySkill
import com.nadi2.client.data.apps.PluginKind
import com.nadi2.client.data.apps.PluginPlace
import com.nadi2.client.data.apps.PluginRow
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.DialogButtons
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.app_save
import com.nadi2.client.ui.resources.place_all
import com.nadi2.client.ui.resources.place_choose
import com.nadi2.client.ui.resources.place_choose_later
import com.nadi2.client.ui.resources.place_choose_none
import com.nadi2.client.ui.resources.place_choose_none_plugin
import com.nadi2.client.ui.resources.place_choose_none_skill
import com.nadi2.client.ui.resources.place_choose_title
import com.nadi2.client.ui.resources.place_only
import com.nadi2.client.ui.resources.place_together
import com.nadi2.client.ui.resources.plugin_line
import com.nadi2.client.ui.resources.plugins_works_in
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Where a plugin works, at the end of its row: a button that changes it, or words where the person cannot. */
@Composable
internal fun WorksIn(model: AppsViewModel, row: PluginRow, spaces: NamedSpaces, room: Dp) {
    val place = row.place ?: return
    if (row.item == null || !spaces.chooses) return PlaceText(place, spaces, room)
    val desktop = Nadi2Theme.isDesktop
    val style = (if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.caption).copy(fontWeight = FontWeight.Medium)
    // Less the arrow and the sides of the button.
    val words = placeWords(place, spaces, style, room - 36.dp)
    val said = stringResource(Res.string.plugin_line, row.name, stringResource(Res.string.plugin_line, stringResource(Res.string.plugins_works_in), words))
    PlaceMenu(model, row, spaces) { enabled, open ->
        val colors = Nadi2Theme.colors
        if (desktop) Row(
            Modifier.clip(RoundedCornerShape(7.dp)).clickable(enabled = enabled, role = Role.DropdownList, onClick = open).semantics { contentDescription = said }
                .background(colors.secondary).heightIn(min = 26.dp).padding(horizontal = 9.dp).alpha(if (enabled) 1f else 0.5f),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(words, Modifier.weight(1f, fill = false), color = colors.foreground, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, colors.mutedForeground)
        } else RowPill(open, said, height = 30.dp, largeHeight = 38.dp, inset = 10.dp, enabled = enabled, role = Role.DropdownList) {
            Text(words, Modifier.weight(1f, fill = false), color = colors.foreground, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, colors.mutedForeground)
        }
    }
}

/** What opens the menu of where [row] works, the menu under it, and the choice of Spaces it leads to. */
@Composable
private fun PlaceMenu(model: AppsViewModel, row: PluginRow, spaces: NamedSpaces, button: @Composable (enabled: Boolean, open: () -> Unit) -> Unit) {
    var open by remember(row.key) { mutableStateOf(false) }
    var choosing by remember(row.key) { mutableStateOf(false) }
    val busy = row.key in model.places.state.collectAsState().value.changing
    Box {
        button(!busy) { open = true }
        if (open) CoversNativeViews()
        Nadi2Dropdown(open, { open = false }, minWidth = if (Nadi2Theme.isDesktop) 188.dp else 226.dp) {
            val everywhere = row.place == PluginPlace.AllSpaces
            val only = (row.place as? PluginPlace.Spaces)?.ids?.distinct() == listOf(spaces.shown.id)
            DropdownChoice(stringResource(Res.string.place_all), checked = everywhere, picks = true) {
                open = false
                if (!everywhere) model.places.place(row, null)
            }
            DropdownChoice(stringResource(Res.string.place_only, spaces.shown.name), checked = only, picks = true) {
                open = false
                if (!only) model.places.place(row, listOf(spaces.shown.id))
            }
            DropdownChoice(stringResource(Res.string.place_choose), checked = !everywhere && !only) {
                open = false
                choosing = true
            }
        }
    }
    if (choosing) ChooseSpaces(row, spaces, onDismiss = { choosing = false }) {
        choosing = false
        model.places.place(row, it)
    }
}

/** The Spaces [row] works in, each to tick: a sheet on a phone and a dialog on a computer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChooseSpaces(row: PluginRow, spaces: NamedSpaces, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val now = (row.place as? PluginPlace.Spaces)?.ids?.distinct()
    val known = spaces.all.map { it.id }
    var ticked by remember { mutableStateOf(if (now == null) known.toSet() else known.filter { it in now }.toSet()) }
    val tick = { id: String, on: Boolean -> ticked = if (on) ticked + id else ticked - id }
    // It may work in Spaces of an organization that this list does not have: those stay.
    val save = {
        val next = known.filter { it in ticked } + now.orEmpty().filter { it !in known }
        if (now != null && next.toSet() == now.toSet()) onDismiss() else onSave(next)
    }
    val title = stringResource(Res.string.place_choose_title, row.name)
    val note = stringResource(
        when {
            ticked.isNotEmpty() -> Res.string.place_choose_later
            row.kind == PluginKind.APP || row.kind == PluginKind.SERVER -> Res.string.place_choose_none
            row.kind == PluginKind.SKILL -> Res.string.place_choose_none_skill
            else -> Res.string.place_choose_none_plugin
        },
    )
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    if (Nadi2Theme.isDesktop) Nadi2Dialog(onDismiss) {
        DialogSurface(width = 380.dp) {
            Text(title, Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            Column(Modifier.padding(top = Nadi2Spacing.md).heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                spaces.all.forEach { space -> CheckRow(space.name, space.id in ticked, { tick(space.id, it) }, Modifier.heightIn(min = 30.dp)) }
            }
            Text(note, Modifier.padding(top = Nadi2Spacing.sm, bottom = Nadi2Spacing.lg), color = colors.mutedForeground, style = type.caption)
            DialogButtons(stringResource(Res.string.app_save), save, onDismiss, enabled = ticked.isNotEmpty())
        }
    } else Nadi2BottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg).padding(bottom = 28.dp)) {
            Text(title, Modifier.padding(start = Nadi2Spacing.xs, top = Nadi2Spacing.sm, bottom = 10.dp).semantics { heading() }, color = colors.foreground, style = type.headline)
            Column(Modifier.weight(1f, fill = false).clip(RoundedCornerShape(Nadi2Radius.group)).background(colors.card).verticalScroll(rememberScrollState())) {
                spaces.all.forEachIndexed { index, space ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = colors.border)
                    val on = space.id in ticked
                    Row(
                        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { tick(space.id, it) }.heightIn(min = 52.dp).padding(horizontal = Nadi2Spacing.lg),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
                    ) {
                        Nadi2Icon(space.icon, 20.dp, colors.mutedForeground)
                        Text(space.name, Modifier.weight(1f), color = colors.foreground, style = type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (on) Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.link)
                    }
                }
            }
            Text(note, Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 10.dp, bottom = Nadi2Spacing.lg), color = colors.mutedForeground, style = type.caption)
            Nadi2Button(stringResource(Res.string.app_save), save, Modifier.fillMaxWidth(), pill = true, height = 44.dp, enabled = ticked.isNotEmpty())
        }
    }
}

/** The list's row of the skill or account [id] in the Space that shows, when the person can move it. */
@Composable
private fun placedRow(model: AppsViewModel, id: String): PluginRow? = pluginListOf(model, emptyList())?.here?.firstOrNull { it.item != null && it.has(id) }

/** "Works in" under an account on its app's page. Accounts added later follow the first, which has it. */
@Composable
internal fun AccountWorksIn(model: AppsViewModel, account: AppAccount) {
    val spaces = LocalNamedSpaces.current ?: return
    val row = placedRow(model, account.id) ?: return
    if (row.parts.firstOrNull { it == row.item?.id } ?: row.parts.first() != account.id) return
    HorizontalDivider(
        if (Nadi2Theme.isDesktop) Modifier else Modifier.padding(start = Nadi2Spacing.lg), thickness = 0.5.dp,
        color = if (Nadi2Theme.isDesktop) Nadi2Theme.colors.cardOutline else Nadi2Theme.colors.border,
    )
    WorksInRow(model, row, spaces)
}

/** "Works in" on a skill's page, with the skills that came with it, which move with it. */
@Composable
internal fun SkillWorksIn(model: AppsViewModel, skill: LibrarySkill) {
    val spaces = LocalNamedSpaces.current ?: return
    val row = placedRow(model, skill.id) ?: return
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        ConnectGroup { WorksInRow(model, row, spaces) }
        if (row.parts.size > 1 && skill.removesAlso.isNotEmpty()) PageNote(stringResource(Res.string.place_together, skill.removesAlso.joinToString(", ")))
    }
}

@Composable
private fun WorksInRow(model: AppsViewModel, row: PluginRow, spaces: NamedSpaces) {
    val colors = Nadi2Theme.colors
    val label = stringResource(Res.string.plugins_works_in)
    if (Nadi2Theme.isDesktop) Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(label, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body)
        WorksIn(model, row, spaces, room = 300.dp)
    } else {
        val line = @Composable { enabled: Boolean, open: (() -> Unit)? ->
            Row(
                Modifier.fillMaxWidth().then(if (open != null) Modifier.clickable(enabled = enabled, role = Role.DropdownList, onClick = open) else Modifier)
                    .heightIn(min = 48.dp).padding(horizontal = Nadi2Spacing.lg).alpha(if (enabled) 1f else 0.5f),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(label, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body)
                Text(placeWords(row.place!!, spaces, Nadi2Theme.type.body, room = 190.dp), color = colors.mutedForeground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (open != null) Nadi2Icon(Nadi2Icons.ChevronDown, 16.dp, colors.faintForeground)
            }
        }
        if (spaces.chooses) PlaceMenu(model, row, spaces, line) else line(true, null)
    }
}
