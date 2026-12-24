package com.nadi2.client.data.thread

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.UploadBody
import com.nadi2.client.api.UploadedFile
import com.nadi2.client.api.uploadFile
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.secureRandomBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * A file picked to send. [body] reads it from disk (or memory, for a pasted picture) while it
 * uploads; [mimeType] is the type the platform reported, if any. [thumbnail] is a small encoded
 * picture for the composer chip. [discard] deletes a copy the app made, once the file is sent or
 * removed.
 */
class AttachmentFile(
    val name: String,
    val mimeType: String?,
    val body: UploadBody,
    val thumbnail: ByteArray? = null,
    val discard: () -> Unit = {},
) {
    val size: Long get() = body.length
}

/** Why a picked file was not added. */
enum class SkipReason { TOO_LARGE, NOT_SUPPORTED, TOO_MANY, EMPTY }

/** A picked file that was not added, and why; the composer names it above the text. */
data class SkippedFile(val name: String, val reason: SkipReason)

/** Where a file in the composer is. */
sealed interface UploadStatus {
    /** [sent] bytes are on their way. */
    data class Uploading(val sent: Long) : UploadStatus

    data class Uploaded(val fileId: String) : UploadStatus

    /** [error] says why, as the server or the network put it. */
    data class Failed(val error: Nadi2Error) : UploadStatus
}

/** A file in the composer, as the chips show it. */
data class PendingFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val thumbnail: ByteArray?,
    val status: UploadStatus,
) {
    val image: Boolean get() = isAttachmentImage(mimeType)

    override fun equals(other: Any?): Boolean = other is PendingFile && other.id == id && other.name == name &&
        other.mimeType == mimeType && other.size == size && other.status == status && other.thumbnail === thumbnail

    override fun hashCode(): Int = id.hashCode() * 31 + status.hashCode()
}

/** The composer's files and the last files it skipped. */
data class ComposerFilesState(
    val files: List<PendingFile> = emptyList(),
    val skipped: List<SkippedFile> = emptyList(),
    val limits: AttachmentLimits = AttachmentLimits(),
)

/** Stores one file for a chat on the server. The same [nonce] never stores a second copy. */
fun interface FileUploader {
    suspend fun upload(target: ChatTarget, file: AttachmentFile, mimeType: String, nonce: String, onProgress: (Long) -> Unit): Nadi2Result<UploadedFile>
}

/** A [FileUploader] that sends to `POST /files` with [transport]. */
fun appApiFileUploader(transport: AppApiTransport): FileUploader = FileUploader { target, file, mimeType, nonce, onProgress ->
    transport.uploadFile(target.botId, target.groupId, file.name, mimeType, nonce, file.body, onProgress)
}

/**
 * A file taken from the composer into a message. [fileId] waits for its upload, or uploads it
 * again after a failure, under the same nonce so the server keeps one copy.
 */
class OutgoingFile internal constructor(
    val name: String,
    val mimeType: String,
    val size: Long,
    private val start: () -> Deferred<Nadi2Result<UploadedFile>>,
    private var running: Deferred<Nadi2Result<UploadedFile>>,
    private val file: AttachmentFile,
) {
    val image: Boolean get() = isAttachmentImage(mimeType)

    suspend fun fileId(): Nadi2Result<String> {
        val result = running.await()
        if (result is Nadi2Result.Success) return Nadi2Result.Success(result.value.id)
        running = start()
        return when (val again = running.await()) {
            is Nadi2Result.Success -> Nadi2Result.Success(again.value.id)
            is Nadi2Result.Failure -> again
        }
    }

    /** Deletes the app's copy of the file. */
    fun discard() = file.discard()
}

/**
 * The files waiting in one chat's composer. Each starts uploading when it is added, so it is
 * usually on the server by the time the message is sent; a failed one can be tried again. The
 * file's id on the server is kept, so sending again never uploads it twice.
 */
