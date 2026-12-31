package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.settings.Appearance
import com.nadi2.client.ui.apps.AppsTab
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.searchFillInDialog
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.command_menu
import com.nadi2.client.ui.resources.command_appearance
import com.nadi2.client.ui.resources.command_new_bot
import com.nadi2.client.ui.resources.command_new_section
import com.nadi2.client.ui.resources.command_new_space
import com.nadi2.client.ui.resources.command_settings
import com.nadi2.client.ui.resources.command_skills
import com.nadi2.client.ui.resources.command_templates
import com.nadi2.client.ui.resources.command_none
import com.nadi2.client.ui.resources.command_shortcuts
import com.nadi2.client.ui.resources.group_new
import com.nadi2.client.ui.resources.settings_theme_dark
import com.nadi2.client.ui.resources.settings_theme_light
import com.nadi2.client.ui.resources.settings_theme_system
import com.nadi2.client.ui.resources.shortcut_cycle
import com.nadi2.client.ui.resources.shortcut_details
import com.nadi2.client.ui.resources.shortcut_dictate
import com.nadi2.client.ui.resources.shortcut_find
import com.nadi2.client.ui.resources.shortcut_focus
import com.nadi2.client.ui.resources.shortcut_go_to_bot
import com.nadi2.client.ui.resources.shortcut_history
import com.nadi2.client.ui.resources.shortcut_model
import com.nadi2.client.ui.resources.shortcut_new
import com.nadi2.client.ui.resources.shortcut_quote
import com.nadi2.client.ui.resources.shortcut_search_bots
import com.nadi2.client.ui.resources.shortcut_settings
import com.nadi2.client.ui.resources.shortcut_sidebar
import com.nadi2.client.ui.resources.shortcut_thinking
import com.nadi2.client.ui.resources.command_connect
import com.nadi2.client.ui.spaces.SpaceSettingsPage
import com.nadi2.client.ui.spaces.spaceSettingsTitle
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Something the command menu does besides opening a bot's chat. [checked] marks the choice that holds now; null for no choice. */
@Immutable
internal data class MenuAction(val label: String, val icon: ImageVector, val checked: Boolean = false, val run: () -> Unit)

/** The bots of [bots] whose name, description or last message has [query] in it. */
internal fun matchingBots(bots: List<ChatRow>, query: String): List<ChatRow> {
    val needle = query.trim()
    return if (needle.isEmpty()) bots else bots.filter { it.name.contains(needle, ignoreCase = true) || it.preview.contains(needle, ignoreCase = true) }
}

/** The bot [step] away from [current] in [bots], round from either end. With no bot open, the first or the last. */
internal fun nextBot(bots: List<ChatRow>, current: String?, step: Int): ChatRow? {
    if (bots.isEmpty()) return null
    val at = bots.indexOfFirst { it.id == current }
    return if (at < 0) (if (step > 0) bots.first() else bots.last()) else bots[(at + step).mod(bots.size)]
}

