package com.nadi2.client.ui.appcards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.appcards.AppCardActions
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.LocalAppLanguage
import com.nadi2.client.ui.LocalChatLinks
import com.nadi2.client.ui.apps.AppLogo
import com.nadi2.client.ui.apps.LocalAppCards
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.cards.LocalChatCards
import com.nadi2.client.ui.cards.LocalRichCardHost
import com.nadi2.client.ui.cards.UseWebRow
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.WorkingSpinner
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.LocalPageWeb
import com.nadi2.client.ui.pages.PageWeb
import com.nadi2.client.ui.pages.pageWebAvailable
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_app_closed
import com.nadi2.client.ui.resources.card_app_failed
import com.nadi2.client.ui.resources.card_app_hide
import com.nadi2.client.ui.resources.card_app_loading
import com.nadi2.client.ui.resources.card_app_open
import com.nadi2.client.ui.resources.card_app_show
import com.nadi2.client.ui.resources.card_app_try_again
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * Which connected apps' cards the person opened in a chat. Kept outside the list, so scrolling away
 * does not close them. A chat that opens again has them all closed.
 */
@Stable
class OpenAppCards {
    private val open = mutableStateMapOf<Pair<String, Int>, Unit>()

    /** [place] counts the cards of message [messageId], which can all show the same document. */
    fun isOpen(messageId: String, place: Int): Boolean = messageId to place in open

    fun toggle(messageId: String, place: Int) {
        val card = messageId to place
        if (open.remove(card) == null) open[card] = Unit
    }
}

/** The open chat's [OpenAppCards]; null where cards stay closed, such as in what two bots say to each other and in the panel over other apps. */
val LocalOpenAppCards = staticCompositionLocalOf<OpenAppCards?> { null }

/** The app's own drawing in an open card. */
internal const val APP_CARD_CONTENT_TAG = "app-card-content"

/** A card that has not begun by then does not work. */
private const val START_MS = 15_000L

/** The longest document an app may give its card, as the server keeps it. */
private const val MAX_DOCUMENT_BYTES = 2_000_000

/**
 * A connected app's own card: one closed row with the app and what it did, which opens to what the
 * app draws. Nothing of the app is read or run before the person opens it, and closing it ends it.
 */
@Composable
internal fun AppCard(card: MessagePart.AppCard, messageId: String, place: Int, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val shows = pageWebAvailable || LocalPageWeb.current != null
    val cards = LocalOpenAppCards.current?.takeIf { shows }
    val open = cards?.isOpen(messageId, place) == true
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(
            Modifier
                .widthIn(max = if (Nadi2Theme.isDesktop) 520.dp else Dp.Unspecified)
                .fillMaxWidth()
                .clip(shape)
                .background(colors.dialog)
                .hairline(colors.cardOutline, shape),
        ) {
            AppCardLine(card, open, onToggle = cards?.let { { it.toggle(messageId, place) } })
            if (open) {
                Box(
                    Modifier.fillMaxWidth().padding(start = Nadi2Spacing.md, end = Nadi2Spacing.md, bottom = Nadi2Spacing.md)
                        .clip(RoundedCornerShape(Nadi2Radius.inset)).background(colors.muted)
                        // The web view is square, and stays clear of the round corners.
                        .padding(Nadi2Radius.inset),
                ) {
                    var tries by remember { mutableIntStateOf(0) }
                    key(card.artifactId, tries) { AppCardContent(card, messageId, onAgain = { tries++ }) }
                }
            }
        }
        if (!shows) UseWebRow()
    }
}

