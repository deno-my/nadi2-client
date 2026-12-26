package com.nadi2.client.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.offline.KeptValue
import com.nadi2.client.data.offline.OfflineStore
import com.nadi2.client.data.pages.PinnedPage
import com.nadi2.client.data.pages.SidebarPinsApi
import com.nadi2.client.data.pages.SidebarPinsStore
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.accessibilityActions
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.PageIcon
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.opensMenu
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.page_pins_failed
import com.nadi2.client.ui.resources.page_pins_menu
import com.nadi2.client.ui.resources.page_pins_open
import com.nadi2.client.ui.resources.page_pins_pin
import com.nadi2.client.ui.resources.page_pins_remove
import com.nadi2.client.ui.resources.page_pins_remove_failed
import com.nadi2.client.ui.resources.page_pins_title
import com.nadi2.client.ui.resources.page_pins_unpin
import com.nadi2.client.ui.resources.page_share_menu
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The pages pinned over the chats, for each Space that was looked at. */
@Stable
internal class PagePins(private val transportIn: (spaceId: String) -> AppApiTransport, private val offline: OfflineStore? = null) : ViewModel() {
    /** Reads and changes run here, and go on when the list leaves the screen. */
    val scope: CoroutineScope get() = viewModelScope
    private val stores = HashMap<String, SidebarPinsStore>()

    fun of(spaceId: String): SidebarPinsStore = stores.getOrPut(spaceId) { SidebarPinsStore(SidebarPinsApi(transportIn(spaceId)), offline?.let { KeptValue(it, "pins:$spaceId") }) }
}

/** Reads the pins as they come on screen, and again when the window is looked at again. */
@Composable
private fun KeepPinsRead(pins: PagePins, store: SidebarPinsStore) {
    val window = LocalWindowInfo.current
    LaunchedEffect(store) {
        pins.scope.launch {
            store.showKept()
            store.load()
        }
        snapshotFlow { window.isWindowFocused }.drop(1).collect { if (it) pins.scope.launch { store.load() } }
    }
}

/** Pins the open page, or takes its pin off; null where pages are not pinned. */
@Composable
internal fun pagePinAction(host: PageHost, onNotice: (String) -> Unit): PlaceAction? {
    // The server pins a person's own pages.
    val request = host.request?.takeIf { !it.shared } ?: return null
    val pins = host.pins ?: return null
    val store = pins.of(request.spaceId ?: return null)
    val page = (host.page as? Nadi2Result.Success)?.value ?: return null
    LaunchedEffect(store) { if (!store.state.value.loaded) pins.scope.launch { store.load() } }
    val state by store.state.collectAsState()
    if (!state.loaded) return null
    val pinned = state.isPinned(request.pageId)
    val failed = stringResource(if (pinned) Res.string.page_pins_remove_failed else Res.string.page_pins_failed)
    return PlaceAction(stringResource(if (pinned) Res.string.page_pins_unpin else Res.string.page_pins_pin), if (pinned) Nadi2Icons.PinOff else Nadi2Icons.Pin) {
        pins.scope.launch {
            if (!store.setPinned(PinnedPage(request.pageId, page.title), !pinned)) {
                store.dismissFailed()
                onNotice(failed)
            }
        }
    }
}

/** The pinned pages of [spaceId] under their own heading, as in mockup 4; nothing while there are none. */
@Composable
internal fun PinnedPagesSection(pins: PagePins, spaceId: String, onOpen: (PinnedPage) -> Unit) {
    val store = remember(pins, spaceId) { pins.of(spaceId) }
    KeepPinsRead(pins, store)
    val state by store.state.collectAsState()
    var folded by remember { mutableStateOf(false) }
    LaunchedEffect(state.failed) {
        if (state.failed != null) {
            delay(NOTICE_MS)
            store.dismissFailed()
        }
    }
    val pages = state.pages
    val host = LocalPageHost.current
    val desk = host?.desk?.takeIf { it.shares }
    var sharing by remember(spaceId) { mutableStateOf<PageShareModel?>(null) }
    sharing?.let { if (Nadi2Theme.isDesktop) PageShareDialog(it) { sharing = null } else PageShareSheet(it, { sharing = null }, onSendCopy = null) }
    if (pages.isEmpty() && state.failed == null) return
    Column {
        SectionHeader(stringResource(Res.string.page_pins_title), collapsible = true, folded = folded, count = pages.size.takeIf { folded }, onClick = { folded = !folded })
        state.failed?.let {
            Text(
                stringResource(if (it.pinning) Res.string.page_pins_failed else Res.string.page_pins_remove_failed),
                Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 20.dp else Nadi2Spacing.lg, vertical = Nadi2Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
                color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption,
            )
        }
        if (!folded) for (page in pages) androidx.compose.runtime.key(page.id) {
            PinnedPageRow(page, onOpen = { onOpen(page) }, onShare = desk?.let { { sharing = it.shareOf(page.id, page.title, spaceId, onChanged = { host?.forget(PageRequest(page.id, page.title, spaceId)) }) } }, onUnpin = { pins.scope.launch { store.setPinned(page, false) } })
        }
    }
}

private const val NOTICE_MS = 4_000L

@Composable
private fun PinnedPageRow(page: PinnedPage, onOpen: () -> Unit, onShare: (() -> Unit)?, onUnpin: () -> Unit) {
    val menus = LocalMenuHost.current
    val title = stringResource(Res.string.page_pins_menu, page.title)
    val share = stringResource(Res.string.page_share_menu)
    val items = listOfNotNull(
        MenuItem(stringResource(Res.string.page_pins_open), Nadi2Icons.FileText, onClick = onOpen),
        onShare?.let { MenuItem(share, Nadi2Icons.Share, onClick = it) },
        MenuItem(stringResource(Res.string.page_pins_remove), Nadi2Icons.PinOff, startsGroup = true, onClick = onUnpin),
    )
    val key = "pinned-page-${page.id}"
    PageRow(
        page.title, lit = Nadi2Theme.isDesktop && menus.request?.key == key, onOpen,
        Modifier
            .opensMenu(title) { anchor, at -> menus.open(MenuRequest(title, items, anchor, at, preview = { PageRow(page.title, false, {}) }, key = key)) }
            .semantics { customActions = accessibilityActions(items) },
    )
}

@Composable
private fun PageRow(title: String, lit: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val fill = when {
        lit -> colors.sidebarAccent
        hovered && desktop -> colors.sidebarHover
        else -> Color.Transparent
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = if (desktop) 8.dp else 0.dp).clip(RoundedCornerShape(if (desktop) Nadi2Radius.row else 0.dp)).background(fill)
            .hoverable(interaction).clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(if (desktop) 34.dp else 48.dp).padding(horizontal = if (desktop) 12.dp else Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 12.dp else 16.dp),
    ) {
        Box(Modifier.size(if (desktop) 28.dp else 48.dp), contentAlignment = Alignment.Center) { PageIcon(if (desktop) 16.dp else 24.dp) }
        val style = Nadi2Theme.type.body
        Text(title, Modifier.weight(1f), color = colors.foreground, style = if (desktop) style else style.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
