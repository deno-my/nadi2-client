package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.menu_chats
import com.nadi2.client.ui.resources.menu_find
import com.nadi2.client.ui.resources.menu_new_chat
import com.nadi2.client.ui.resources.menu_model_picker
import com.nadi2.client.ui.resources.menu_next_thinking
import com.nadi2.client.ui.resources.menu_settings
import com.nadi2.client.ui.resources.menu_toggle_sidebar
import com.nadi2.client.ui.resources.menu_view
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.jetbrains.compose.resources.stringResource

/** Something the platform shell asks the app to do: a menu command, its keyboard shortcut, or a clicked notification. */
sealed interface AppCommand {
    /** Start a new chat: in this version, with a new bot (the New bot form). */
    data object NewChat : AppCommand

    /** Put the cursor in the chat list's search field, opening the sidebar first if it is collapsed. */
    data object Search : AppCommand

    /** Collapse the Mac sidebar to icons, or expand it. */
    data object ToggleSidebar : AppCommand

    data object Settings : AppCommand

    /** Open or close the model picker of the open chat. */
    data object ModelPicker : AppCommand

    /** Step the open chat's bot to its next thinking level. */
    data object NextThinking : AppCommand

    /** Open a chat, such as the one a notification was about. */
    data class OpenChat(val botId: String, val groupId: String?) : AppCommand
}

/** Carries [AppCommand]s from the platform shell to the signed-in home. Commands sent while no one listens are dropped. */
class AppCommands {
    private val flow = MutableSharedFlow<AppCommand>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val commands: SharedFlow<AppCommand> = flow.asSharedFlow()

    fun send(command: AppCommand) {
        flow.tryEmit(command)
    }
}

/** The Mac menu's words in the app's language, for a menu bar the desktop shell draws. */
@Immutable
data class AppMenuLabels(
    val chats: String,
    val newChat: String,
    val find: String,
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
    find = stringResource(Res.string.menu_find),
    view = stringResource(Res.string.menu_view),
    toggleSidebar = stringResource(Res.string.menu_toggle_sidebar),
    settings = stringResource(Res.string.menu_settings),
    modelPicker = stringResource(Res.string.menu_model_picker),
    nextThinking = stringResource(Res.string.menu_next_thinking),
)
