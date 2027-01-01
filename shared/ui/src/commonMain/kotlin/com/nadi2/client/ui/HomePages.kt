package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.ServerUnreachable
import com.nadi2.client.ui.components.cannotReach
import com.nadi2.client.ui.pages.PageContent
import com.nadi2.client.ui.pages.PageHost
import com.nadi2.client.ui.pages.PageIsGone
import com.nadi2.client.ui.pages.PhonePageBar
import com.nadi2.client.ui.pages.PagePanel
import com.nadi2.client.ui.pages.PageRequest
import com.nadi2.client.ui.pages.gone
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_choose_chat
import com.nadi2.client.ui.resources.home_new_bot
import com.nadi2.client.ui.resources.home_no_bots_body
import com.nadi2.client.ui.resources.home_no_bots_in
import com.nadi2.client.ui.resources.home_no_chats
import com.nadi2.client.ui.resources.home_no_chats_body
import com.nadi2.client.ui.resources.home_offline
import com.nadi2.client.ui.resources.templates_add_from
import com.nadi2.client.ui.spaces.LocalSpaceName
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** The open page over the whole window. Escape puts it back beside the chat. */
@Composable
internal fun FullSizePage(pages: PageHost, closes: Boolean = true) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    NoticedPage(
        pages,
        Modifier.fillMaxSize().focusRequester(focus).onKeyEvent {
            if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) return@onKeyEvent false
            pages.fullSize = false
            true
        }.focusable(),
        closes,
    )
}

/** The open page, with a line under it for how saving it went. */
@Composable
internal fun NoticedPage(pages: PageHost, modifier: Modifier, closes: Boolean = true, tabs: (@Composable (Modifier) -> Unit)? = null) {
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(PAGE_NOTICE_MS)
        notice = null
    }
    Column(modifier) {
        PagePanel(pages, { notice = it }, Modifier.weight(1f), closes, tabs)
        notice?.let {
            Text(it, Modifier.fillMaxWidth().background(Nadi2Theme.colors.muted).padding(horizontal = 14.dp, vertical = Nadi2Spacing.sm), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.caption)
        }
    }
}

private const val PAGE_NOTICE_MS = 3_500L

/** The wide layout's chat panel while no chat is open: offline notice, or what to do next. */
@Composable
internal fun ChatPane(empty: Boolean, offline: Boolean, nothingLoaded: Boolean, trying: Boolean, onRetry: () -> Unit, onNewBot: () -> Unit, onFromTemplate: (() -> Unit)?, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    if (nothingLoaded) return ServerUnreachable(trying, onRetry, modifier)
    Column(modifier) {
        if (offline) OfflineBanner(stringResource(Res.string.home_offline, cannotReach()), trying = trying, onRetry = onRetry)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (empty) {
                EmptyState(
                    spaceWords(Res.string.home_no_chats, Res.string.home_no_bots_in),
                    stringResource(if (LocalSpaceName.current == null) Res.string.home_no_chats_body else Res.string.home_no_bots_body),
                    actionLabel = stringResource(Res.string.home_new_bot),
                    onAction = onNewBot,
                    linkLabel = onFromTemplate?.let { stringResource(Res.string.templates_add_from) },
                    onLink = { onFromTemplate?.invoke() },
                )
            } else {
                Text(stringResource(Res.string.home_choose_chat), color = colors.faintForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
            }
        }
    }
}

/** A saved page a link named, and the key of the chat it opens beside; null for one on its own. */
internal class LinkedPage(val page: PageRequest, val chat: Any?)

/** A saved page on a phone with no chat behind it. One from a [listed] place goes back to its list, and says when it is not there any more. */
@Composable
internal fun PhoneSavedPage(pages: PageHost, listed: Boolean = false) {
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(PAGE_NOTICE_MS)
        notice = null
    }
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        PhonePageBar(pages, back = listed) { notice = it }
        // A closed page keeps its look while it slides away.
        var gone by remember { mutableStateOf(false) }
        if (pages.request != null) gone = listed && pages.gone
        if (gone) PageIsGone(Modifier.weight(1f).fillMaxWidth()) else PageContent(pages, Modifier.weight(1f).fillMaxWidth())
        notice?.let { Text(it, Modifier.fillMaxWidth().background(Nadi2Theme.colors.muted).padding(horizontal = 14.dp, vertical = Nadi2Spacing.sm).navigationBarsPadding(), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.caption) }
    }
}
