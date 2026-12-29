package com.nadi2.client.ui.files

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberPlatformPictureClipboard(): PictureClipboard? {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    return remember(context, scope) { AndroidPictureClipboard(context, scope) }
}

/**
 * Android's clipboard holds an address of the picture and not the picture, so the last one copied stays
 * in the app's cache folder. The app shell's FileProvider gives it to the app that pastes, and to no other.
 */
private class AndroidPictureClipboard(private val context: Context, private val scope: CoroutineScope) : PictureClipboard {
    private val folder = File(context.cacheDir, "copied")

    override fun copy(read: suspend () -> CopiedPicture?, done: (Boolean) -> Unit) {
        scope.launch {
            done(
                try {
                    val file = withContext(Dispatchers.IO) { read()?.let(::keep) }
                    if (file == null) false
                    else {
                        val address = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newUri(context.contentResolver, file.name, address))
                        true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                },
            )
        }
    }

    /** Apps go by the type its ending says. A folder of its own gives each copy an address no app has seen. */
    private fun keep(picture: CopiedPicture): File {
        folder.deleteRecursively()
        val own = File(folder, System.nanoTime().toString()).apply { mkdirs() }
        val name = picture.type?.let { openFileName(safeFileName(picture.name, "picture").substringBeforeLast('.'), it) } ?: safeFileName(picture.name, "picture")
        return File(own, name).apply { writeBytes(picture.bytes) }
    }

    override fun forget() {
        folder.deleteRecursively()
    }
}
