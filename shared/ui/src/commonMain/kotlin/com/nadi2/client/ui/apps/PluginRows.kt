package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.data.apps.PluginBots
import com.nadi2.client.data.apps.PluginKind
import com.nadi2.client.data.apps.PluginPlace
import com.nadi2.client.data.apps.PluginRow
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.needsYou
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.account_all_bots
import com.nadi2.client.ui.resources.account_bots_count
import com.nadi2.client.ui.resources.account_no_bots
import com.nadi2.client.ui.resources.account_status_needs_sign_in
import com.nadi2.client.ui.resources.account_status_not_working
import com.nadi2.client.ui.resources.account_status_off
import com.nadi2.client.ui.resources.connected_browse
import com.nadi2.client.ui.resources.place_all
import com.nadi2.client.ui.resources.place_count
import com.nadi2.client.ui.resources.place_from
import com.nadi2.client.ui.resources.place_only
import com.nadi2.client.ui.resources.place_organization
import com.nadi2.client.ui.resources.place_two
import com.nadi2.client.ui.resources.plugin_kind_plugin
import com.nadi2.client.ui.resources.plugin_kind_server
import com.nadi2.client.ui.resources.plugin_kind_skill
import com.nadi2.client.ui.resources.plugin_line
import com.nadi2.client.ui.resources.plugin_line_all_bots
import com.nadi2.client.ui.resources.plugin_line_no_bots
import com.nadi2.client.ui.resources.plugin_skills
import com.nadi2.client.ui.resources.plugins_empty
import com.nadi2.client.ui.resources.plugins_empty_in
import com.nadi2.client.ui.resources.plugins_empty_text
import com.nadi2.client.ui.resources.plugins_empty_text_in
import com.nadi2.client.ui.resources.tag_app
import com.nadi2.client.ui.resources.tag_channel
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The longest name of a Space that is read in full on a row. A longer one would be cut, so the row counts instead. */
private const val LONGEST_NAME = 12

/** The most letters two names take together on the computer's row. */
private const val LONGEST_TWO = 24

/** Whether [words] about a Space by its [name] can stand in [room]: a short name, and all of it seen. */
@Composable
internal fun fits(words: String, name: String, style: TextStyle, room: Dp): Boolean {
    if (name.length > LONGEST_NAME) return false
    return fits(words, style, room)
}

@Composable
private fun fits(words: String, style: TextStyle, room: Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val most = with(LocalDensity.current) { room.toPx() }
    return remember(measurer, words, style, most) { measurer.measure(words, style, maxLines = 1, softWrap = false).size.width <= most }
}

/** The room a phone's row has for what is at its end, which goes under the words once these are large. */
@Composable
internal fun phoneEndRoom(): Dp = if (LocalDensity.current.fontScale > LARGE_ROW_TEXT) 250.dp else 150.dp

/** The picture of a plugin: a letter for one whose Space has not said what it is. */
@Composable
internal fun PluginTile(row: PluginRow, size: Dp) = when (row.kind) {
    PluginKind.SKILL, PluginKind.PLUGIN, null -> SkillTile(row.name, row.mark, size)
    else -> AppLogo(row.name, row.logo, size, appId = row.appId, custom = row.kind == PluginKind.SERVER)
}

@Composable
internal fun kindWords(row: PluginRow): String? = when (row.kind) {
    PluginKind.APP -> stringResource(Res.string.tag_app)
    PluginKind.CHANNEL -> stringResource(Res.string.tag_channel)
    PluginKind.SKILL -> if (row.skills > 1) pluralStringResource(Res.plurals.plugin_skills, row.skills, row.skills) else stringResource(Res.string.plugin_kind_skill)
    PluginKind.SERVER -> stringResource(Res.string.plugin_kind_server)
    PluginKind.PLUGIN -> stringResource(Res.string.plugin_kind_plugin)
    null -> null
}