/** What the command menu offers besides the bots: what can be made, connected and set. Those not passed are not there. */
@Composable
internal fun menuActions(
    settings: SettingsUiState,
    onAppearance: (Appearance) -> Unit,
    onNewBot: () -> Unit,
    onNewGroup: (() -> Unit)?,
    onNewSection: (() -> Unit)?,
    onNewSpace: (() -> Unit)?,
    onApps: (AppsTab) -> Unit,
    onTemplates: (() -> Unit)?,
    onShortcuts: () -> Unit,
    onSettings: (SettingsPage) -> Unit,
    /** The sections the settings of the Space that shows have. */
    spacePages: List<SpaceSettingsPage> = emptyList(),
    onSpaceSettings: (SpaceSettingsPage) -> Unit = {},
): List<MenuAction> = buildList {
    add(MenuAction(stringResource(Res.string.command_new_bot), Nadi2Icons.Plus, run = onNewBot))
    onNewGroup?.let { add(MenuAction(stringResource(Res.string.group_new), Nadi2Icons.Users, run = it)) }
    onNewSection?.let { add(MenuAction(stringResource(Res.string.command_new_section), Nadi2Icons.FolderPlus, run = it)) }
    onNewSpace?.let { add(MenuAction(stringResource(Res.string.command_new_space), Nadi2Icons.Lock, run = it)) }
    add(MenuAction(stringResource(Res.string.command_connect), Nadi2Icons.Blocks) { onApps(AppsTab.ALL) })
    onTemplates?.let { add(MenuAction(stringResource(Res.string.command_templates), Nadi2Icons.LayoutTemplate, run = it)) }
    add(MenuAction(stringResource(Res.string.command_shortcuts), Nadi2Icons.Keyboard, run = onShortcuts))
    add(MenuAction(stringResource(Res.string.command_skills), Nadi2Icons.BookOpen) { onApps(AppsTab.SKILLS) })
    for (page in settings.pages) add(MenuAction(stringResource(Res.string.command_settings, stringResource(page.title)), Nadi2Icons.Settings) { onSettings(page) })
    val ofSpace = spaceSettingsTitle()
    for (page in spacePages) add(MenuAction("$ofSpace: ${stringResource(page.title)}", Nadi2Icons.SlidersHorizontal) { onSpaceSettings(page) })
    for (appearance in Appearance.entries) {
        val (name, icon) = when (appearance) {
            Appearance.SYSTEM -> Res.string.settings_theme_system to Nadi2Icons.Monitor
            Appearance.LIGHT -> Res.string.settings_theme_light to Nadi2Icons.Sun
            Appearance.DARK -> Res.string.settings_theme_dark to Nadi2Icons.Moon
        }
        add(MenuAction(stringResource(Res.string.command_appearance, stringResource(name)), icon, checked = settings.appearance == appearance) { onAppearance(appearance) })
    }
}

/** The command menu while it is open: what it lists, for the shortcuts that pick from it. */
@Stable
internal class CommandMenuState {
    var open by mutableStateOf(false)
    internal var bots: List<ChatRow> = emptyList()
    internal var onBot: (ChatRow) -> Unit = {}

    /** Opens the bot at [index] of those listed (Command-1 to Command-9). */
    fun pick(index: Int) {
        bots.getOrNull(index)?.let {
            open = false
            onBot(it)
        }
    }
}

/** A field to find a bot or something to do, and what it finds; the arrows and Return choose. */
@Composable
internal fun CommandMenu(state: CommandMenuState, bots: List<ChatRow>, actions: List<MenuAction>, onBot: (ChatRow) -> Unit) {
    if (!state.open) return
    val close = { state.open = false }
    val colors = Nadi2Theme.colors
    val search = rememberTextFieldState()
    val query = search.text.toString()
    val foundBots = remember(bots, query) { matchingBots(bots, query) }
    val foundActions = remember(actions, query) { actions.filter { it.label.contains(query.trim(), ignoreCase = true) } }
    SideEffect {
        state.bots = foundBots
        state.onBot = onBot
    }
    val count = foundBots.size + foundActions.size
    var chosen by remember(query) { mutableIntStateOf(0) }
    val run: (Int) -> Unit = { index ->
        if (index in 0 until count) {
            close()
            if (index < foundBots.size) onBot(foundBots[index]) else foundActions[index - foundBots.size].run()
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(chosen, count) {
        val shown = list.layoutInfo.visibleItemsInfo.filter { it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset }.map { it.index }
        if (count > 0 && shown.isNotEmpty() && chosen !in shown) list.scrollToItem((if (chosen < shown.first()) chosen else chosen - shown.size + 1).coerceAtLeast(0))
    }
    val focus = remember { FocusRequester() }
    val title = stringResource(Res.string.command_menu)
    Nadi2Dialog(close) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        DialogSurface(Modifier.semantics { contentDescription = title }, width = 560.dp, padding = PaddingValues(Nadi2Spacing.sm)) {
            SearchField(
                search,
                Modifier.focusRequester(focus).onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> chosen = if (count == 0) 0 else (chosen + 1) % count
                        Key.DirectionUp -> chosen = if (count == 0) 0 else (chosen + count - 1) % count
                        Key.Enter, Key.NumPadEnter -> run(chosen)
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                },
                fill = searchFillInDialog,
            )
            if (count == 0) {
                Text(stringResource(Res.string.command_none), Modifier.align(Alignment.CenterHorizontally).padding(vertical = Nadi2Spacing.xl), color = colors.mutedForeground, style = Nadi2Theme.type.control)
                return@DialogSurface
            }
            LazyColumn(Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm).heightIn(max = 320.dp), list) {
                itemsIndexed(foundBots, key = { _, bot -> "bot ${bot.id}" }) { index, bot ->
                    MenuRow(index == chosen, bot.name, bot.preview.trim(), onClick = { run(index) }, mark = { BotAvatar(bot.color, bot.id, 28.dp, working = bot.working) }) {
                        if (index < SHORTCUT_BOTS) KeyCap("\u2318${index + 1}")
                    }
                }
                itemsIndexed(foundActions, key = { _, action -> "action ${action.label}" }) { index, action ->
                    val place = foundBots.size + index
                    MenuRow(place == chosen, action.label, "", onClick = { run(place) }, mark = {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(colors.muted), contentAlignment = Alignment.Center) { Nadi2Icon(action.icon, 15.dp, colors.mutedForeground) }
                    }) { if (action.checked) Nadi2Icon(Nadi2Icons.Check, 15.dp, colors.mutedForeground) }
                }
            }
        }
    }
}

