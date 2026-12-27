package com.nadi2.client.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.FileSource
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.picture_copy_failed
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

/** A picture to copy: the whole file as it was sent, and its [name]. */
class CopiedPicture(val name: String, val bytes: ByteArray) {
    /** What the bytes say it is; null for a kind the app does not know. */
    val type: String? get() = typeOfBytes(bytes)?.takeIf { it.startsWith("image/") }
}

/** The system's clipboard, for pictures. */
@Stable
interface PictureClipboard {
    /**
     * Copies the picture [read] answers, so another app can paste it. Call it straight from the press: a
     * browser lets a page copy only then, and waits for [read] itself. [done] hears on the UI thread
     * whether it was copied, also when [read] answers null.
     */
    fun copy(read: suspend () -> CopiedPicture?, done: (Boolean) -> Unit)

    /** Deletes what the app keeps of the last copy for other apps to read, as signing out does. */
    fun forget() = Unit
}

/** The platform's [PictureClipboard]; null where it takes no pictures. */
@Composable
internal expect fun rememberPlatformPictureClipboard(): PictureClipboard?

/** Where [rememberPictureClipboard] gets it; tests provide another, or none. */
internal val LocalPictureClipboard = staticCompositionLocalOf<@Composable () -> PictureClipboard?> { { rememberPlatformPictureClipboard() } }

@Composable
internal fun rememberPictureClipboard(): PictureClipboard? = LocalPictureClipboard.current()

/** Reads a picture's file from the server, where the app has no [ChatFiles] to keep it in (Android and the web). */
internal class PictureReader(val read: suspend (artifactId: String, source: FileSource?) -> Nadi2Result<ByteArray>)

internal val LocalPictureReader = staticCompositionLocalOf<PictureReader?> { null }

/** Copies the picture with an id and a name from the chat or Space it is in, and says how it went to [onNotice]. Null where that cannot be done. */
@Composable
internal fun rememberPictureCopier(onNotice: (String) -> Unit): ((id: String, name: String, source: FileSource?) -> Unit)? {
    val files = LocalChatFiles.current
    val reader = LocalPictureReader.current
    val clipboard = rememberPictureClipboard()
    val scope = rememberCoroutineScope()
    val notice by rememberUpdatedState(onNotice)
    return remember(files, reader, clipboard, scope) {
        if (clipboard == null || (files == null && reader == null)) return@remember null
        { id, name, source ->
            clipboard.copy(
                read = {
                    val bytes = if (files != null) files.bytes(id, source) else (reader?.read(id, source) as? Nadi2Result.Success)?.value
                    bytes?.takeIf { it.isNotEmpty() }?.let { CopiedPicture(name, it) }
                },
            ) { copied -> scope.launch { notice(getString(if (copied) Res.string.chat_copied else Res.string.picture_copy_failed)) } }
        }
    }
}
