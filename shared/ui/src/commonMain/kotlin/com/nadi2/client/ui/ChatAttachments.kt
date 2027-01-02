package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.PeerConversation
import com.nadi2.client.data.thread.PeerMessage
import com.nadi2.client.ui.audio.AudioCard
import com.nadi2.client.ui.audio.audioKindOf
import com.nadi2.client.ui.audio.playsHere
import com.nadi2.client.ui.chat.LocalPictureActions
import com.nadi2.client.ui.components.MessageSlot
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PictureMenu
import com.nadi2.client.ui.components.PictureMenuState
import com.nadi2.client.ui.components.PictureSlot
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.opensPictureMenu
import com.nadi2.client.ui.files.FileCard
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.PictureGrid
import com.nadi2.client.ui.files.ViewerImage
import com.nadi2.client.ui.files.pictureChoices
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_image_skipped
import com.nadi2.client.ui.resources.chat_attachment_file
import com.nadi2.client.ui.resources.chat_attachment_image
import com.nadi2.client.ui.resources.chat_attachment_image_typed
import com.nadi2.client.ui.resources.chat_attachment_text
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.video.LocalVideoHost
import com.nadi2.client.ui.video.VideoCard
import com.nadi2.client.ui.video.isVideo
import com.nadi2.client.ui.video.videoPlaybackAvailable
import kotlin.time.Instant
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource

/**
 * Every picture in the chat, oldest first, for the viewer: its file, its name, and who sent it
 * when, such as "You, today 09:30". Pictures still being sent have no file yet and are left out.
 */
fun viewerImages(
    messages: List<ChatMessage>,
    header: ChatHeader,
    members: Map<String, ChatMember>,
    you: String,
    captionFormat: String,
    now: Instant,
    zone: TimeZone,
    labels: ChatTimeLabels = ChatTimeLabels(),
): List<ViewerImage> = messages.flatMap { message ->
    val images = message.parts.filterIsInstance<MessagePart.Image>().filter { it.artifactId.isNotEmpty() }
    if (images.isEmpty()) return@flatMap emptyList()
    val who = when (message.role) {
        MessageRole.USER -> you
        else -> message.botId?.let { members[it]?.name }?.takeIf { it.isNotBlank() } ?: message.authorName ?: header.title
    }
    val caption = viewerCaption(who, message.createdAt, captionFormat, now, zone, labels)
    images.map { ViewerImage(it.artifactId, it.name, caption, message.id) }
}

/** Every picture two bots sent each other, oldest first, for the viewer. [nameOf] says who sent a message. */
internal fun viewerImages(conversation: PeerConversation, nameOf: (PeerMessage) -> String, captionFormat: String, now: Instant, zone: TimeZone, labels: ChatTimeLabels): List<ViewerImage> =
    conversation.messages.flatMap { message ->
        val caption = viewerCaption(nameOf(message), message.createdAt, captionFormat, now, zone, labels)
        message.parts.filterIsInstance<MessagePart.Image>().filter { it.artifactId.isNotEmpty() }.map { ViewerImage(it.artifactId, it.name, caption) }
    }

private fun viewerCaption(who: String, at: Instant?, format: String, now: Instant, zone: TimeZone, labels: ChatTimeLabels): String {
    val text = formatDateSeparator(at ?: return who, now, zone, labels)
    // "Today 09:30" reads "today 09:30" after a name.
    val time = if (text.startsWith(labels.today) || text.startsWith(labels.yesterday)) text.replaceFirstChar { it.lowercase() } else text
    return format.replace("%1\$s", who).replace("%2\$s", time)
}

/**
 * Images and files of a message, on its side: the pictures as one grid that opens the viewer, then
 * each file as a card that opens or saves it. Outside a chat (previews), or where the platform
 * cannot read files yet, they show as name tiles. [alone]: the message has no bubble, so its pictures
 * have its buttons, menu and reply arrow, or the first file the arrow.
 */
@Composable
internal fun Attachments(parts: List<MessagePart>, alignment: Alignment, alone: Boolean = false) {
    if (parts.none { it is MessagePart.Image || it is MessagePart.File }) return
    val host = LocalChatFileHost.current
    val images = parts.filterIsInstance<MessagePart.Image>()
    val atEnd = alignment == Alignment.CenterEnd
    if (host == null || LocalChatFiles.current == null) {
        if (images.isNotEmpty()) PictureSlot(atEnd, alone) {
            Column(horizontalAlignment = if (atEnd) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(6.dp)) { for (image in images) NamedPicture(image) }
        }
        for (part in parts) if (part is MessagePart.File) MessageSlot(0.8f, alignment) { FileTile(part) }
        return
    }
    if (images.isNotEmpty()) {
        PictureSlot(atEnd, alone) { PictureGrid(images, host.target, host.onOpenImage) }
        for (image in images) if (image.skipped) {
            Text(stringResource(Res.string.card_image_skipped, image.name), Modifier.fillMaxWidth(), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption, textAlign = if (alignment == Alignment.CenterEnd) TextAlign.End else TextAlign.Start)
        }
    }
    for (part in parts) {
        if (part is MessagePart.File) {
            AttachmentSlot(alignment, alone && images.isEmpty() && part === parts.first { it is MessagePart.File }) { FileOrVideoCard(part, host.target) }
        }
    }
}

