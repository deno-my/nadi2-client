package com.nadi2.client.data.phone

import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.thread.AttachmentFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class ShareInboxTest {
    private val now = Instant.parse("2026-12-25T06:00:00Z")
    private val folder = InMemorySharedFolder()
    private val arrivals = Arrivals()

    private fun share(id: String, ago: Int = 0) {
        val at = now - ago.minutes
        val path = "shared/${at.epochSeconds}-$id"
        folder.write("$path/0/Trip.heic", byteArrayOf(1))
        val shared = SharedItem("nadi", "home", "Look at $id", listOf(SharedItem.File("Trip.heic", "0/Trip.heic")), at.toEpochMilliseconds())
        folder.write("$path/share.json", Nadi2Json.encodeToString(SharedItem.serializer(), shared).encodeToByteArray())
    }

    private fun copied(path: String, name: String) = folder.read(path)?.let { AttachmentFile(name, "image/heic", BytesUploadBody(it)) }

    private val waiting get() = arrivals.waiting.value

    @Test
    fun aShareComesOnceThoughTheLinkAndTheOpenedAppBothAskForIt() = runTest {
        share("this")
        lateinit var inbox: ShareInbox
        var copies = 0
        inbox = ShareInbox(folder, arrivals) { path, name ->
            // The other one asks while a large picture is made smaller.
            if (copies++ == 0) launch(start = CoroutineStart.UNDISPATCHED) { inbox.take(now) }
            copied(path, name)
        }
        inbox.take(now)
        testScheduler.advanceUntilIdle()
        inbox.take(now)
        assertEquals(listOf("Look at this"), waiting.map { it.text })
        assertEquals(1, waiting.single().files.size)
        assertEquals(1, copies)
    }

    @Test
    fun aShareStaysInItsFolderUntilTheMessageBoxHasIt() = runTest {
        share("this")
        ShareInbox(folder, arrivals, ::copied).take(now)
        assertTrue(folder.names("shared").isNotEmpty(), "only the memory has it")
        // The app is closed before the chats were there, and opened again later.
        arrivals.take(waiting.single())
        val inbox = ShareInbox(folder, arrivals, ::copied)
        inbox.take(now + 10.minutes)
        val again = waiting.single()
        assertEquals("Look at this", again.text)
        assertEquals(false, again.opens, "not over what the person does by then")
        inbox.kept(assertNotNull(again.key))
        assertEquals(emptyMap(), folder.files)
    }
}
