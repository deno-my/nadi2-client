package com.nadi2.client.data.thread

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.uploadFile
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.core.secureRandomBytes
import com.nadi2.client.data.point.PointPicture
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a chat asks of the server about its pictures. */
class PictureApi(private val transport: AppApiTransport) {
    /** Leaves the picture [artifactId] of the person's own message out of what the model reads from now on. */
    suspend fun skip(target: ChatTarget, messageId: String, artifactId: String): Nadi2Result<Unit> =
        send("/thread/skip-image", target.named() + mapOf("messageId" to JsonPrimitive(messageId), "artifactId" to JsonPrimitive(artifactId)))

    /** Has the server draw [marks] into a copy of [artifactId]. Answers the copy's id. The same [nonce] never makes a second one. */
    suspend fun markUp(target: ChatTarget, threadId: String?, artifactId: String, marks: PictureMarks, nonce: String): Nadi2Result<String> = transport.send(
        "POST", "/artifacts/${artifactId.encodeURLPathPart()}/mark-up", emptyList(),
        JsonObject(
            target.named() + listOfNotNull("marks" to marks.json(), "clientNonce" to JsonPrimitive(nonce), threadId?.let { "expectedThreadId" to JsonPrimitive(it) }),
        ),
        JsonObject.serializer(), MadeArtifact.serializer(),
    ).map { it.id }

    /** Sends [text] with the picture and its marked copy, as an answer to the message the picture is in. */
    suspend fun sendMarked(target: ChatTarget, messageId: String, artifactIds: List<String>, text: String, nonce: String): Nadi2Result<Unit> = transport.send(
        "POST", "/thread/send", emptyList(),
        JsonObject(
            target.named() + mapOf(
                "text" to JsonPrimitive(text), "artifactIds" to JsonArray(artifactIds.map { JsonPrimitive(it) }),
                "imageHandling" to JsonPrimitive("confirm"), "replyToMessageId" to JsonPrimitive(messageId), "clientNonce" to JsonPrimitive(nonce),
            ),
        ),
        JsonObject.serializer(), JsonElement.serializer(),
    ).map { }

    /** Keeps a picture of the person's screen for a message of the chat [threadId]. Answers its id, the same one each time for the same [nonce]. */
    suspend fun addPicked(target: ChatTarget, threadId: String, picture: PointPicture, nonce: String): Nadi2Result<String> = transport.uploadFile(
        target.botId, target.groupId, PICKED_NAME, PICKED_TYPE, "point:$threadId:$nonce", BytesUploadBody(picture.png), expectedThreadId = threadId, pointSource = true,
    ).map { it.id }

    /** Takes a file away that no message has. */
    suspend fun remove(artifactId: String): Nadi2Result<Unit> = send("/artifacts/${artifactId.encodeURLPathPart()}/remove", emptyMap())

    private suspend fun send(path: String, body: Map<String, JsonElement>): Nadi2Result<Unit> =
        transport.send("POST", path, emptyList(), JsonObject(body), JsonObject.serializer(), JsonElement.serializer()).map { }

    private fun ChatTarget.named(): Map<String, JsonElement> = listOfNotNull(botId?.let { "botId" to JsonPrimitive(it) }, groupId?.let { "groupId" to JsonPrimitive(it) }).toMap()
}

/** What a picture of the screen is called on the server. */
internal const val PICKED_NAME = "screen-region.png"
internal const val PICKED_TYPE = "image/png"

@Serializable
private data class MadeArtifact(val id: String)

/**
 * Sends the marks on one picture of a chat. A send that failed can be tried again: the server gets
 * the same nonces while nothing changed, so neither the copy nor the message is made twice.
 */
class MarkedPictureSender(private val api: PictureApi, private val target: ChatTarget, private val threadId: () -> String?, private val messageId: String, private val artifactId: String) {
    private var marks: List<PictureMark>? = null
    private var sent: PictureMarks? = null
    private var copyNonce = ""
    private var messageNonce = ""
    private var copy: String? = null

    /** The message went, or its answer was lost and it may have: its picture has to stay. */
    private var mayBeSent = false
    private var left = false

    /** Makes the marked copy and sends it with the picture and the notes. */
    suspend fun send(picture: PictureMarks): Nadi2Result<Unit> {
        if (picture.all.map { it.mark } != marks) {
            marks = picture.all.map { it.mark }
            copyNonce = "${nonce()}:marked"
            // The copy of the marks as they were is of no use now.
            takeBack()
        }
        if (picture != sent) {
            sent = picture
            messageNonce = nonce()
        }
        val made = copy ?: when (val copied = api.markUp(target, threadId(), artifactId, picture, copyNonce)) {
            is Nadi2Result.Success -> copied.value.also { copy = it }
            is Nadi2Result.Failure -> return copied
        }
        if (left) {
            takeBack()
            return Nadi2Result.Failure(Nadi2Error.Unexpected(""))
        }
        val text = picture.message().let { if (target.isGroup) withoutMentions(it) else it }
        mayBeSent = true
        return api.sendMarked(target, messageId, listOf(artifactId, made), text, messageNonce).also {
            mayBeSent = it is Nadi2Result.Success || (it as Nadi2Result.Failure).error is Nadi2Error.Network
        }
    }

    /** The person left without sending: a copy that was made, or is being made, is taken back. */
    suspend fun abandon() {
        left = true
        takeBack()
    }

    private suspend fun takeBack() = withContext(NonCancellable) {
        if (!mayBeSent) copy?.let { api.remove(it) }
        copy = null
    }

    private fun nonce(): String = secureRandomBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}