/** A picture by name alone, which still has the message's menu, and Copy image where the app can read it for that. */
@Composable
internal fun NamedPicture(image: MessagePart.Image) {
    val menu = remember { PictureMenuState() }
    val actionsOf = LocalPictureActions.current
    val choices = pictureChoices(listOf(image), actionsOf?.invoke(image).orEmpty())
    Box(if (actionsOf == null) Modifier else Modifier.opensPictureMenu(menu, image.name, choices) { FileTile(image) }) {
        FileTile(image)
        PictureMenu(menu, choices)
    }
}

/** A file that opens or saves, or a video or a sound that plays where the app can play it. */
@Composable
internal fun FileOrVideoCard(file: MessagePart.File, target: ChatTarget) {
    val videos = LocalVideoHost.current
    val sound = audioKindOf(file.name, file.mimeType)?.takeIf { playsHere(it) && file.artifactId.isNotEmpty() && LocalChatFiles.current != null }
    if (videos != null && file.isVideo && videoPlaybackAvailable && file.artifactId.isNotEmpty()) {
        VideoCard(file, file.size?.let(::formatSize), target, onPlay = { videos.open(file, target) })
    } else if (sound != null) {
        AudioCard(file, sound, target)
    } else {
        FileCard(file, describe(file.mimeType, file.size, image = false, attachmentLabels()), target)
    }
}

/** A picture or a file by name alone, where it cannot be read. */
@Composable
internal fun FileTile(part: MessagePart) {
    val labels = attachmentLabels()
    when (part) {
        is MessagePart.Image -> AttachmentTile(part.name, describe(part.mimeType, null, image = true, labels), image = true)
        is MessagePart.File -> AttachmentTile(part.name, describe(part.mimeType, part.size, image = false, labels), image = false)
        else -> Unit
    }
}

/** At most 80% of the row on the message's side; the content keeps its own size limit inside. */
@Composable
private fun AttachmentSlot(alignment: Alignment, arrow: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = alignment) {
        Box(Modifier.fillMaxWidth(0.8f), contentAlignment = alignment) {
            Box {
                content()
                if (arrow) ReplyArrow()
            }
        }
    }
}

/**
 * An attachment: an icon tile, the name, and its kind and size, where the file itself cannot be shown.
 */
@Composable
fun AttachmentTile(name: String, detail: String, image: Boolean, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(
        modifier.clip(shape).background(colors.fileCard).hairline(colors.border, shape).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(colors.muted), contentAlignment = Alignment.Center) {
            Nadi2Icon(if (image) Nadi2Icons.Image else Nadi2Icons.FileText, 18.dp, colors.mutedForeground)
        }
        Column(Modifier.widthIn(max = 240.dp)) {
            Text(name, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
        }
        Spacer(Modifier.width(2.dp))
    }
}

/**
 * The words [describe] uses, in the app's language. [typedImage] holds `%1$s` where the image
 * type goes, such as "%1$s image". The defaults are English; screens take [attachmentLabels].
 */
data class AttachmentLabels(
    val image: String = "Image",
    val typedImage: String = "%1\$s image",
    val file: String = "File",
    val text: String = "Text",
)

/** [AttachmentLabels] from the string resources, in the app's language. */
@Composable
fun attachmentLabels(): AttachmentLabels {
    val image = stringResource(Res.string.chat_attachment_image)
    // Without arguments the resource comes back unformatted, with its %1$s for describe to fill.
    val typedImage = stringResource(Res.string.chat_attachment_image_typed)
    val file = stringResource(Res.string.chat_attachment_file)
    val text = stringResource(Res.string.chat_attachment_text)
    return remember(image, typedImage, file, text) { AttachmentLabels(image, typedImage, file, text) }
}

/** "PNG image", "PDF, 20 KB": the kind from the MIME type, and the size when known. */
fun describe(mimeType: String, size: Long?, image: Boolean, labels: AttachmentLabels = AttachmentLabels()): String {
    val subtype = mimeType.substringAfter('/', "").substringBefore(';').substringAfterLast('.').substringAfterLast('+')
    val kind = when {
        image -> if (subtype.isBlank()) labels.image else labels.typedImage.replace("%1\$s", subtype.uppercase())
        subtype.isBlank() -> labels.file
        subtype == "plain" -> labels.text
        else -> subtype.uppercase()
    }
    return if (size == null) kind else "$kind, ${formatSize(size)}"
}

/** Bytes as people read them: `820 B`, `20 KB`, `1.4 MB`. */
fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${(bytes + 512) / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> "${tenths(bytes, 1024 * 1024)} MB"
    else -> "${tenths(bytes, 1024 * 1024 * 1024)} GB"
}

/** How many times [unit] goes into [bytes], with one decimal when it is not whole. */
private fun tenths(bytes: Long, unit: Long): String {
    val tenths = (bytes * 10 + unit / 2) / unit
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}
