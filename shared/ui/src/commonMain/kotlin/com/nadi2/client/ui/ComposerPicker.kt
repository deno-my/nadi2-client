package com.nadi2.client.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.apps.AccountKind
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.EVERYONE
import com.nadi2.client.data.thread.MentionApp
import com.nadi2.client.data.thread.MenuQuery
import com.nadi2.client.data.thread.Skill
import com.nadi2.client.data.thread.SlashAction
import com.nadi2.client.data.thread.mentionName
import com.nadi2.client.data.thread.mentionOptions
import com.nadi2.client.data.thread.mentionQuery
import com.nadi2.client.data.thread.mentionSpans
import com.nadi2.client.data.thread.slashActions
import com.nadi2.client.data.thread.slashQuery
import com.nadi2.client.data.thread.slashSkills
import com.nadi2.client.ui.apps.AppLogo
import com.nadi2.client.ui.apps.AppsViewModel
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.MenuLine
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.quotes.isChipChar
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_status_connected
import com.nadi2.client.ui.resources.account_status_needs_sign_in
import com.nadi2.client.ui.resources.chat_bot_fallback_name
import com.nadi2.client.ui.resources.composer_chat_settings
import com.nadi2.client.ui.resources.composer_compact
import com.nadi2.client.ui.resources.composer_compact_detail
import com.nadi2.client.ui.resources.composer_everyone
import com.nadi2.client.ui.resources.composer_everyone_detail
import com.nadi2.client.ui.resources.composer_remove_skill
import com.nadi2.client.ui.resources.composer_settings_general
import com.nadi2.client.ui.resources.composer_settings_usage
import com.nadi2.client.ui.resources.composer_side_chat
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal const val COMPOSER_PICKER_TAG = "composer-picker"

/** What `/` and `@` offer in one chat. */
@Immutable
data class ComposerOffers(
    val skills: List<Skill> = emptyList(),
    /** The bots of the chat's space, or of the group: the server wakes no others there. */
    val bots: List<ChatMember> = emptyList(),
    /** A group, where one row names all of [bots] at once. */
    val group: Boolean = false,
    val apps: List<MentionApp> = emptyList(),
    val actions: List<SlashAction> = emptyList(),
    val onAction: (SlashAction) -> Unit = {},
    /** The `/` menu opened: the skills may have changed since they were read. */
    val onSlash: () -> Unit = {},
    /** The `@` menu opened. */
    val onMention: () -> Unit = {},
)

/** One row of the menu over the composer. */
internal sealed interface PickerRow {
    data class OfSkill(val skill: Skill) : PickerRow
    data class OfAction(val action: SlashAction) : PickerRow
    /** All [count] bots of the group. */
    data class OfEveryone(val count: Int) : PickerRow
    data class OfBot(val bot: ChatMember) : PickerRow
    data class OfApp(val app: MentionApp) : PickerRow
}

/** Other words the server reads as [EVERYONE], unless a bot of the group is called so. */
private val EVERYONE_TOO = listOf("all", "所有人")

/** The names the `/` menu also finds its actions by, whatever the app's language. */
private val ENGLISH = mapOf(
    SlashAction.CHAT_SETTINGS to "Chat Settings",
    SlashAction.GENERAL to "Settings: General",
    SlashAction.USAGE to "Settings: Usage",
    SlashAction.SIDE_CHAT to "btw: Side chat",
    SlashAction.COMPACT to "Compact",
)

@Composable
private fun SlashAction.label(): String = stringResource(
    when (this) {
        SlashAction.CHAT_SETTINGS -> Res.string.composer_chat_settings
        SlashAction.GENERAL -> Res.string.composer_settings_general
        SlashAction.USAGE -> Res.string.composer_settings_usage
        SlashAction.SIDE_CHAT -> Res.string.composer_side_chat
        SlashAction.COMPACT -> Res.string.composer_compact
    },
)

