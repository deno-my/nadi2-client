package com.nadi2.client.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.Nadi2Type
import com.nadi2.client.ui.theme.botColor
import com.nadi2.client.ui.theme.toTextStyle
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The places the menu leads to. Only Chats and Settings have content in this first version. */
enum class Destination(val title: String) {
    CHATS("Chats"),
    PAGES("Pages"),
    ROUTINES("Routines"),
    MEETINGS("Meetings"),
    COMPUTERS("Computers"),
    SETTINGS("Settings"),
}

/** Wider than this, the list sits in a sidebar beside the open chat (Mac, iPad, desktop). */
val TwoPaneMinWidth = 700.dp

/** Width of the list sidebar in the two-pane layout. */
val SidebarWidth = 280.dp

/**
 * How much of the chat list stays on screen while the phone menu is open: enough of the avatars,
 * names and top bar to read as the same list pushed aside, not as a second list of bots.
 */
val MenuPeekWidth = 120.dp

/**
 * The signed-in home: the chat list, with the menu behind it. On a phone the list fills the
 * screen and slides aside to show the menu; on a wide window the list is a 280dp sidebar next to
 * the chat pane, which stays empty until chats open in a later version.
 */
@Composable
fun HomeScreen(session: SessionManager, signedIn: SessionState.SignedIn) {
    val scope = rememberCoroutineScope()
    val store = remember(signedIn) {
        ChatListStore(session.appApi(), scope, onSessionRefused = { session.onSessionRefused(signedIn.token) })
    }
    DisposableEffect(store) {
        store.start()
        onDispose { store.stop() }
    }
    val state by store.state.collectAsState()
    var destination by remember { mutableStateOf(Destination.CHATS) }
    val signOut: () -> Unit = { scope.launch { session.signOut() } }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val wide = maxWidth >= TwoPaneMinWidth
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(SidebarWidth).fillMaxHeight()) {
                    MenuShell(
                        list = state.list,
                        destination = destination,
                        onDestination = { destination = it },
                        menuWidth = SidebarWidth - 40.dp,
                    ) { openMenu -> Foreground(destination, state.list, store, openMenu, signOut, signedIn, wide = true) }
                }
                VerticalDivider(color = Nadi2Theme.colors.sidebarBorder)
                EmptyPane(destination)
            }
        } else {
            MenuShell(
                list = state.list,
                destination = destination,
                onDestination = { destination = it },
                menuWidth = (maxWidth - MenuPeekWidth).coerceIn(220.dp, 320.dp),
            ) { openMenu -> Foreground(destination, state.list, store, openMenu, signOut, signedIn, wide = false) }
        }
    }
}

@Composable
private fun Foreground(
    destination: Destination,
    list: ChatList,
    store: ChatListStore,
    openMenu: () -> Unit,
    signOut: () -> Unit,
    signedIn: SessionState.SignedIn,
    wide: Boolean,
) {
    when (destination) {
        Destination.CHATS -> ChatListPane(store, openMenu, wide)
        Destination.SETTINGS -> SettingsPane(signedIn, openMenu, signOut)
        else -> PlaceholderPane(destination.title, openMenu)
    }
}

/**
 * The menu behind the foreground pane. The ☰ button or a swipe to the right slides the pane over
 * to show the menu; a tap on the pane or a swipe back closes it.
 */
@Composable
private fun MenuShell(
    list: ChatList,
    destination: Destination,
    onDestination: (Destination) -> Unit,
    menuWidth: androidx.compose.ui.unit.Dp,
    foreground: @Composable (openMenu: () -> Unit) -> Unit,
) {
    val colors = Nadi2Theme.colors
    val scope = rememberCoroutineScope()
    val widthPx = with(LocalDensity.current) { menuWidth.toPx() }
    val offset = remember { Animatable(0f) }
    fun settle(open: Boolean) = scope.launch { offset.animateTo(if (open) widthPx else 0f, tween(220)) }
    val dragState = rememberDraggableState { delta ->
        scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, widthPx)) }
    }

    Box(Modifier.fillMaxSize().background(colors.sidebar)) {
        Menu(
            list = list,
            destination = destination,
            onSelect = {
                onDestination(it)
                settle(false)
            },
            modifier = Modifier.width(menuWidth).fillMaxHeight(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .graphicsLayer { shadowElevation = if (offset.value > 0f) 12f else 0f }
                .background(colors.background)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStopped = { velocity -> settle(velocity > 400f || (velocity > -400f && offset.value > widthPx / 2)) },
                ),
        ) {
            foreground { settle(offset.targetValue < widthPx / 2) }
            if (offset.value > 0f) {
                // While the menu shows, the pane is dimmed so it reads as the list set aside, and a
                // tap on it closes the menu instead of opening a chat.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = (offset.value / widthPx).coerceIn(0f, 1f) }
                        .background(colors.overlay)
                        .clickable(interactionSource = null, indication = null) { settle(false) },
                )
            }
        }
    }
}