/** Who can use it: every bot, one by its name, or how many. Null when that is not known. */
@Composable
private fun botsWords(use: PluginBots?, bots: List<ChatRow>, inLine: Boolean): String? {
    if (use == null) return null
    val mine = bots.filter { it.id in use.ids }
    return when {
        use.every -> stringResource(if (inLine) Res.string.plugin_line_all_bots else Res.string.account_all_bots)
        use.name != null -> use.name
        // A chat app can be linked to bots of other Spaces.
        use.ids.isEmpty() || mine.isEmpty() -> stringResource(if (inLine) Res.string.plugin_line_no_bots else Res.string.account_no_bots)
        mine.size == 1 -> mine.single().name
        else -> pluralStringResource(Res.plurals.account_bots_count, mine.size, mine.size)
    }
}

@Composable
internal fun botsWords(row: PluginRow, bots: List<ChatRow>): String? = botsWords(row.bots, bots, inLine = false)

/** Under the name on a phone: what it is and who can use it. */
@Composable
internal fun pluginLine(row: PluginRow, bots: List<ChatRow>): String? {
    val kind = kindWords(row)
    val who = botsWords(row.bots, bots, inLine = true)
    return if (kind != null && who != null) stringResource(Res.string.plugin_line, kind, who) else kind ?: who
}

/** What keeps bots from using it, with the red hand; quiet for one that was turned off. */
@Composable
internal fun NeedsLine(status: AccountStatus, style: TextStyle, modifier: Modifier = Modifier) {
    val off = status == AccountStatus.DISABLED
    val ink = if (off) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.needsYou
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!off) Nadi2Icon(Nadi2Icons.Hand, 14.dp, ink)
        val words = when (status) {
            AccountStatus.DISABLED -> Res.string.account_status_off
            AccountStatus.NOT_WORKING -> Res.string.account_status_not_working
            else -> Res.string.account_status_needs_sign_in
        }
        Text(stringResource(words), color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Where a plugin works, as short as the [room] there is asks for. */
@Composable
internal fun placeWords(place: PluginPlace, spaces: NamedSpaces, style: TextStyle, room: Dp): String {
    val desktop = Nadi2Theme.isDesktop
    return when (place) {
        PluginPlace.AllSpaces -> stringResource(Res.string.place_all)
        PluginPlace.ThisSpace -> onlyWords(spaces.shown.name, style, room)
        PluginPlace.Organization -> {
            val name = spaces.organization
            if (name == null) stringResource(Res.string.place_organization) else if (desktop) stringResource(Res.string.place_from, name) else name
        }
        is PluginPlace.Spaces -> {
            val names = spaces.all.filter { it.id in place.ids }.map { it.name }
            val count = place.ids.distinct().size
            when {
                count == 1 -> onlyWords(names.singleOrNull(), style, room)
                else -> {
                    val two = if (desktop && count == 2 && names.size == 2 && names.sumOf { it.length } <= LONGEST_TWO) stringResource(Res.string.place_two, names[0], names[1]) else null
                    two?.takeIf { fits(it, style, room) } ?: pluralStringResource(Res.plurals.place_count, count, count)
                }
            }
        }
    }
}

@Composable
private fun onlyWords(name: String?, style: TextStyle, room: Dp): String {
    val words = name?.let { stringResource(Res.string.place_only, it) }
    return if (words != null && fits(words, name, style, room)) words else pluralStringResource(Res.plurals.place_count, 1, 1)
}

/** Where a plugin works, when the person cannot change it. */
@Composable
internal fun PlaceText(place: PluginPlace, spaces: NamedSpaces, room: Dp, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val style = if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (place == PluginPlace.Organization) Nadi2Icon(Nadi2Icons.Building2, 13.dp, colors.mutedForeground)
        Text(placeWords(place, spaces, style, room), color = colors.mutedForeground, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Nothing was added yet. */
@Composable
internal fun NoPlugins(onBrowse: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    Box(Modifier.fillMaxSize()) {
        EmptyState(
            spaceWords(Res.string.plugins_empty, Res.string.plugins_empty_in), spaceWords(Res.string.plugins_empty_text, Res.string.plugins_empty_text_in),
            if (desktop) Modifier.align(Alignment.Center) else Modifier.align(Alignment.TopCenter).padding(top = 80.dp),
            icon = Nadi2Icons.Blocks, actionLabel = stringResource(Res.string.connected_browse), actionIcon = null, onAction = onBrowse, compact = desktop,
        )
    }
}

/** Whether the words are so large that what stands at a row's end goes under them. */
internal const val LARGE_ROW_TEXT = 1.2f
