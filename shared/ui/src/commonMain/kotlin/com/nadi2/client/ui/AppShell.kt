package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.concurrent.Volatile

/** How a bot looks, for the shell to draw it outside the window (see `BotAvatar`). */
@Immutable
data class BotFace(val id: String, val color: String?, val logo: Boolean, /** Its photo, where it has one that could be read. */ val photo: ImageBitmap? = null)

/** What the signed-in home tells the platform shell, for what the shell shows outside the window. Empty while nobody is signed in. */
class AppShell {
    /** Reads how a bot of the chat list looks; null for one that is not in it. */
    @Volatile
    var faceOf: suspend (botId: String) -> BotFace? = NoFace
        internal set

    /** Whether a reply is being written in the open chat, which a restart would cut off. */
    @Volatile
    var busy: Boolean = false
        internal set

    internal fun clear() {
        faceOf = NoFace
        busy = false
    }

    private companion object {
        val NoFace: suspend (String) -> BotFace? = { null }
    }
}

/** The shell the home reports to. */
val LocalAppShell = staticCompositionLocalOf { AppShell() }