@Composable
private fun Menu(list: ChatList, destination: Destination, onSelect: (Destination) -> Unit, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    Column(modifier.padding(vertical = Nadi2Spacing.md)) {
        LazyColumn(Modifier.weight(1f)) {
            val main = listOf(Destination.CHATS, Destination.PAGES, Destination.ROUTINES, Destination.MEETINGS, Destination.COMPUTERS)
            items(main) { item -> MenuItem(item.title, selected = item == destination) { onSelect(item) } }
            item {
                Text(
                    "Bots",
                    Modifier.padding(start = Nadi2Spacing.lg, top = Nadi2Spacing.xl, bottom = Nadi2Spacing.xs),
                    color = colors.faintForeground,
                    style = Nadi2Type.footnote.toTextStyle().copy(fontWeight = FontWeight.SemiBold),
                )
            }
            items(list.bots, key = { "bot-${it.id}" }) { bot ->
                MenuItem(bot.name, selected = false, leading = { BotAvatar(bot.color, bot.id, 22.dp) }) {
                    // Opening a bot's chat comes with the chat screen.
                    onSelect(Destination.CHATS)
                }
            }
            item { MenuItem("New bot", selected = false, muted = true) { } }
        }
        MenuItem(Destination.SETTINGS.title, selected = destination == Destination.SETTINGS) { onSelect(Destination.SETTINGS) }
    }
}

@Composable
private fun MenuItem(
    title: String,
    selected: Boolean,
    muted: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Nadi2Spacing.sm)
            .clip(RoundedCornerShape(Nadi2Radius.inset))
            .background(if (selected) colors.sidebarAccent else colors.sidebar)
            .clickable(onClick = onClick)
            .heightIn(min = Nadi2Layout.touchTarget)
            .padding(horizontal = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        leading?.invoke()
        Text(
            title,
            color = if (muted) colors.mutedForeground else colors.sidebarForeground,
            style = Nadi2Type.body.toTextStyle().copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The bar at the top of a pane: ☰ on the left, the title, and an optional action on the right. */
@Composable
internal fun TopBar(title: String, onMenu: () -> Unit, action: (@Composable () -> Unit)? = null) {
    val colors = Nadi2Theme.colors
    Box(Modifier.fillMaxWidth().height(Nadi2Layout.touchTarget + Nadi2Spacing.sm).padding(horizontal = Nadi2Spacing.xs)) {
        Box(
            Modifier.align(Alignment.CenterStart).size(Nadi2Layout.touchTarget).clip(CircleShape).clickable(onClick = onMenu),
            contentAlignment = Alignment.Center,
        ) { MenuGlyph(colors.foreground) }
        Text(
            title,
            Modifier.align(Alignment.Center),
            color = colors.foreground,
            style = Nadi2Type.headline.toTextStyle(),
        )
        if (action != null) Box(Modifier.align(Alignment.CenterEnd)) { action() }
    }
}

@Composable
private fun PlaceholderPane(title: String, openMenu: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxSize()) {
        TopBar(title, openMenu)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("$title is coming in a later version.", color = colors.mutedForeground, style = Nadi2Type.secondary.toTextStyle())
        }
    }
}

@Composable
private fun SettingsPane(signedIn: SessionState.SignedIn, openMenu: () -> Unit, signOut: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxSize()) {
        TopBar(Destination.SETTINGS.title, openMenu)
        Column(Modifier.padding(Nadi2Spacing.lg)) {
            Text("Server", color = colors.faintForeground, style = Nadi2Type.footnote.toTextStyle())
            Spacer(Modifier.height(Nadi2Spacing.xs))
            Text(signedIn.config.baseUrl, color = colors.foreground, style = Nadi2Type.secondary.toTextStyle())
            Spacer(Modifier.height(Nadi2Spacing.xl))
            Button(
                onClick = signOut,
                modifier = Modifier.fillMaxWidth().heightIn(min = Nadi2Layout.controlHeightXl),
                shape = RoundedCornerShape(Nadi2Radius.card),
                colors = ButtonDefaults.buttonColors(containerColor = colors.card, contentColor = colors.destructive),
            ) { Text("Sign out", style = Nadi2Type.cardTitle.toTextStyle()) }
        }
    }
}

@Composable
private fun EmptyPane(destination: Destination) {
    val colors = Nadi2Theme.colors
    Box(Modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
        if (destination == Destination.CHATS) {
            Text("Choose a chat", color = colors.faintForeground, style = Nadi2Type.secondary.toTextStyle())
        }
    }
}

/** Retry line shown when the list could not load. */
@Composable
internal fun RetryLine(message: String, onRetry: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxWidth().padding(Nadi2Spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = colors.destructive, style = Nadi2Type.caption.toTextStyle())
        TextButton(onClick = onRetry) { Text("Try again") }
    }
}

@Composable
internal fun Spinner() {
    Box(Modifier.fillMaxWidth().padding(Nadi2Spacing.xl), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(24.dp), color = Nadi2Theme.colors.mutedForeground, strokeWidth = 2.dp)
    }
}

internal fun avatarColor(color: String?, key: String) = botColor(color, key)
