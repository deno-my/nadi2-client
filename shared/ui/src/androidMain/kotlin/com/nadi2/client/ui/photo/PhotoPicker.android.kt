package com.nadi2.client.ui.photo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** Picking a bot photo is not built for this platform yet, so the forms offer no photo. */
@Composable
actual fun rememberPhotoPicker(title: String, onPicked: (ByteArray) -> Unit, onNothing: () -> Unit): PhotoPicker = remember {
    object : PhotoPicker {
        override val sources = emptyList<PhotoSource>()

        override fun pick(source: PhotoSource) = Unit
    }
}

actual fun Modifier.photoDropTarget(onDrop: (ByteArray) -> Unit): Modifier = this