/** What it does, where the name does not say. */
@Composable
private fun SlashAction.detail(): String = if (this == SlashAction.COMPACT) stringResource(Res.string.composer_compact_detail) else ""

private val SlashAction.icon: ImageVector
    get() = when (this) {
        SlashAction.CHAT_SETTINGS -> Nadi2Icons.Bot
        SlashAction.GENERAL -> Nadi2Icons.Settings
        SlashAction.USAGE -> Nadi2Icons.ChartColumn
        SlashAction.SIDE_CHAT -> Nadi2Icons.MessageSquare
        SlashAction.COMPACT -> Nadi2Icons.Minimize
    }

/** The menu over the composer: which `/` or `@` is being typed in [draft], its rows, and the lit one. */
@Stable
internal class ComposerPicker(private val draft: ChatDraft) {
    var offers by mutableStateOf(ComposerOffers())
    var labels by mutableStateOf(emptyMap<SlashAction, String>())

    /** What the row for all bots of a group is called in the app's language. */
    var everyone by mutableStateOf("")
    private var lit by mutableIntStateOf(0)

    /** The sign Escape or a press outside closed the menu for; it stays closed until that sign is gone. */
    private var dismissed by mutableStateOf<Pair<Boolean, Int>?>(null)

    private val mention: MenuQuery? by derivedStateOf { typed { text, caret -> mentionQuery(text.map { if (isChipChar(it)) ' ' else it }.joinToString(""), caret, draft.apps.map { it.name })?.takeIf { typed -> draft.bots.tags.none { it.start == typed.start } && !namesEveryone(text, typed) } } }
    private val slash: MenuQuery? by derivedStateOf { if (mention != null) null else typed { text, caret -> slashQuery(text, caret) } }
    private val query: MenuQuery? get() = mention ?: slash

    /** The sign being typed: whether it is `@`, and where it stands. */
    val sign: Pair<Boolean, Int>? by derivedStateOf { query?.let { (mention != null) to it.start } }

    val rows: List<PickerRow> by derivedStateOf {
        if (sign == null || sign == dismissed) return@derivedStateOf emptyList()
        mention?.let { return@derivedStateOf mentionRows(it.query) }
        val typed = slash ?: return@derivedStateOf emptyList()
        slashSkills(typed, offers.skills, draft.skills).map(PickerRow::OfSkill) +
            slashActions(typed, offers.actions) { listOfNotNull(ENGLISH[it], labels[it]) }.map(PickerRow::OfAction)
    }
    val litRow: Int get() = lit.coerceIn(0, (rows.size - 1).coerceAtLeast(0))

    private fun mentionRows(query: String): List<PickerRow> {
        val all = listOfNotNull(PickerRow.OfEveryone(offers.bots.size).takeIf { offers.group && offers.bots.isNotEmpty() })
        return mentionOptions(all + offers.bots.map(PickerRow::OfBot) + offers.apps.map(PickerRow::OfApp), query) {
            when (it) {
                // The other words only when typed in full: "@a" for a bot called Aina must not light the row that wakes them all.
                is PickerRow.OfEveryone -> query.lowercase().takeIf { word -> word in EVERYONE_TOO && offers.bots.none { bot -> bot.mentionName.equals(word, ignoreCase = true) } } ?: "$everyone $EVERYONE"
                is PickerRow.OfBot -> it.bot.mentionName
                is PickerRow.OfApp -> it.app.name
                else -> ""
            }
        }
    }

    /** The word that names all bots of the group already stands there in full. */
    private fun namesEveryone(text: CharSequence, typed: MenuQuery) = offers.group && text.substring(typed.start + 1, typed.end).equals(EVERYONE, ignoreCase = true)

    private fun typed(find: (CharSequence, Int) -> MenuQuery?): MenuQuery? {
        val selection = draft.text.selection
        return if (selection.collapsed) find(draft.text.text, selection.start) else null
    }

