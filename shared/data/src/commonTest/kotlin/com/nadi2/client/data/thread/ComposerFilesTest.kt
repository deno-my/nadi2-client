package com.nadi2.client.data.thread

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.UploadBody
import com.nadi2.client.api.UploadReader
import com.nadi2.client.api.UploadedFile
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.assertFalse
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComposerFilesTest {
    private val target = ChatTarget(botId = "b1")

    /** An uploader whose answers the test hands out one by one. */
    private class FakeUploader : FileUploader {
        val calls = mutableListOf<Pair<String, String>>()
        val answers = ArrayDeque<CompletableDeferred<Nadi2Result<UploadedFile>>>()

        override suspend fun upload(target: ChatTarget, file: AttachmentFile, mimeType: String, nonce: String, onProgress: (Long) -> Unit): Nadi2Result<UploadedFile> {
            calls += file.name to nonce
            onProgress(file.size / 2)
            val answer = CompletableDeferred<Nadi2Result<UploadedFile>>()
            answers += answer
            return answer.await()
        }

        fun succeed(id: String) = answers.removeFirst().complete(Nadi2Result.Success(UploadedFile(id, "", "", 0)))
        fun fail(error: Nadi2Error) = answers.removeFirst().complete(Nadi2Result.Failure(error))
    }

    private fun file(name: String, size: Int = 10, type: String? = null, onDiscard: () -> Unit = {}) =
        AttachmentFile(name, type, BytesUploadBody(ByteArray(size)), discard = onDiscard)

    @Test
    fun typesFollowTheServersRules() {
        assertEquals("image/jpeg", attachmentMimeType("IMG_0001.JPG"))
        assertEquals("application/pdf", attachmentMimeType("itinerary.pdf", "application/pdf"))
        assertEquals("text/markdown", attachmentMimeType("notes.md", "text/plain"))
        assertEquals("text/csv", attachmentMimeType("sheet.csv", "application/vnd.ms-excel"))
        assertEquals("application/zip", attachmentMimeType("x", "application/x-zip-compressed"))
        assertEquals("image/png", attachmentMimeType("clipboard", "image/png"))
        assertNull(attachmentMimeType("setup.exe", "application/x-msdownload"))
        assertNull(attachmentMimeType("README"))
        assertEquals(AttachmentLimits(5_000_000, 8), AttachmentLimits.of(5_000_000, 8))
        assertEquals(AttachmentLimits(), AttachmentLimits.of(null, null))
    }

    @Test
    fun addSkipsWhatTheServerWouldRefuseAndUploadsTheRest() = runTest {
        val uploader = FakeUploader()
        val discarded = mutableListOf<String>()
        val files = ComposerFiles(target, backgroundScope, uploader, limits = { AttachmentLimits(maxBytes = 100, maxCount = 2) })

        files.add(
            listOf(
                file("beach.jpg"),
                file("beach-video.mov", size = 101) { discarded += "beach-video.mov" },
                file("tool.exe"),
                file("empty.txt", size = 0),
                file("itinerary.pdf"),
                file("third.png"),
            ),
        )
        runCurrent()

        val state = files.state.value
        assertEquals(listOf("beach.jpg", "itinerary.pdf"), state.files.map { it.name })
        assertTrue(state.files[0].image)
        assertEquals(UploadStatus.Uploading(5), state.files[0].status)
        assertEquals(
            listOf(
                SkippedFile("beach-video.mov", SkipReason.TOO_LARGE),
                SkippedFile("tool.exe", SkipReason.NOT_SUPPORTED),
                SkippedFile("empty.txt", SkipReason.EMPTY),
                SkippedFile("third.png", SkipReason.TOO_MANY),
            ),
            state.skipped,
        )
        assertEquals(listOf("beach-video.mov"), discarded)
        assertEquals(listOf("beach.jpg", "itinerary.pdf"), uploader.calls.map { it.first })
        assertTrue(uploader.calls.all { it.second.startsWith("attachment:b1:") })

        uploader.succeed("a1")
        uploader.fail(Nadi2Error.Http(500, "Storage is down"))
        runCurrent()
        assertEquals(UploadStatus.Uploaded("a1"), files.state.value.files[0].status)
        assertIs<UploadStatus.Failed>(files.state.value.files[1].status)

        // Try again reuses the nonce, so the server cannot store two copies.
        val nonce = uploader.calls[1].second
        files.retry(files.state.value.files[1].id)
        runCurrent()
        assertEquals(nonce, uploader.calls.last().second)
        uploader.succeed("a2")
        runCurrent()
        assertEquals(UploadStatus.Uploaded("a2"), files.state.value.files[1].status)

        files.dismissSkipped()
        assertEquals(emptyList(), files.state.value.skipped)
    }

    @Test
    fun removeStopsTheUploadAndDeletesTheCopy() = runTest {
        val uploader = FakeUploader()
        var discarded = false
        val files = ComposerFiles(target, backgroundScope, uploader)
        files.add(listOf(file("photo.jpg") { discarded = true }))
        runCurrent()

        files.remove(files.state.value.files.single().id)
        assertEquals(emptyList(), files.state.value.files)
        assertTrue(discarded)
    }

    @Test
    fun sendWaitsForUploadsAndNamesTheFiles() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val uploader = FakeUploader()
        var discarded = 0
        val files = ComposerFiles(target, backgroundScope, uploader)
        val store = ThreadStore(server.api, target, backgroundScope, files = files)
        files.add(listOf(file("beach.jpg") { discarded++ }, file("itinerary.pdf", type = "application/pdf") { discarded++ }))
        runCurrent()

        assertTrue(store.send("  "))
        assertEquals(emptyList(), files.state.value.files)
        val pending = store.state.value.messages.single()
        assertEquals(Delivery.SENDING, pending.delivery)
        assertEquals(listOf("beach.jpg", "itinerary.pdf"), pending.parts.map { (it as? MessagePart.Image)?.name ?: (it as MessagePart.File).name })
        runCurrent()
        assertEquals(emptyList(), server.paths("/api/app/thread/send"), "the message waits for its files")

        uploader.succeed("a1")
        uploader.succeed("a2")
        runCurrent()
        val sent = Json.parseToJsonElement(server.bodies.single()).jsonObject
        assertEquals(listOf("a1", "a2"), sent["artifactIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertNull(sent["text"], "a message of only files sends no text")
        assertEquals(2, discarded)

        // The server's copy, with the same files and no text, replaces the one being sent.
        store.apply(
            FakeThreadServer.decode(
                FakeThreadServer.event(
                    11, "thread.message.created",
                    """{"seq":4,"role":"user","messageId":"m4","blocks":[{"kind":"image","artifactId":"a1","name":"beach.jpg","mimeType":"image/jpeg"},{"kind":"file","artifactId":"a2","name":"itinerary.pdf","mimeType":"application/pdf","size":10}]}""",
                ),
            ),
        )
        assertEquals(listOf("m4"), store.state.value.messages.map { it.id })
    }

    @Test
    fun aFileThatWillNotUploadLeavesTheMessageNotSentAndTryAgainUploadsOnlyIt() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val uploader = FakeUploader()
        val files = ComposerFiles(target, backgroundScope, uploader)
        val store = ThreadStore(server.api, target, backgroundScope, files = files)
        files.add(listOf(file("a.jpg"), file("b.pdf")))
        runCurrent()
        uploader.succeed("a1")
        uploader.fail(Nadi2Error.Network("offline"))
        runCurrent()

        store.send("Here")
        runCurrent()
        // The failed one is tried once more on send; it fails again.
        uploader.fail(Nadi2Error.Network("offline"))
        runCurrent()
        val failed = store.state.value.messages.single()
        assertEquals(Delivery.FAILED, failed.delivery)
        assertEquals("b.pdf", failed.failedFile)
        assertTrue(failed.sendError is Nadi2Error.Network)
        assertEquals(3, uploader.calls.size)

        store.resend(failed.id)
        runCurrent()
        uploader.succeed("b1")
        runCurrent()
        assertEquals(listOf("a.jpg", "b.pdf", "b.pdf", "b.pdf"), uploader.calls.map { it.first })
        val sent = Json.parseToJsonElement(server.bodies.single()).jsonObject
        assertEquals(listOf("a1", "b1"), sent["artifactIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("Here", sent["text"]!!.jsonPrimitive.content)
    }

    @Test
    fun theAppApiUploaderPostsToFiles() = runTest {
        val server = FakeThreadServer(this)
        server.routes["/api/app/files"] = {
            respond("""{"id":"a9","name":"n.txt","mimeType":"text/plain","size":3}""", HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)
        val result = appApiFileUploader(transport).upload(ChatTarget(groupId = "g1"), file("n.txt", 3), "text/plain", "attachment:g1:x") {}

        assertEquals(Nadi2Result.Success(UploadedFile("a9", "n.txt", "text/plain", 3)), result)
        val request = server.paths("/api/app/files").single()
        assertEquals("g1", request.url.parameters["groupId"])
        assertEquals("text/plain", request.url.parameters["mimeType"])
        assertEquals("n.txt", request.headers["x-nadi2-file-name"])
    }

    @Test
    fun aWaitingFileIsReadWholeWhateverItsUploadDoes() = runTest {
        val uploader = FakeUploader()
        val files = ComposerFiles(target, backgroundScope, uploader)
        // More than is read at once.
        val bytes = ByteArray(200_000) { (it % 251).toByte() }
        files.add(listOf(AttachmentFile("beach.jpg", null, BytesUploadBody(bytes)), AttachmentFile("gone.jpg", null, object : UploadBody {
            override val length = 10L
            override fun open(): UploadReader = error("The file is gone")
        })))
        runCurrent()
        val (id, gone) = files.state.value.files.map { it.id }
        assertContentEquals(bytes, files.read(id))
        uploader.fail(Nadi2Error.Network("offline"))
        runCurrent()
        assertContentEquals(bytes, files.read(id))
        assertNull(files.read(gone))
        files.remove(id)
        assertNull(files.read(id))
    }

    @Test
    fun aMarkedPictureGoesWithItsCopyAndItsNotes() = runTest {
        val uploader = FakeUploader()
        val discarded = mutableListOf<String>()
        val files = ComposerFiles(target, backgroundScope, uploader, limits = { AttachmentLimits(maxCount = 3) })
        val small = ByteArray(1)
        files.add(listOf(AttachmentFile("Jetty.jpg", "image/jpeg", BytesUploadBody(byteArrayOf(1)), thumbnail = small)))
        val id = files.state.value.files.single().id
        val marks = PictureMarks().plus(PictureMark.Pin(MarkPoint(0.5f, 0.5f))).withNote(0, "Is this the ferry?")
        fun copy(name: String, byte: Byte) = AttachmentFile(name, "image/png", BytesUploadBody(byteArrayOf(byte)), thumbnail = ByteArray(2), discard = { discarded += name })

        assertTrue(files.mark(id, marks, copy("first", 2)))
        assertTrue(files.mark(id, marks, copy("Jetty-marked.png", 3)))
        runCurrent()
        assertEquals(listOf("first"), discarded)
        assertEquals("1. Is this the ferry?", files.notes())
        val shown = files.state.value.files.single()
        assertEquals("Jetty.jpg" to marks, shown.name to shown.marks)
        assertEquals(2, shown.thumbnail?.size)
        assertEquals(listOf<Byte>(1), files.read(id)?.toList())
        assertEquals(listOf<Byte>(3), files.readShown(id)?.toList())

        // The copy takes a place of its own among the files.
        files.add(listOf(file("a.pdf"), file("b.pdf")))
        assertEquals(listOf(SkippedFile("b.pdf", SkipReason.TOO_MANY)), files.state.value.skipped)
        assertEquals(listOf("Jetty.jpg", "Jetty-marked.png", "a.pdf"), files.take().map { it.name })
        assertEquals("", files.notes())
    }

    @Test
    fun takingEveryMarkAwayLeavesThePictureAsItWas() = runTest {
        val files = ComposerFiles(target, backgroundScope, FakeUploader(), limits = { AttachmentLimits(maxCount = 1) })
        val small = ByteArray(1)
        files.add(listOf(AttachmentFile("Jetty.jpg", "image/jpeg", BytesUploadBody(byteArrayOf(1)), thumbnail = small)))
        val id = files.state.value.files.single().id
        val marks = PictureMarks().plus(PictureMark.Pin(MarkPoint(0.5f, 0.5f)))
        assertFalse(files.mark(id, marks, file("copy.png")), "no room for the copy")
        assertTrue(files.state.value.files.single().marks.isEmpty)
        assertTrue(files.mark(id, PictureMarks(), null))
        assertTrue(small === files.state.value.files.single().thumbnail)
        assertEquals(id, files.shownKey(id))
        assertEquals(1, files.take().size)
    }

    @Test
    fun notesOnTwoPicturesStandUnderTheirNames() = runTest {
        val files = ComposerFiles(ChatTarget(groupId = "g1"), backgroundScope, FakeUploader())
        files.add(listOf(file("a.png"), file("b.png")))
        val marks = PictureMarks().plus(PictureMark.Pin(MarkPoint(0.5f, 0.5f)))
        val (a, b) = files.state.value.files.map { it.id }
        files.mark(a, marks.withNote(0, "Ask @Rexi"), file("a-marked.png"))
        files.mark(b, marks.withNote(0, "Bigger"), file("b-marked.png"))
        assertEquals("a.png:\n1. Ask @\u200BRexi\n\nb.png:\n1. Bigger", files.notes())
    }

    @Test
    fun theNotesGoUnderTheMessage() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", FakeThreadServer.thread(emptyList()))
        val uploader = FileUploader { _, file, _, _, _ -> Nadi2Result.Success(UploadedFile("id-${file.name}", "", "", 0)) }
        val files = ComposerFiles(target, backgroundScope, uploader)
        val store = ThreadStore(server.api, target, backgroundScope, files = files)
        files.add(listOf(file("a.png")))
        files.mark(files.state.value.files.single().id, PictureMarks().plus(PictureMark.Pin(MarkPoint(0.5f, 0.5f))).withNote(0, "Bigger"), file("a-marked.png"))
        store.send("Like this?")
        runCurrent()
        val sent = Json.parseToJsonElement(server.bodies.last()).jsonObject
        assertEquals("Like this?\n\n1. Bigger", sent["text"]!!.jsonPrimitive.content)
        assertEquals(listOf("id-a.png", "id-a-marked.png"), sent["artifactIds"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun anUploadCutOffWithItsSessionStartsAgainInTheNext() = runTest {
        val uploader = FakeUploader()
        var life = CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext[Job]))
        val current = object : CoroutineScope {
            override val coroutineContext get() = life.coroutineContext
        }
        val files = ComposerFiles(target, current, uploader)
        files.add(listOf(file("done.pdf"), file("sent.pdf")))
        runCurrent()
        uploader.succeed("a1")
        runCurrent()
        val outgoing = files.take()
        files.add(listOf(file("waiting.pdf")))
        runCurrent()
        life.cancel()
        runCurrent()
        assertEquals(listOf("done.pdf", "sent.pdf", "waiting.pdf"), uploader.calls.map { it.first })

        life = CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext[Job]))
        uploader.answers.clear()
        files.goOn()
        val ids = async { outgoing.map { it.fileId() } }
        runCurrent()
        assertEquals(listOf("waiting.pdf", "sent.pdf"), uploader.calls.drop(3).map { it.first }, "what is on the server is not sent again")
        assertEquals(uploader.calls[1].second, uploader.calls.last().second, "the same nonce")
        uploader.succeed("a3")
        uploader.succeed("a2")
        runCurrent()
        assertEquals(listOf<Nadi2Result<String>>(Nadi2Result.Success("a1"), Nadi2Result.Success("a2")), ids.await())
        assertEquals(UploadStatus.Uploaded("a3"), files.state.value.files.single().status)
    }
}