/** The row of [card]. Without [onToggle] it opens nothing. */
@Composable
private fun AppCardLine(card: MessagePart.AppCard, open: Boolean, onToggle: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type.secondary
    val known = cardApp(card)
    val app = card.app.ifEmpty { known?.name.orEmpty() }
    val state = stringResource(if (open) Res.string.card_app_open else Res.string.card_app_closed)
    val label = stringResource(if (open) Res.string.card_app_hide else Res.string.card_app_show)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    // Reached with the keyboard, and not by the press itself.
    var ringed by remember { mutableStateOf(false) }
    LaunchedEffect(focused) { ringed = focused && !pressed }
    val button = if (onToggle == null) Modifier else Modifier
        .then(if (hovered || pressed) Modifier.background(colors.accent) else Modifier)
        .then(if (ringed) Modifier.border(2.dp, colors.ring, RoundedCornerShape(Nadi2Radius.card)) else Modifier)
        .clickable(interaction, indication = null, onClickLabel = label, role = Role.Button, onClick = onToggle)
        .semantics {
            stateDescription = state
            if (open) collapse { onToggle(); true } else expand { onToggle(); true }
        }
    Row(
        Modifier.fillMaxWidth().then(button).semantics(mergeDescendants = true) {}.heightIn(min = 44.dp).padding(horizontal = Nadi2Spacing.md, vertical = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AppLogo(app.ifEmpty { card.action }, known?.logo, 24.dp, appId = known?.id, mark = true)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            if (app.isNotEmpty()) {
                Text(app, Modifier.widthIn(max = 200.dp), color = colors.foreground, style = type.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                card.action, Modifier.weight(1f), color = if (app.isEmpty()) colors.foreground else colors.mutedForeground, style = type, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onToggle != null) Nadi2Icon(if (open) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, 16.dp, colors.mutedForeground)
    }
}

private class KnownApp(val id: String, val name: String, val logo: String?)

/** The app in App Connect that [card] is of, for its logo; null when it is not known there. */
@Composable
private fun cardApp(card: MessagePart.AppCard): KnownApp? {
    val apps = LocalAppCards.current ?: return null
    val model = apps.modelOf(LocalChatBot.current)
    LaunchedEffect(model) { model.readOnce() }
    val state by model.state.collectAsState()
    return remember(state, card.serverId, card.app) { state.appOf(card) }
}

private fun AppsState.appOf(card: MessagePart.AppCard): KnownApp? {
    // An older card names only its account. The longest name wins, as "Datadog (EU)" is an app of its own.
    val found = app(accounts.firstOrNull { it.id == card.serverId }?.appId)
        ?: catalog?.apps.orEmpty().filter { card.app == it.name || card.app.startsWith("${it.name} (") }.maxByOrNull { it.name.length }
    return found?.let { KnownApp(it.id, it.name, it.logo) }
}

private enum class CardState { READING, STARTING, RUNNING, FAILED }

/** What the app draws, or how getting there went. */
@Composable
private fun AppCardContent(card: MessagePart.AppCard, messageId: String, onAgain: () -> Unit) {
    val colors = Nadi2Theme.colors
    val files = LocalChatFiles.current
    val target = LocalChatFileHost.current?.target
    var state by remember { mutableStateOf(CardState.READING) }
    var html by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(files, target) {
        if (html != null) return@LaunchedEffect
        val bytes = files?.bytes(card.artifactId, target)?.takeIf { it.size in 1..MAX_DOCUMENT_BYTES }
        html = bytes?.decodeToString()
        state = if (bytes == null) CardState.FAILED else CardState.STARTING
    }
    LaunchedEffect(state) {
        if (state != CardState.STARTING) return@LaunchedEffect
        delay(START_MS)
        state = CardState.FAILED
    }
    val document = html
    val loading = stringResource(Res.string.card_app_loading)
    val busy = if (state == CardState.READING || state == CardState.STARTING) Modifier.semantics { contentDescription = loading } else Modifier
    when {
        state == CardState.FAILED -> Column(
            Modifier.fillMaxWidth().padding(vertical = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Text(stringResource(Res.string.card_app_failed), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            Nadi2Button(stringResource(Res.string.card_app_try_again), onAgain, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.RefreshCw)
        }
        document == null -> Box(Modifier.fillMaxWidth().height(RunningCard.FIRST_HEIGHT.dp).then(busy), contentAlignment = Alignment.Center) {
            WorkingSpinner(18.dp, colors.mutedForeground, 2.dp)
        }
        else -> RunningAppCard(card, messageId, document, busy, onStarted = { state = CardState.RUNNING }, onEnded = { state = CardState.FAILED })
    }
}

@Composable
private fun RunningAppCard(card: MessagePart.AppCard, messageId: String, html: String, modifier: Modifier, onStarted: () -> Unit, onEnded: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val scope = rememberCoroutineScope()
    val browser by rememberUpdatedState(LocalUriHandler.current)
    val offer by rememberUpdatedState(LocalRichCardHost.current.onOfferWords)
    val server = LocalChatLinks.current?.server
    val callTool = LocalChatCards.current?.toolOf(messageId, card)
    val ground = AppCardGround(colors.muted, colors.mutedForeground, colors.isDark)
    val context = appCardContext(colors.isDark, LocalAppLanguage.current, desktop)
    val title = listOf(card.app, card.action).filter { it.isNotEmpty() }.joinToString(", ")
    val running = remember {
        RunningCard(
            card, html, title, ground, context, listOfNotNull(server?.let(::serverHost)), scope,
            AppCardActions(
                openLink = { browser.openUri(it) },
                offerWords = if (offer == null) null else ({ words -> offer?.invoke(words) }),
                callTool = callTool,
            ),
            onStarted, onEnded,
        )
    }
    LaunchedEffect(ground) { running.paint(ground) }
    LaunchedEffect(context) { running.host.updateContext(context) }
    LaunchedEffect(card.result) { running.host.updateResult(card.result) }
    val shown = modifier.testTag(APP_CARD_CONTENT_TAG).fillMaxWidth().height(running.height.dp)
    Box(shown) {
        val web = LocalPageWeb.current
        if (web != null) web(running.document, Modifier.fillMaxSize(), running.shell) {} else PageWeb(running.document, Modifier.fillMaxSize(), bridge = running.shell, inChat = true)
    }
}