    fun light(index: Int) {
        lit = index
    }

    fun signChanged() {
        lit = 0
        if (dismissed != sign) dismissed = null
    }

    fun dismiss() {
        dismissed = sign
    }

    fun pick(row: PickerRow) {
        val typed = query ?: return
        when (row) {
            is PickerRow.OfSkill -> {
                draft.text.take(typed)
                if (draft.skills.none { it.id == row.skill.id }) draft.skills += row.skill
            }
            is PickerRow.OfAction -> {
                draft.text.take(typed)
                offers.onAction(row.action)
            }
            is PickerRow.OfApp -> {
                if (draft.apps.none { it.id == row.app.id }) draft.apps += row.app
                draft.text.name(typed, row.app.name)
            }
            is PickerRow.OfEveryone -> draft.text.name(typed, EVERYONE)
            is PickerRow.OfBot -> draft.bots.pick(row.bot, typed)
        }
    }

    /** Up and Down move, Return and Tab pick, Escape closes. Backspace in an empty composer takes off the last skill. */
    fun press(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (rows.isEmpty()) {
            if (event.key != Key.Backspace || draft.text.text.isNotEmpty() || draft.skills.isEmpty()) return false
            draft.skills.removeAt(draft.skills.lastIndex)
            return true
        }
        when (event.key) {
            Key.DirectionDown -> lit = (litRow + 1) % rows.size
            Key.DirectionUp -> lit = (litRow - 1 + rows.size) % rows.size
            Key.Enter, Key.NumPadEnter, Key.Tab -> if (event.isShiftPressed || event.isAltPressed) return false else pick(rows[litRow])
            Key.Escape -> dismiss()
            else -> return false
        }
        return true
    }
}

/** Puts `@name` in place of what was [typed] of it. */
internal fun TextFieldState.name(typed: MenuQuery, name: String) = edit {
    val named = "@$name" + if (typed.end == length) " " else ""
    replace(typed.start, typed.end, named)
    selection = TextRange(typed.start + named.length)
}

/** Takes the typed `/query` out, with one of the two spaces that would meet. */
private fun TextFieldState.take(typed: MenuQuery) = edit {
    val text = asCharSequence()
    val doubled = typed.end < length && text[typed.end] == ' ' && (typed.start == 0 || text[typed.start - 1].isWhitespace())
    replace(typed.start, typed.end + if (doubled) 1 else 0, "")
    selection = TextRange(typed.start)
}

@Composable
internal fun rememberComposerPicker(draft: ChatDraft, offers: ComposerOffers): ComposerPicker {
    val picker = remember(draft) { ComposerPicker(draft) }
    val labels = SlashAction.entries.associateWith { it.label() }
    val everyone = stringResource(Res.string.composer_everyone)
    LaunchedEffect(offers, labels, everyone) {
        picker.offers = offers
        picker.everyone = everyone
        picker.labels = labels
    }
    LaunchedEffect(picker, picker.sign) {
        picker.signChanged()
        picker.sign?.let { (mention, _) -> if (mention) offers.onMention() else offers.onSlash() }
    }
    return picker
}

/** What the composer offers in a chat with [botId]: skills from [api], and the apps the person has connected in the chat's own space. */
@Composable
internal fun rememberComposerOffers(
    api: ChatApi?,
    apps: AppsViewModel?,
    /** Reads the accounts of the chat's space. Those in [apps] are the first space's, which the server refuses in another. */
    spaceApps: AppsApi?,
    botId: String?,
    actions: List<SlashAction>,
    onAction: (SlashAction) -> Unit,
): ComposerOffers {
    val scope = rememberCoroutineScope()
    var skills by remember { mutableStateOf(emptyList<Skill>()) }
    var accounts by remember { mutableStateOf(emptyList<AppAccount>()) }
    val state = apps?.state?.collectAsState()?.value
    val latest by rememberUpdatedState(onAction)
    return remember(api, apps, spaceApps, botId, actions, skills, accounts, state) {
        ComposerOffers(
            skills = skills,
            apps = state?.copy(accounts = accounts)?.mentions(botId).orEmpty(),
            actions = actions,
            onAction = { latest(it) },
            // A list that cannot be read keeps what it had.
            onSlash = { if (api != null) scope.launch { api.skills().getOrNull()?.let { skills = it } } },
            onMention = {
                apps?.readOnce()
                if (spaceApps != null) scope.launch { spaceApps.accounts().getOrNull()?.let { accounts = it.accounts } }
            },
        )
    }
}