/** How many bots of a list have a shortcut: Command-1 to Command-9. */
private const val SHORTCUT_BOTS = 9

@Composable
private fun MenuRow(chosen: Boolean, name: String, detail: String, onClick: () -> Unit, mark: @Composable () -> Unit, trailing: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (chosen || hovered) colors.accent else colors.dialog)
            .clickable(interaction, indication = null, onClick = onClick)
            .semantics { selected = chosen }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        mark()
        Column(Modifier.weight(1f)) {
            Text(name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** A key, or keys pressed together, as a small cap. Give it a [fill] where the surface has the colour of the usual one. */
@Composable
internal fun KeyCap(keys: String, modifier: Modifier = Modifier, fill: Color = Nadi2Theme.colors.muted) {
    val colors = Nadi2Theme.colors
    Box(modifier.clip(RoundedCornerShape(5.dp)).background(fill).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(keys, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
    }
}

/** Every shortcut of the app on a Mac. [dictates] and [picksModel] leave out those of things that are not there. */
@Composable
internal fun ShortcutsDialog(dictates: Boolean, picksModel: Boolean, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val rows = listOfNotNull(
        Res.string.command_menu to listOf("\u2318K"),
        Res.string.shortcut_new to listOf("\u2318N"),
        Res.string.shortcut_find to listOf("\u2318F"),
        Res.string.shortcut_search_bots to listOf("\u21E7\u2318F"),
        Res.string.shortcut_sidebar to listOf("\u2318B"),
        Res.string.shortcut_focus to listOf("\u2318I"),
        Res.string.shortcut_quote to listOf("\u2318L"),
        (Res.string.shortcut_dictate to listOf("\u2318D")).takeIf { dictates },
        (Res.string.shortcut_model to listOf("\u21E7\u2318M")).takeIf { picksModel },
        (Res.string.shortcut_thinking to listOf("\u21E7\u2318E")).takeIf { picksModel },
        Res.string.shortcut_details to listOf("\u21E7\u2318,"),
        Res.string.command_connect to listOf("\u21E7\u2318A"),
        Res.string.shortcut_go_to_bot to listOf("\u23181\u20139"),
        Res.string.shortcut_cycle to listOf("\u2303Tab", "\u2303\u21E7Tab"),
        Res.string.shortcut_history to listOf("\u2318[", "\u2318]"),
        Res.string.shortcut_settings to listOf("\u2318,"),
        Res.string.command_shortcuts to listOf("\u2318/"),
    )
    Nadi2Dialog(onDismiss) {
        DialogSurface(width = 420.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.command_shortcuts), Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
                CloseButton(onDismiss)
            }
            Column(Modifier.padding(top = Nadi2Spacing.sm).heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                rows.forEachIndexed { index, (label, keys) ->
                    if (index > 0) HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(label), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.control)
                        for (chord in keys) KeyCap(chord)
                    }
                }
            }
        }
    }
}