class ComposerFiles(
    private val target: ChatTarget,
    private val scope: CoroutineScope,
    private val uploader: FileUploader,
    private val limits: () -> AttachmentLimits = { AttachmentLimits() },
) {
    private class Entry(val id: String, val file: AttachmentFile, val mimeType: String, var job: Deferred<Nadi2Result<UploadedFile>>?)

    private val entries = LinkedHashMap<String, Entry>()
    private val mutableState = MutableStateFlow(ComposerFilesState(limits = limits()))

    val state: StateFlow<ComposerFilesState> = mutableState.asStateFlow()

    /**
     * Adds [picked] after the files already waiting, up to the limits. Files that are too large,
     * of a type the server does not take, empty, or past the count are skipped and named.
     */
    fun add(picked: List<AttachmentFile>) {
        val limits = limits()
        val skipped = ArrayList<SkippedFile>()
        val added = ArrayList<PendingFile>()
        for (file in picked) {
            val mimeType = attachmentMimeType(file.name, file.mimeType)
            val reason = when {
                mimeType == null -> SkipReason.NOT_SUPPORTED
                file.size <= 0 -> SkipReason.EMPTY
                file.size > limits.maxBytes -> SkipReason.TOO_LARGE
                entries.size >= limits.maxCount -> SkipReason.TOO_MANY
                else -> null
            }
            if (reason != null) {
                skipped += SkippedFile(file.name, reason)
                file.discard()
                continue
            }
            val entry = Entry(newId(), file, mimeType!!, null)
            entries[entry.id] = entry
            added += PendingFile(entry.id, file.name, mimeType, file.size, file.thumbnail, UploadStatus.Uploading(0))
        }
        mutableState.update { it.copy(files = it.files + added, skipped = skipped, limits = limits) }
        for (file in added) entries[file.id]?.let { start(it) }
    }

    /** Takes a file out of the composer and stops its upload. */
    fun remove(id: String) {
        val entry = entries.remove(id) ?: return
        entry.job?.cancel()
        entry.file.discard()
        mutableState.update { s -> s.copy(files = s.files.filterNot { it.id == id }) }
    }

    /** Uploads a failed file again. */
    fun retry(id: String) {
        val entry = entries[id] ?: return
        if (entry.job?.isActive == true) return
        start(entry)
    }

    /**
     * All of a waiting file, read from this device: it does not matter how far its upload is. Null
     * when it is no longer here or cannot be read.
     */
    suspend fun read(id: String): ByteArray? {
        val body = entries[id]?.file?.body ?: return null
        return withContext(Dispatchers.Default) { readAll(body) }
    }

    private fun readAll(body: UploadBody): ByteArray? =
        try {
            val bytes = ByteArray(body.length.toInt())
            var at = 0
            body.open().use { reader ->
                val buffer = ByteArray(minOf(READ_CHUNK, bytes.size).coerceAtLeast(1))
                while (at < bytes.size) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    val kept = minOf(read, bytes.size - at)
                    buffer.copyInto(bytes, at, 0, kept)
                    at += kept
                }
            }
            bytes.takeIf { at == it.size }
        } catch (_: Exception) {
            // The app's copy went with the file, or the system took the original away.
            null
        }

    /** Hides the note about skipped files. */
    fun dismissSkipped() = mutableState.update { it.copy(skipped = emptyList()) }

    /** Picks up the server's limits, such as after `GET /me` answers. */
    fun refreshLimits() = mutableState.update { it.copy(limits = limits()) }

    /** Moves every file into a message being sent; the composer is empty after. */
    fun take(): List<OutgoingFile> {
        val taken = entries.values.map { entry ->
            OutgoingFile(entry.file.name, entry.mimeType, entry.file.size, { launch(entry) }, entry.job ?: launch(entry), entry.file)
        }
        entries.clear()
        mutableState.update { it.copy(files = emptyList(), skipped = emptyList()) }
        return taken
    }

    private fun start(entry: Entry) {
        entry.job = launch(entry)
    }

    private fun launch(entry: Entry): Deferred<Nadi2Result<UploadedFile>> {
        setStatus(entry.id, UploadStatus.Uploading(0))
        // Stable per file and chat, as the web's, so the server answers a retry with the file it already stored.
        val nonce = "attachment:${target.botId ?: target.groupId}:${entry.id}"
        return scope.async {
            val result = try {
                uploader.upload(target, entry.file, entry.mimeType, nonce) { sent -> setStatus(entry.id, UploadStatus.Uploading(sent)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Nadi2Result.Failure(Nadi2Error.Unexpected(e.message ?: AppMessages.FILE_UNREADABLE))
            }
            setStatus(
                entry.id,
                when (result) {
                    is Nadi2Result.Success -> UploadStatus.Uploaded(result.value.id)
                    is Nadi2Result.Failure -> UploadStatus.Failed(result.error)
                },
            )
            result
        }.also { if (entries[entry.id] === entry) entry.job = it }
    }

    private fun setStatus(id: String, status: UploadStatus) {
        mutableState.update { s ->
            if (s.files.none { it.id == id }) s else s.copy(files = s.files.map { if (it.id == id) it.copy(status = status) else it })
        }
    }

    private fun newId(): String = secureRandomBytes(8).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private companion object {
        const val READ_CHUNK = 64 * 1024
    }
}