/** The apps `@` names for [botId]: one line an app, those that work first. One the bot is not given is left out. */
internal fun AppsState.mentions(botId: String?): List<MentionApp> =
    accounts.filter { botId == null || it.usableBy(botId) }
        .groupBy { account -> app(account.appId)?.id ?: account.id }
        .map { (id, accounts) ->
            val account = accounts.firstOrNull { it.connected } ?: accounts.first()
            val app = app(account.appId)
            MentionApp(
                id, app?.name ?: account.name, account.connected, account.appId, app?.logo,
                // A Microsoft account is a connection the server names to the bot itself.
                connectionId = account.id.takeIf { account.kind == AccountKind.MICROSOFT },
            )
        }
        .sortedByDescending { it.connected }

/** Colours the names of the [apps] and [bots] picked with `@`: an app's in [color], a bot's in its own of [botColors]. In a [group] the word for all its bots is in [color] too. */
@OptIn(ExperimentalFoundationApi::class)
internal data class MentionColors(private val apps: List<String>, private val color: Color, private val bots: BotTags, private val botColors: Map<String, Color>, private val group: Boolean = false) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val text = asCharSequence().toString()
        val tags = bots.tags
        for (name in apps) {
            var at = text.indexOf("@$name")
            while (at >= 0) {
                val end = at + name.length + 1
                if ((end == length || !text[end].isLetterOrDigit()) && tags.none { it.start == at }) addStyle(SpanStyle(color = color), at, end)
                at = text.indexOf("@$name", end)
            }
        }
        if (group) for (span in mentionSpans(text, listOf(EVERYONE) + tags.map { it.bot.mentionName })) if (span.name == EVERYONE) addStyle(SpanStyle(color = color), span.start, span.end)
        for (tag in tags) if (tag.end <= length) addStyle(SpanStyle(color = botColors[tag.bot.botId] ?: color), tag.start, tag.end)
    }
}

/** Over what it hangs from, as wide as that is. */
private class OverComposer(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        IntOffset(anchorBounds.left, (anchorBounds.top - gap - popupContentSize.height).coerceAtLeast(0))
}

