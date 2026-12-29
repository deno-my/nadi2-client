package com.nadi2.client.api

import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.Serializable

/** A file the server stored for a chat, as `POST /files` answers. Name its [id] in a message's `artifactIds`. */
@Serializable
data class UploadedFile(val id: String, val name: String, val mimeType: String, val size: Long)

/**
 * Uploads one file for a bot's chat ([botId]) or a group's ([groupId]) with `POST /files`. The
 * generated client skips this route because its body is raw bytes, not JSON. A repeat with the
 * same [clientNonce] stores nothing new and answers the same file, so a retry never makes two.
 *
 * With [pointSource] it is a picture of the person's screen. The server takes it only as a PNG, for a chat nobody
 * else reads, and only while that chat is still [expectedThreadId].
 */
suspend fun AppApiTransport.uploadFile(
    botId: String?,
    groupId: String?,
    name: String,
    mimeType: String,
    clientNonce: String?,
    body: UploadBody,
    expectedThreadId: String? = null,
    pointSource: Boolean = false,
    onProgress: (Long) -> Unit = {},
): Nadi2Result<UploadedFile> = upload(
    path = FILES_PATH,
    query = listOf("botId" to botId, "groupId" to groupId, "mimeType" to mimeType, "clientNonce" to clientNonce, "expectedThreadId" to expectedThreadId, "pointSource" to "1".takeIf { pointSource }),
    headers = listOf(FILE_NAME_HEADER to encodeUriComponent(name)),
    body = body,
    deserializer = UploadedFile.serializer(),
    onProgress = onProgress,
)

/**
 * Reads a chat's file with `GET /files/{artifactId}`, for a bot's chat ([botId]) or a group's
 * ([groupId]), handing its bytes to [onChunk] as they arrive. The server marks files `no-store`;
 * the app keeps its own copy by id. Answers the file's content type.
 */
suspend fun AppApiTransport.downloadFile(
    artifactId: String,
    botId: String?,
    groupId: String?,
    maxBytes: Long = DOWNLOAD_MAX_BYTES,
    onChunk: suspend (ByteArray, Int) -> Unit,
): Nadi2Result<String?> {
    if (artifactId.isBlank() || artifactId.any { !it.isLetterOrDigit() && it != '-' && it != '_' }) {
        return Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.FILE_CANNOT_OPEN))
    }
    return download("$FILES_PATH/$artifactId", listOf("botId" to botId, "groupId" to groupId), maxBytes, onChunk)
}

/** The largest file the app reads into its own store: well over the upload limit, for files bots make. */
const val DOWNLOAD_MAX_BYTES: Long = 100L * 1024 * 1024

internal const val FILES_PATH = "/files"
internal const val FILE_NAME_HEADER = "x-nadi2-file-name"

/** [value] as JavaScript's `encodeURIComponent` writes it, which the server decodes. */
internal fun encodeUriComponent(value: String): String = buildString {
    for (byte in value.encodeToByteArray()) {
        val c = byte.toInt() and 0xff
        val ch = c.toChar()
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-_.!~*'()") {
            append(ch)
        } else {
            append('%')
            append(HEX[c shr 4])
            append(HEX[c and 0xf])
        }
    }
}

private const val HEX = "0123456789ABCDEF"
