package com.nadi2.client.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.pages.SharedPage
import com.nadi2.client.ui.NoticedPage
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.rowTime
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PageIcon
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_yesterday
import com.nadi2.client.ui.resources.openwork_yesterday
import com.nadi2.client.ui.resources.page_shared_comments
import com.nadi2.client.ui.resources.page_shared_failed
import com.nadi2.client.ui.resources.page_shared_from
import com.nadi2.client.ui.resources.page_shared_mine
import com.nadi2.client.ui.resources.page_shared_more
import com.nadi2.client.ui.resources.page_shared_no_match
import com.nadi2.client.ui.resources.page_shared_none
import com.nadi2.client.ui.resources.page_shared_search
import com.nadi2.client.ui.resources.page_shared_tab
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The pages shared with the person, where the server has them. */
@Composable
internal fun sharedPages(): SharedPagesModel? = LocalPageHost.current?.desk?.takeIf { it.reviews }?.shared

/** [sharedPages] on a phone whose server has no list of a Space's pages: with no Pages to be in, they are in Artifacts. */
@Composable
internal fun sharedPagesInArtifacts(): SharedPagesModel? = sharedPages()?.takeUnless { LocalPageHost.current?.desk?.lists == true }

/** "Yours" and "Shared with me" over the lists of Artifacts. */
@Composable
internal fun ArtifactsTabs(shared: SharedPagesModel, modifier: Modifier = Modifier) = SegmentedControl(
    listOf(Segment(false, stringResource(Res.string.page_shared_mine)), Segment(true, stringResource(Res.string.page_shared_tab))),
    shared.chosen, { shared.chosen = it }, modifier.fillMaxWidth(),
)

/** The list of pages shared with the person. A computer has a search over it, and opens the first. */
@Composable
internal fun SharedPagesList(shared: SharedPagesModel, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    LaunchedEffect(shared) { shared.load(openFirst = desktop) }
    Column(modifier.fillMaxSize()) {
        if (desktop) SearchField(shared.query, Modifier.padding(horizontal = Nadi2Spacing.md).padding(bottom = 8.dp), placeholder = stringResource(Res.string.page_shared_search), onClear = { shared.query.clearText() })
        val shown = shared.shown
        when {
            shared.failed -> RetryLine(stringResource(Res.string.page_shared_failed)) { shared.load(openFirst = desktop) }
            shared.pages == null -> Spinner()
            shown.isEmpty() -> Text(
                stringResource(if (shared.pages.isNullOrEmpty()) Res.string.page_shared_none else Res.string.page_shared_no_match),
                Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 40.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center,
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(shown, key = { it.id }) { SharedPageRow(it, selected = desktop && shared.host.request?.pageId == it.id) { shared.open(it) } }
                if (shared.hasMore) item {
                    Box(Modifier.fillMaxWidth().padding(Nadi2Spacing.sm), contentAlignment = Alignment.Center) {
                        Nadi2Button(stringResource(Res.string.page_shared_more), shared::loadMore, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
                    }
                }
                if (!desktop) item { Box(Modifier.navigationBarsPadding()) }
            }
        }
    }
}

@Composable
private fun SharedPageRow(page: SharedPage, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.row)).background(if (selected) colors.accent else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick).semantics { this.selected = selected }.padding(horizontal = 10.dp, vertical = if (desktop) 7.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageIcon(if (desktop) 18.dp else 24.dp)
        Column(Modifier.weight(1f)) {
            Text(page.title, color = colors.foreground, style = if (desktop) type.control.copy(fontWeight = FontWeight.Medium) else type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // In the middle of a line here.
            val time = page.updatedAt?.let { rowTime(it) }?.let { if (it == stringResource(Res.string.chat_yesterday)) stringResource(Res.string.openwork_yesterday) else it }
            val owner = page.owner
            val from = if (owner != null && time != null) stringResource(Res.string.page_shared_from, owner, time) else owner ?: time
            from?.let { Text(it, color = colors.mutedForeground, style = if (desktop) type.caption else type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (page.comments > 0) {
            val said = stringResource(Res.string.page_shared_comments, page.comments)
            Row(Modifier.clearAndSetSemantics { contentDescription = said }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Nadi2Icon(Nadi2Icons.MessageSquare, 14.dp, colors.mutedForeground)
                Text("${page.comments}", color = colors.mutedForeground, style = type.caption)
            }
        }
    }
}

/** The open shared page beside its list on a computer. */
@Composable
internal fun SharedPagePane(shared: SharedPagesModel, modifier: Modifier = Modifier) = PageBesideList(shared.host, modifier)

/** The page open in [host], beside a list that stands apart from the chats. At full size it is over the whole window, and not here. */
@Composable
internal fun PageBesideList(host: PageHost, modifier: Modifier = Modifier) {
    val window = LocalPageHost.current
    DisposableEffect(window, host) {
        window?.guest = host
        onDispose {
            window?.guest = null
            host.fullSize = false
        }
    }
    if (host.request != null && !host.fullSize) NoticedPage(host, modifier, closes = false)
}