/** The [composer] with the menu of [picker] over it. The composer keeps the focus and the keyboard. */
@Composable
internal fun WithComposerPicker(picker: ComposerPicker, modifier: Modifier = Modifier, composer: @Composable () -> Unit) {
    val density = LocalDensity.current
    var width by remember { mutableStateOf(0.dp) }
    Box(modifier.onSizeChanged { width = with(density) { it.width.toDp() } }) {
        composer()
        val rows = picker.rows
        if (rows.isEmpty()) return@Box
        val place = remember(density) { OverComposer(with(density) { 6.dp.roundToPx() }) }
        Popup(place, onDismissRequest = picker::dismiss, properties = PopupProperties(focusable = false)) {
            val desktop = Nadi2Theme.isDesktop
            Column(
                Modifier.width(width).heightIn(max = if (desktop) 320.dp else 290.dp).testTag(COMPOSER_PICKER_TAG).menuSurface()
                    .verticalScroll(rememberScrollState()).padding(vertical = if (desktop) 0.dp else 6.dp),
            ) {
                rows.forEachIndexed { index, row ->
                    // The actions stand apart from the skills.
                    if (row is PickerRow.OfAction && index > 0 && rows[index - 1] is PickerRow.OfSkill) MenuLine()
                    PickerRowView(row, picker.labels, lit = index == picker.litRow, onHover = { picker.light(index) }) { picker.pick(row) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PickerRowView(row: PickerRow, labels: Map<SlashAction, String>, lit: Boolean, onHover: () -> Unit, onPick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    LaunchedEffect(hovered) { if (hovered) onHover() }
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(lit) { if (lit) view.bringIntoView() }
    // A phone has no keys to move the lit row with, so it shows none.
    val onBlue = lit && desktop
    val ink = if (onBlue) Color.White else colors.foreground
    val quiet = if (onBlue) Color.White.copy(alpha = 0.85f) else colors.mutedForeground
    val mark: Dp = if (desktop) 16.dp else 22.dp
    val (name, detail) = when (row) {
        is PickerRow.OfSkill -> row.skill.name to row.skill.description
        is PickerRow.OfAction -> labels[row.action].orEmpty() to row.action.detail()
        is PickerRow.OfEveryone -> stringResource(Res.string.composer_everyone) to stringResource(Res.string.composer_everyone_detail, row.count)
        is PickerRow.OfBot -> row.bot.mentionName to stringResource(Res.string.chat_bot_fallback_name)
        is PickerRow.OfApp -> row.app.name to stringResource(if (row.app.connected) Res.string.account_status_connected else Res.string.account_status_needs_sign_in)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(view)
            .heightIn(min = if (desktop) 28.dp else Nadi2Layout.touchTarget)
            .clip(RoundedCornerShape(if (desktop) Nadi2Radius.mark else 0.dp))
            .background(if (onBlue) colors.menuHighlight else Color.Transparent)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onPick)
            .semantics { selected = lit }
            .padding(horizontal = if (desktop) 8.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (row) {
            is PickerRow.OfEveryone -> if (desktop) Nadi2Icon(Nadi2Icons.Users, mark, if (onBlue) ink else colors.mutedForeground) else {
                Box(Modifier.size(mark).clip(CircleShape).background(colors.secondary), contentAlignment = Alignment.Center) { Nadi2Icon(Nadi2Icons.Users, 14.dp, colors.foreground) }
            }
            is PickerRow.OfBot -> BotAvatar(row.bot.color, row.bot.botId, mark)
            is PickerRow.OfApp -> AppLogo(row.app.name, row.app.logo, mark, appId = row.app.appId)
            is PickerRow.OfSkill -> Nadi2Icon(Nadi2Icons.BookOpen, mark, if (onBlue) ink else colors.mutedForeground)
            is PickerRow.OfAction -> Nadi2Icon(row.action.icon, mark, if (onBlue) ink else colors.mutedForeground)
        }
        Text(name, color = ink, style = if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail.isNotBlank()) {
            Text(detail.replace('\n', ' '), Modifier.weight(1f), color = quiet, style = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The skills the next message uses, over the composer. */
@Composable
internal fun ComposerSkills(skills: List<Skill>, onRemove: (Skill) -> Unit) {
    if (skills.isEmpty()) return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        for (skill in skills) {
            Row(
                Modifier.heightIn(min = if (desktop) 28.dp else 36.dp).clip(RoundedCornerShape(Nadi2Radius.control)).background(colors.muted).padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Nadi2Icon(Nadi2Icons.BookOpen, if (desktop) 14.dp else 16.dp, colors.mutedForeground)
                Text(skill.name, Modifier.widthIn(max = 220.dp), color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Nadi2IconButton(
                    Nadi2Icons.X, stringResource(Res.string.composer_remove_skill, skill.name), { onRemove(skill) },
                    tint = colors.mutedForeground, iconSize = if (desktop) 13.dp else 15.dp, size = if (desktop) 24.dp else 36.dp,
                )
            }
        }
    }
}
