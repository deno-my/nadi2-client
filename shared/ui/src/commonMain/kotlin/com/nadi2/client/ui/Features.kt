package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.chat.PictureFeature
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.computers.BotComputers
import com.nadi2.client.ui.computers.ComputerFeature
import com.nadi2.client.ui.meetings.LocalMeetings
import com.nadi2.client.ui.meetings.MeetingFeature
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.pages.ReplyPageFeature
import com.nadi2.client.ui.theme.Nadi2Theme

/**
 * What fills the places the home keeps open for features that live in files of their own. A place
 * nothing fills is not drawn.
 */
@Immutable
class Features(
    val chat: List<ChatFeature> = emptyList(),
    /** Under the pinned chats in the chat list, in this order. */
    val list: List<ListFeature> = emptyList(),
    /** Sections of Settings; those of [ServedSettingsPages] show only once they are here. */
    val settings: Map<SettingsPage, SettingsArea> = emptyMap(),
)

/** What a feature adds to an open chat. A chat that is only read has none of it. */
@Stable
interface ChatFeature {
    /** In the menu of a message the server has, over Delete. */
    @Composable
    fun messageActions(chat: ChatPlace, message: ChatMessage): List<PlaceAction> = emptyList()

    /** In the menu of a picture in such a message, or, [inViewer], among the buttons over it when it is open. */
    @Composable
    fun pictureActions(chat: ChatPlace, message: ChatMessage, picture: MessagePart.Image, inViewer: Boolean): List<PlaceAction> = emptyList()

    /** In the menu of the message box's plus button, under the files. */
    @Composable
    fun composerActions(chat: ChatPlace): List<PlaceAction> = emptyList()

    /** What stands on the message box, such as a call going on; null while there is nothing. */
    @Composable
    fun onComposer(chat: ChatPlace): (@Composable () -> Unit)? = null

    /** Buttons beside the chat's name. */
    @Composable
    fun chatActions(row: ChatRow): List<PlaceAction> = emptyList()
}

/** A foldable part of the chat list, such as the pinned pages, which draws its own heading. */
@Immutable
class ListFeature(
    val key: String,
    /** Told the space whose chats show; null while all of them do. */
    val content: @Composable (spaceId: String?) -> Unit,
)

/** The open chat a [ChatFeature] is asked about. */
@Immutable
class ChatPlace(val row: ChatRow, val store: ThreadStore, val features: List<ChatFeature>)

/** One choice in a menu, or a button. */
@Immutable
class PlaceAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    /** As a button: what it opens is open. */
    val selected: Boolean = false,
    val onClick: () -> Unit,
)

/** The open chat, for what draws it; null where no feature has a part in it. */
internal val LocalChatPlace = staticCompositionLocalOf<ChatPlace?> { null }

/** What tests and pictures put in the places. */
val LocalFeatures = staticCompositionLocalOf { Features() }

/** The features of this session: each adds itself here, where [routes] has what it needs. */
@Composable
internal fun rememberFeatures(session: SessionManager, routes: Set<ServerRoute>, computers: BotComputers? = null, /** The space that shows, for a chat that does not name its own. */ spaceId: String? = null): Features {
    val given = LocalFeatures.current
    val scope = rememberCoroutineScope()
    val pages = LocalPageHost.current
    val meetings = LocalMeetings.current
    val latestSpace by rememberUpdatedState(spaceId)
    return remember(session, routes, given, computers, pages, meetings) {
        val transportIn = { spaceId: String? -> session.appTransport { spaceId } }
        val pictures = PictureFeature(transportIn, routes, scope).takeIf { ServerRoute.SKIP_IMAGE in routes || ServerRoute.MARK_UP_IMAGE in routes }
        val replyPages = pages?.takeIf { ServerRoute.REPLY_PAGE in routes && ServerRoute.READ_PAGE in routes }?.let(::ReplyPageFeature)
        val screens = computers?.takeIf { it.servedBy(routes) }?.let(::ComputerFeature)
        val recorder = meetings?.takeIf { ServerRoute.TRANSCRIBE in routes && ServerRoute.SEND_TRANSCRIPT in routes }?.let { MeetingFeature(it) { row -> row.spaceId ?: latestSpace } }
        Features(given.chat + listOfNotNull(pictures, replyPages, screens, recorder), given.list, given.settings)
    }
}

/** The buttons features put beside the name of [row]'s chat. */
@Composable
internal fun ChatFeatureButtons(features: List<ChatFeature>, row: ChatRow) {
    val desktop = Nadi2Theme.isDesktop
    val tint = if (desktop) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.foreground
    for (feature in features) for (action in feature.chatActions(row)) {
        val lit = if (action.selected) Modifier.clip(RoundedCornerShape(8.dp)).background(Nadi2Theme.colors.railAccent).semantics { selected = true } else Modifier
        Nadi2IconButton(action.icon, action.label, action.onClick, lit, tint = if (action.selected) Nadi2Theme.colors.foreground else tint, square = desktop)
    }
}
