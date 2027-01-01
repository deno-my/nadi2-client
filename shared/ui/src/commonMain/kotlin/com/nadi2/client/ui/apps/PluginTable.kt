package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.PluginRow
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.plugins_col_bots
import com.nadi2.client.ui.resources.plugins_col_bots_in
import com.nadi2.client.ui.resources.plugins_col_kind
import com.nadi2.client.ui.resources.plugins_col_name
import com.nadi2.client.ui.resources.plugins_empty_in
import com.nadi2.client.ui.resources.plugins_in
import com.nadi2.client.ui.resources.plugins_not_in
import com.nadi2.client.ui.resources.plugins_works_in
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The width the table's columns are made for. In a narrower window they all shrink alike. */
private val FULL_WIDTH = 1040.dp

/** The columns after the name, which takes the rest. */
private class Columns(room: Dp, spaces: Boolean) {
    private val part = (room / FULL_WIDTH).coerceAtMost(1f)
    val kind = 150.dp * part
    val bots = 230.dp * part
    val where = 270.dp * part
    val end = if (spaces) 190.dp * part else 30.dp
}

/**
 * The computer's Added tab: what works in the Space that shows, with its kind, its bots and where else
 * it works, and under it the person's other plugins. A row opens the plugin's sheet.
 */
@Composable
internal fun PluginTables(model: AppsViewModel, bots: List<ChatRow>, query: String, onBrowse: () -> Unit) {
    val list = pluginListOf(model, bots) ?: return Spinner()
    // Nothing is said of Spaces to a person with one, nor by a server that does not say.
    val spaces = LocalNamedSpaces.current?.takeIf { model.knowsPlaces() }
    val words = query.trim()
    val here = list.here.filter { it.matches(words) }
    val elsewhere = if (spaces == null) emptyList() else list.elsewhere.filter { it.matches(words) }
    if (here.isEmpty() && elsewhere.isEmpty()) {
        if (words.isEmpty()) NoPlugins(onBrowse) else Box(Modifier.fillMaxSize()) { NoMatch(words, Modifier.align(Alignment.Center)) }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = Columns(maxWidth - 92.dp, spaces != null)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 28.dp, end = 28.dp, bottom = 28.dp)) {
            if (spaces != null && (here.isNotEmpty() || words.isEmpty())) TableHead(stringResource(Res.string.plugins_in, spaces.shown.name), top = 0.dp)
            if (here.isNotEmpty()) Table(model, columns, spaces, here, header = true) { row ->
                Cell(columns.kind, kindWords(row))
                Box(Modifier.width(columns.bots).padding(end = Nadi2Spacing.sm)) {
                    if (row.needs != null) NeedsLine(row.needs!!, Nadi2Theme.type.control) else CellText(botsWords(row, bots).orEmpty(), Nadi2Theme.colors.foreground)
                }
                if (spaces != null) Box(Modifier.width(columns.where).padding(end = Nadi2Spacing.sm)) { WorksIn(model, row, spaces, columns.where - Nadi2Spacing.sm) }
                Row(Modifier.width(columns.end), Arrangement.End) { Nadi2Icon(Nadi2Icons.ChevronRight, 14.dp, Nadi2Theme.colors.faintForeground) }
            } else if (words.isEmpty()) Text(stringResource(Res.string.plugins_empty_in, spaces!!.shown.name), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.control)
            if (elsewhere.isNotEmpty()) {
                TableHead(stringResource(Res.string.plugins_not_in, spaces!!.shown.name), top = 14.dp)
                Table(model, columns, spaces, elsewhere, header = false) { row ->
                    Cell(columns.kind, kindWords(row))
                    Box(Modifier.width(columns.bots))
                    Box(Modifier.width(columns.where).padding(end = Nadi2Spacing.sm)) { row.place?.let { PlaceText(it, spaces, columns.where - Nadi2Spacing.sm) } }
                    Row(Modifier.width(columns.end), Arrangement.End) { AddToSpace(model, row, spaces, columns.end) }
                }
            }
        }
    }
}

@Composable
private fun TableHead(title: String, top: Dp) = Text(
    title, Modifier.padding(top = top, bottom = Nadi2Spacing.sm).semantics { heading() },
    color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline, maxLines = 1, overflow = TextOverflow.Ellipsis,
)

@Composable
private fun CellText(text: String, ink: androidx.compose.ui.graphics.Color) = Text(text, color = ink, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun Cell(width: Dp, text: String?) = Box(Modifier.width(width).padding(end = Nadi2Spacing.sm)) { if (text != null) CellText(text, Nadi2Theme.colors.mutedForeground) }

@Composable
private fun Table(model: AppsViewModel, columns: Columns, spaces: NamedSpaces?, rows: List<PluginRow>, header: Boolean, cells: @Composable (PluginRow) -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.dialog).hairline(colors.cardOutline, shape)) {
        if (header) Row(Modifier.fillMaxWidth().background(colors.muted.copy(alpha = 0.5f)).heightIn(min = 34.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { CellText(stringResource(Res.string.plugins_col_name), colors.mutedForeground) }
            Cell(columns.kind, stringResource(Res.string.plugins_col_kind))
            Cell(columns.bots, if (spaces == null) stringResource(Res.string.plugins_col_bots) else spaceWords(Res.string.plugins_col_bots, Res.string.plugins_col_bots_in))
            if (spaces != null) Cell(columns.where, stringResource(Res.string.plugins_works_in))
            Box(Modifier.width(columns.end))
        }
        rows.forEachIndexed { index, row -> key(row.key) {
            if (index > 0 || header) HorizontalDivider(thickness = 0.5.dp, color = colors.cardOutline)
            val lit = lit(model, row)
            val seen = remember { BringIntoViewRequester() }
            if (lit.on) LaunchedEffect(Unit) { seen.bringIntoView() }
            val open = row.opens?.let { key -> { model.openPlugin(key) } }
            Row(
                Modifier.fillMaxWidth().bringIntoViewRequester(seen).background(lit.fill).then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier.semantics(mergeDescendants = true) { }).heightIn(min = 47.dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).padding(end = Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    PluginTile(row, 30.dp)
                    Text(row.name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                cells(row)
            }
        } }
    }
}
