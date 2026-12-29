@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIPasteboard

@Composable
internal actual fun rememberPlatformPictureClipboard(): PictureClipboard? {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        object : PictureClipboard {
            override fun copy(read: suspend () -> CopiedPicture?, done: (Boolean) -> Unit) {
                scope.launch {
                    val kinds = withContext(Dispatchers.Default) { read()?.let(::pasteboardKinds) }.orEmpty()
                    done(kinds.isNotEmpty() && UIPasteboard.generalPasteboard.takes(kinds))
                }
            }
        }
    }
}

/**
 * The types to offer for [picture]: the file's own bytes, so an animation still moves and a photo is as
 * large as it was sent, and a PNG where not every app reads the file's own type. None when it is no picture.
 */
internal fun pasteboardKinds(picture: CopiedPicture): Map<String, ByteArray> {
    val own = APPLE_PICTURE_TYPES[picture.type]
    if (own != null && (picture.type == "image/png" || picture.type == "image/jpeg")) return mapOf(own to picture.bytes)
    val png = runCatching { Image.makeFromEncoded(picture.bytes).encodeToData(EncodedImageFormat.PNG)?.bytes }.getOrNull()
    return buildMap {
        if (own != null) put(own, picture.bytes)
        if (png != null) put("public.png", png)
    }
}

/** Puts [kinds] here as one thing with several types. False when the system did not take it. */
internal fun UIPasteboard.takes(kinds: Map<String, ByteArray>): Boolean {
    val before = changeCount
    setItems(listOf(kinds.mapValues { it.value.toNSData() }))
    return changeCount != before
}

private fun ByteArray.toNSData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }
