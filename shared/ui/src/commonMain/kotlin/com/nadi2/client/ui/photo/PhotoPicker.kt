package com.nadi2.client.ui.photo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier

/** Where a bot photo can come from. Each platform offers the ones it has. */
enum class PhotoSource { LIBRARY, CAMERA, FILE, PASTE }

/** Opens the platform's ways to pick a picture. */
@Stable
interface PhotoPicker {
    /** What this device offers, in menu order; empty where picking is not built yet. */
    val sources: List<PhotoSource>

    fun pick(source: PhotoSource)
}

/**
 * The platform's picker. [onPicked] gets the picture's bytes (any format the platform can decode);
 * [onNothing] runs when a source had no picture, such as a paste with no image on the clipboard.
 * Cancelling calls neither. [title] names the file chooser window where there is one.
 */
@Composable
expect fun rememberPhotoPicker(title: String, onPicked: (ByteArray) -> Unit, onNothing: () -> Unit): PhotoPicker

/** Accepts a picture dropped onto this element, where the platform has drag and drop (the Mac). */
expect fun Modifier.photoDropTarget(onDrop: (ByteArray) -> Unit): Modifier
