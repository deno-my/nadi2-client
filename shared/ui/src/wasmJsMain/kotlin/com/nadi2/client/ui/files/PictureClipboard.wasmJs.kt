@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.nadi2.client.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Null in a browser without it, and on a page that did not come over HTTPS, where browsers have no clipboard. */
@Composable
internal actual fun rememberPlatformPictureClipboard(): PictureClipboard? {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        if (!takesPictures()) return@remember null
        object : PictureClipboard {
            override fun copy(read: suspend () -> CopiedPicture?, done: (Boolean) -> Unit) {
                val copy = startCopy(done)
                scope.launch {
                    var picture: CopiedPicture? = null
                    try {
                        picture = read()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Told below, as a picture that could not be read.
                    } finally {
                        finishCopy(copy, picture?.let { Base64.encode(it.bytes) }, picture?.type ?: "image/png")
                    }
                }
            }
        }
    }
}

private fun takesPictures(): Boolean = js("typeof ClipboardItem !== 'undefined' && !!(navigator.clipboard && navigator.clipboard.write)")

/**
 * Asks the browser to copy a picture that is still to come, while the press still counts. Browsers take
 * PNG alone, so any other kind is drawn as one. The answer goes to [finishCopy].
 */
private fun startCopy(done: (Boolean) -> Unit): JsAny = js(
    """{
        let give;
        const png = new Promise((resolve, reject) => {
            give = async (text, type) => {
                try {
                    if (text === null) throw new Error('not read');
                    const raw = atob(text);
                    const bytes = new Uint8Array(raw.length);
                    for (let i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i);
                    const blob = new Blob([bytes], { type: type });
                    if (type === 'image/png') return resolve(blob);
                    const image = await createImageBitmap(blob);
                    const canvas = document.createElement('canvas');
                    canvas.width = image.width;
                    canvas.height = image.height;
                    canvas.getContext('2d').drawImage(image, 0, 0);
                    canvas.toBlob((drawn) => drawn ? resolve(drawn) : reject(new Error('not drawn')), 'image/png');
                } catch (e) {
                    reject(e);
                }
            };
        });
        png.catch(() => {});
        try {
            navigator.clipboard.write([new ClipboardItem({ 'image/png': png })]).then(() => done(true), () => done(false));
        } catch (e) {
            done(false);
        }
        return give;
    }""",
)

private fun finishCopy(copy: JsAny, bytes: String?, type: String): Unit = js("copy(bytes, type)")
