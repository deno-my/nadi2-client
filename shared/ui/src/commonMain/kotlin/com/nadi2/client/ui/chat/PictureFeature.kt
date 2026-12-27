package com.nadi2.client.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextMeasurer
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MarkedPictureSender
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.PictureApi
import com.nadi2.client.data.thread.PictureMarks
import com.nadi2.client.data.thread.canMark
import com.nadi2.client.ui.ChatFeature
import com.nadi2.client.ui.ChatPlace
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.UnsentPictures
import com.nadi2.client.ui.files.shrink
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.photo.encodeAvatarImage
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.mark_picture
import com.nadi2.client.ui.resources.mark_skip
import com.nadi2.client.ui.resources.mark_skip_this
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** What features add to the menu of the picture being drawn; null where pictures have no menu. */
internal val LocalPictureActions = compositionLocalOf<(@Composable (MessagePart.Image) -> List<PlaceAction>)?> { null }

/** Leaves a picture out of the model's next turns, and marks one that is in the chat. */
internal class PictureFeature(
    private val transportIn: (spaceId: String?) -> AppApiTransport,
    private val routes: Set<ServerRoute>,
    /** Outlives the chat, so what was sent is finished or taken back. */
    private val scope: CoroutineScope,
) : ChatFeature {
    private fun api(row: ChatRow) = PictureApi(transportIn(row.spaceId))

    @Composable
    override fun messageActions(chat: ChatPlace, message: ChatMessage): List<PlaceAction> =
        message.parts.filterIsInstance<MessagePart.Image>().let { pictures -> pictures.mapNotNull { skip(chat, message, it, named = pictures.size > 1) } }

    @Composable
    override fun pictureActions(chat: ChatPlace, message: ChatMessage, picture: MessagePart.Image, inViewer: Boolean): List<PlaceAction> =
        listOfNotNull(mark(chat, message, picture), if (inViewer) null else skip(chat, message, picture, named = false))

    /** Only the person who sent a picture leaves it out. It is [named] where the menu is of several. */
    @Composable
    private fun skip(chat: ChatPlace, message: ChatMessage, picture: MessagePart.Image, named: Boolean): PlaceAction? {
        val store = chat.store
        val me by remember(store) { store.state.map { it.userId }.distinctUntilChanged() }.collectAsState(store.state.value.userId)
        val others = message.authorId != null && me != null && message.authorId != me
        if (ServerRoute.SKIP_IMAGE !in routes || message.role != MessageRole.USER || others || picture.skipped || picture.artifactId.isEmpty()) return null
        return PlaceAction(if (named) stringResource(Res.string.mark_skip, picture.name) else stringResource(Res.string.mark_skip_this), Nadi2Icons.EyeOff) { scope.launch { store.skipImage(api(chat.row), message.id, picture.artifactId) } }
    }

    @Composable
    private fun mark(chat: ChatPlace, message: ChatMessage, picture: MessagePart.Image): PlaceAction? {
        val host = LocalMarkHost.current
        val files = LocalChatFiles.current
        if (ServerRoute.MARK_UP_IMAGE !in routes || host == null || files == null || picture.artifactId.isEmpty() || !canMark(picture.mimeType)) return null
        return PlaceAction(stringResource(Res.string.mark_picture), Nadi2Icons.PenLine) { host.open(request(chat, message, picture, files)) }
    }

    private fun request(chat: ChatPlace, message: ChatMessage, picture: MessagePart.Image, files: ChatFiles): MarkRequest {
        val store = chat.store
        val sender = MarkedPictureSender(api(chat.row), store.target, store::threadId, message.id, picture.artifactId)
        return MarkRequest(
            picture.name, gets = chat.row.name, cached = files.cachedImage(picture.artifactId), load = { files.image(picture.artifactId, store.target) },
            onLeft = { scope.launch { sender.abandon() } },
            onFinished = { scope.launch { store.load() } },
        ) { _, marks, _ -> if (sender.send(marks) is Nadi2Result.Success) null else MarkProblem.NOT_SENT }
    }
}

/** Marks the picture [id] that waits in a message box; null for one that takes no marks. [onKept] runs once its marks are kept. */
@Composable
internal fun markUnsent(unsent: UnsentPictures, id: String, onKept: () -> Unit): PlaceAction? {
    val host = LocalMarkHost.current ?: return null
    val file = unsent.files.state.value.files.firstOrNull { it.id == id }?.takeIf { canMark(it.mimeType) } ?: return null
    return PlaceAction(stringResource(Res.string.mark_picture), Nadi2Icons.PenLine) {
        host.open(
            MarkRequest(file.name, gets = null, marks = file.marks, load = { unsent.original(id) }, onFinished = onKept) { picture, marks, measurer ->
                keep(unsent, id, file.name, picture, marks, measurer)
            },
        )
    }
}

private suspend fun keep(unsent: UnsentPictures, id: String, name: String, picture: ImageBitmap, marks: PictureMarks, measurer: TextMeasurer): MarkProblem? {
    if (marks.isEmpty) {
        unsent.files.mark(id, marks, copy = null)
        return null
    }
    val (copy, small) = withContext(Dispatchers.Default) {
        val drawn = markedCopy(picture, marks.all.map { it.mark }, measurer)
        encodeAvatarImage(drawn, MARKED_QUALITY) to encodeAvatarImage(shrink(drawn, MARKED_THUMBNAIL_EDGE), MARKED_QUALITY)
    }
    if (copy == null) return MarkProblem.NOT_KEPT
    val file = AttachmentFile("${name.substringBeforeLast('.')}-marked.${copy.mimeType.substringAfter('/')}", copy.mimeType, BytesUploadBody(copy.bytes), small?.bytes)
    return if (unsent.files.mark(id, marks, file)) null else MarkProblem.NO_ROOM
}

private const val MARKED_QUALITY = 90
private const val MARKED_THUMBNAIL_EDGE = 256
