package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.nadi2.client.data.links.AppLink
import com.nadi2.client.data.notify.PushNews
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.menu_chats
import com.nadi2.client.ui.resources.menu_find_in_chat
import com.nadi2.client.ui.resources.menu_search_chats
import com.nadi2.client.ui.resources.menu_new_chat
import com.nadi2.client.ui.resources.menu_new_from_template
import com.nadi2.client.ui.resources.menu_model_picker
import com.nadi2.client.ui.resources.menu_next_thinking
import com.nadi2.client.ui.resources.menu_settings
import com.nadi2.client.ui.resources.menu_toggle_sidebar
import com.nadi2.client.ui.resources.menu_view
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onSubscription
import org.jetbrains.compose.resources.stringResource

/** Something the platform shell asks the app to do: a menu command, its keyboard shortcut, or a clicked notification. */
sealed interface AppCommand {
    /** Open what the chat list's plus button opens: its menu, or the New bot form where there is no more to make. */
    data object New : AppCommand

    /** Open the bot templates. */
    data object NewFromTemplate : AppCommand

    /** Put the cursor in the chat list's search field, opening the sidebar first if it is collapsed. */
    data object Search : AppCommand

    /** Open the find bar of the open chat; with no chat open, the same as [Search]. */
    data object FindInChat : AppCommand

    /** Collapse the Mac sidebar to icons, or expand it. */
    data object ToggleSidebar : AppCommand

    data object Settings : AppCommand

    /** Open the App Connect page. */
    data object ConnectApps : AppCommand

    /** Go back, or forward again, through the places shown. */
    data object Back : AppCommand
    data object Forward : AppCommand

    /** Open the chat of the next or the previous bot of the list, round from either end. */
    data object NextBot : AppCommand
    data object PreviousBot : AppCommand

    /** Open the chat of the bot at this place in the list, from 0 (Command-1 to Command-9). In the command menu, the bot at this place there. */
    data class OpenBot(val index: Int) : AppCommand

    /** Open or close the command menu. */
    data object CommandMenu : AppCommand

    /** Open or close the list of keyboard shortcuts. */
    data object Shortcuts : AppCommand

    /** Open or close the open bot's profile. */
    data object ChatDetails : AppCommand

    /** Put the cursor in the open chat's message field. [typed] is what was typed outside any field, which goes in it. */
    data class FocusMessage(val typed: String = "") : AppCommand

    /** Quote the text selected in the open chat. */
    data object QuoteSelection : AppCommand

    /** Start typing by voice in the open chat. */
    data object Dictate : AppCommand

    /** Open or close the model picker of the open chat. */
    data object ModelPicker : AppCommand

    /** Step the open chat's bot to its next thinking level. */
    data object NextThinking : AppCommand

    /**
     * Open a chat, such as the one a notification was about: a group's with [groupId], otherwise the
     * bot's. [spaceId] is where it is, which may be another organization, and [messageId] what to show in it.
     */
    data class OpenChat(val botId: String?, val groupId: String? = null, val spaceId: String? = null, val messageId: String? = null) : AppCommand

    /** Open what a `nadi2://` link names. Whoever wrote the link is unknown, so it only ever opens a screen. */
    data class OpenLink(val link: AppLink) : AppCommand
}

/** Opens the chat a notification was about. */
fun PushNews.toCommand(): AppCommand.OpenChat = AppCommand.OpenChat(alert.botId, alert.groupId, alert.spaceId, messageId)

/**
 * Carries [AppCommand]s from the platform shell to the signed-in home. Commands sent while no one
 * listens are dropped, but for the last [AppCommand.OpenChat] or [AppCommand.OpenLink]: a notification
 * tapped on the lock screen, or a link, starts the app, and its chat opens once the home is there. With nobody signed in nothing
 * waits, so what one person tapped never opens for the next.
 */
class AppCommands {
    private val flow = MutableSharedFlow<AppCommand>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private var waiting: AppCommand? = null

    /** Whether someone is signed in, or may turn out to be as the app starts. */
    internal var signedIn = true
        set(value) {
            field = value
            if (!value) waiting = null
        }

    val commands: Flow<AppCommand> = flow.onSubscription {
        waiting?.let { emit(it) }
        waiting = null
    }

    fun send(command: AppCommand) {
        if (signedIn && flow.subscriptionCount.value == 0) waiting = command.takeIf { it is AppCommand.OpenChat || it is AppCommand.OpenLink } ?: waiting
        flow.tryEmit(command)
    }

    /** A link the system hands the app, read here; false for one that opens nothing. */
    fun openLink(raw: String): Boolean = AppLink.of(raw)?.let { send(AppCommand.OpenLink(it)) } != null
}

/** The Mac menu's words in the app's language, for a menu bar the desktop shell draws. */
@Immutable
data class AppMenuLabels(
    val chats: String,
    val newChat: String,
    val newFromTemplate: String,
    val findInChat: String,
    val searchChats: String,
    val view: String,
    val toggleSidebar: String,
    val settings: String,
    val modelPicker: String,
    val nextThinking: String,
)

@Composable
fun appMenuLabels(): AppMenuLabels = AppMenuLabels(
    chats = stringResource(Res.string.menu_chats),
    newChat = stringResource(Res.string.menu_new_chat),
    newFromTemplate = stringResource(Res.string.menu_new_from_template),
    findInChat = stringResource(Res.string.menu_find_in_chat),
    searchChats = stringResource(Res.string.menu_search_chats),
    view = stringResource(Res.string.menu_view),
    toggleSidebar = stringResource(Res.string.menu_toggle_sidebar),
    settings = stringResource(Res.string.menu_settings),
    modelPicker = stringResource(Res.string.menu_model_picker),
    nextThinking = stringResource(Res.string.menu_next_thinking),
)
