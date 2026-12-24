package com.nadi2.client.ui.attach

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.nadi2.client.data.thread.AttachmentFile

/** Attaching files is not built for this platform yet, so the composer offers no attach button. */
@Composable
actual fun rememberAttachmentPicker(onPicked: (List<AttachmentFile>) -> Unit): AttachmentPicker = remember {
    object : AttachmentPicker {
        override val sources = emptyList<AttachSource>()

        override fun pick(source: AttachSource, room: Int) = Unit
    }
}

actual fun Modifier.attachmentDropTarget(onHover: (Boolean) -> Unit, onDrop: (List<AttachmentFile>) -> Unit): Modifier = this

actual suspend fun clipboardAttachments(): List<AttachmentFile>? = null

actual fun clipboardHoldsAttachments(): Boolean = false

@Composable
actual fun PasteMenuAttaches(onFiles: (List<AttachmentFile>) -> Unit, content: @Composable () -> Unit) = content()
