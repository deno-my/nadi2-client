package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.FoundIn
import com.nadi2.client.data.chats.SearchHit
import com.nadi2.client.data.chats.SearchState
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.FilterPill
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_all_chats
import com.nadi2.client.ui.resources.search_found_nothing
import com.nadi2.client.ui.resources.search_kind_bot
import com.nadi2.client.ui.resources.search_kind_file
import com.nadi2.client.ui.resources.search_kind_group
import com.nadi2.client.ui.resources.search_kind_link
import com.nadi2.client.ui.resources.search_kind_message
import com.nadi2.client.ui.resources.search_kind_routine
import com.nadi2.client.ui.resources.search_searching
import com.nadi2.client.ui.resources.search_show_bots
import com.nadi2.client.ui.resources.search_show_files
import com.nadi2.client.ui.resources.search_show_groups
import com.nadi2.client.ui.resources.search_show_links
import com.nadi2.client.ui.resources.search_show_messages
import com.nadi2.client.ui.resources.search_show_routines
import com.nadi2.client.ui.resources.search_show_what
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What a phone's search can be narrowed to. */
internal enum class SearchFilter(val label: StringResource, private val hit: String?, private val chat: ChatRow.Kind? = null) {
    ALL(Res.string.home_all_chats, null),
    BOTS(Res.string.search_show_bots, SearchHit.CHAT, ChatRow.Kind.BOT),
    GROUPS(Res.string.search_show_groups, SearchHit.CHAT, ChatRow.Kind.GROUP),
    MESSAGES(Res.string.search_show_messages, SearchHit.MESSAGE),
    FILES(Res.string.search_show_files, SearchHit.FILE),
    LINKS(Res.string.search_show_links, SearchHit.LINK),
    ROUTINES(Res.string.search_show_routines, SearchHit.ROUTINE),
    ;

    fun narrow(found: List<FoundIn>): List<FoundIn> = if (this == ALL) found else found
        .map { each -> each.copy(chats = each.chats.filter { it.kind == chat }, hits = each.hits.filter { it.kind == hit && (chat == null || it.chatKind == chat) }) }
        .filter { it.chats.isNotEmpty() || it.hits.isNotEmpty() }
}

/** The filters of a phone's search, where the spaces' tabs are otherwise. */
@Composable
internal fun SearchFilters(chosen: SearchFilter, onChoose: (SearchFilter) -> Unit) {
    val what = stringResource(Res.string.search_show_what)
    Row(
        Modifier.fillMaxWidth().semantics { contentDescription = what }.horizontalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.lg, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (filter in SearchFilter.entries) FilterPill(stringResource(filter.label), filter == chosen) { onChoose(filter) }
    }
}

/**
 * What a search [found], each space under its name. The chats already listed look as they do in
 * the list ([chatRow]); one of another organization, and anything else, opens through [onOpen].
 */
@Composable
internal fun SearchResults(
    found: List<FoundIn>,
    search: SearchState,
    query: String,
    onRetry: () -> Unit,
    onOpen: (SearchTarget) -> Unit,
    isListed: (ChatRow) -> Boolean,
    chatRow: @Composable (ChatRow) -> Unit,
    /** The room a phone's bottom bar takes. */
    end: Dp,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        for (each in found) {
            val space = each.space.spaceId
            val label = each.label
            if (label != null) item(key = "space $space", contentType = "header") { SectionHeader(label) }
            else item(key = "top", contentType = "space") { Spacer(Modifier.height(Nadi2Spacing.sm)) }
            items(each.chats, key = { "$space ${it.kind} ${it.id}" }, contentType = { "chat" }) { row ->
                if (isListed(row)) chatRow(row)
                else ChatRowItem(
                    row.name, row.preview, time = "", unread = row.unread, highlight = query,
                    onClick = { onOpen(SearchTarget(space, row.kind, row.id)) },
                ) { ChatAvatar(row, Nadi2Theme.dimens.chatAvatar) }
            }
            items(each.hits, key = { "$space ${it.key}" }, contentType = { "hit" }) { hit ->
                ChatRowItem(
                    hit.title, hit.preview, time = stringResource(hit.label), unread = false, highlight = query,
                    onClick = { onOpen(SearchTarget(space, hit.chatKind, hit.chatId, hit.messageId.takeIf { hit.kind != SearchHit.CHAT }, hit.routineId)) },
                ) { HitAvatar(hit, each.space.rows.firstOrNull { it.kind == hit.chatKind && it.id == hit.chatId }) }
            }
        }
        val error = search.error
        if (error != null && !search.loading) item(key = "error") { RetryLine(error.userText(), onRetry) }
        else if (search.loading || found.isEmpty()) item(key = "status") {
            Text(
                stringResource(if (search.loading) Res.string.search_searching else Res.string.search_found_nothing),
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = Nadi2Spacing.lg).semantics { liveRegion = LiveRegionMode.Polite },
                color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
            )
        }
        item(key = "end") { Spacer(Modifier.height(end)) }
    }
}

private val SearchHit.label: StringResource
    get() = when (kind) {
        SearchHit.MESSAGE -> Res.string.search_kind_message
        SearchHit.FILE -> Res.string.search_kind_file
        SearchHit.LINK -> Res.string.search_kind_link
        SearchHit.ROUTINE -> Res.string.search_kind_routine
        else -> if (chatKind == ChatRow.Kind.GROUP) Res.string.search_kind_group else Res.string.search_kind_bot
    }

/** The chat something was found in, or a picture of what it is for a chat the list does not have. */
@Composable
private fun HitAvatar(hit: SearchHit, chat: ChatRow?) {
    val size = Nadi2Theme.dimens.chatAvatar
    if (chat != null) return ChatAvatar(chat, size)
    val icon = when (hit.kind) {
        SearchHit.FILE -> Nadi2Icons.File
        SearchHit.LINK -> Nadi2Icons.Link
        SearchHit.ROUTINE -> Nadi2Icons.Repeat
        else -> Nadi2Icons.MessageSquare
    }
    Box(Modifier.size(size).clip(CircleShape).background(Nadi2Theme.colors.secondary), contentAlignment = Alignment.Center) { Nadi2Icon(icon, size / 2, Nadi2Theme.colors.mutedForeground) }
}
