package com.nadi2.client.ui.attach

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.nadi2.client.data.thread.AttachmentFile

/** Where files for a message can come from. Each platform offers the ones it has. */
enum class AttachSource { FILES, PHOTOS, CAMERA }

/** Opens the platform's ways to pick files for a message. */
@Stable
interface AttachmentPicker {
    /** What this device offers, in menu order; empty where attaching is not built yet. */
    val sources: List<AttachSource>

    /** Opens [source]. [room] is how many more files the message can take; pickers that choose several stop there. */
    fun pick(source: AttachSource, room: Int)
}

/**
 * The platform's picker. [onPicked] gets the files, ready to upload: pictures already made
 * smaller where they were large, each read from disk as it uploads. Cancelling does not call it.
 */
@Composable
expect fun rememberAttachmentPicker(onPicked: (List<AttachmentFile>) -> Unit): AttachmentPicker

/**
 * Accepts files and pictures dropped onto this element, where the platform has drag and drop
 * (the Mac). [onHover] says whether a drag is over it, for the drop target to show.
 */
expect fun Modifier.attachmentDropTarget(onHover: (Boolean) -> Unit, onDrop: (List<AttachmentFile>) -> Unit): Modifier

/**
 * The files or pictures on the clipboard, for Paste in the message box; null when it holds
 * neither, so the paste goes to the text as usual.
 */
expect suspend fun clipboardAttachments(): List<AttachmentFile>?

/** Whether Paste would attach (files, or a picture with no text), checked at once so the key can be kept from the text field. */
expect fun clipboardHoldsAttachments(): Boolean

/**
 * Lets Paste in the own menu of a text field in [content] attach copied pictures and files: the
 * menu of a long press on an iPhone, of a right click on a computer. Copied text pastes as usual.
 * The Paste key is the caller's, see [clipboardHoldsAttachments].
 */
@Composable
expect fun PasteMenuAttaches(onFiles: (List<AttachmentFile>) -> Unit, content: @Composable () -> Unit)
