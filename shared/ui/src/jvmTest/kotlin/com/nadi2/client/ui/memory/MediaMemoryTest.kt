package com.nadi2.client.ui.memory

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.rememberMedia
import com.nadi2.client.ui.video.MacVideo
import com.nadi2.client.ui.video.MacVideoPlayer
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.EventQueue
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image as SkiaImage

/** Fails when media that was shown stays in memory. It measures the whole process, as Activity Monitor does. */
@OptIn(ExperimentalTestApi::class)
class MediaMemoryTest {
    @Suppress("FunctionName")
    private interface Processes : Library {
        fun proc_pid_rusage(pid: Int, flavor: Int, buffer: Pointer): Int
    }

    /** The physical footprint outside Java's heap in MB; null where it cannot be measured. */
    private fun footprint(): Long? {
        if (!System.getProperty("os.name").startsWith("Mac")) return null
        val usage = Memory(1024)
        val libproc = Native.load("proc", Processes::class.java)
        if (libproc.proc_pid_rusage(ProcessHandle.current().pid().toInt(), 0, usage) != 0) return null
        // ri_phys_footprint, after a 16 byte id and seven counters.
        // Java's own heap grows and shrinks as it likes, and has a limit of its own.
        return (usage.getLong(16 + 7 * 8L) - Runtime.getRuntime().totalMemory()) / 1_000_000
    }

    private fun jpeg(width: Int, height: Int): ByteArray {
        val picture = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height step 8) for (x in 0 until width) picture.setRGB(x, y, x * y)
        return ByteArrayOutputStream().also { ImageIO.write(picture, "jpg", it) }.toByteArray()
    }

    @Test
    fun aHundredLargePicturesShownOneAfterAnotherLeaveNothingBehind() = runComposeUiTest {
        val bytes = jpeg(3000, 2000)
        val files = ChatFiles(
            ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
                onChunk(bytes, bytes.size)
                Nadi2Result.Success("image/jpeg")
            }),
        )
        val target = ChatTarget("bot")
        var shown by mutableIntStateOf(0)
        setContent {
            if (shown >= 0) Column {
                val small = rememberMedia(shown, cached = { files.cachedThumbnail("p$shown") }, load = { files.thumbnail("p$shown", target) }).value
                val whole = rememberMedia(shown, cached = { files.cachedImage("p$shown") }, load = { files.image("p$shown", target) }).value
                if (small != null && whole != null) for (picture in listOf(small, whole)) Image(picture, null, Modifier.size(200.dp))
            }
        }
        fun show(n: Int) {
            shown = n
            waitUntil(timeoutMillis = 20_000) { files.cachedImage("p$n")?.also { it.letGo() } != null && files.cachedThumbnail("p$n")?.also { it.letGo() } != null }
            waitForIdle()
            // The one shown, 24 MB, and a few small ones.
            assertTrue(files.decodedBytes < 40_000_000, "${files.decodedBytes} bytes at picture $n")
        }
        for (n in 0 until 5) show(n)
        // The most at any time, as a garbage collection just before the end would hide what waited for it.
        val before = footprint()
        var most = before
        for (n in 5 until 130) {
            show(n)
            most = listOfNotNull(most, footprint()).maxOrNull()
        }
        shown = -1
        waitForIdle()
        assertEquals(0, files.decodedBytes)
        // All of them are 3,000 MB, and one takes about 50 while it is read and shrunk.
        println("Footprint after 5 pictures: $before MB, most until 130: $most MB")
        if (before != null && most != null) assertTrue(most - before < 300, "grew from $before to $most MB")
    }

    @Test
    fun videoFramesAreTakenAtTheSizeShownAndFreed() {
        if (!MacVideo.available) return
        // The player works on macOS's main thread, which runs once Java has a window system to talk to.
        java.awt.Toolkit.getDefaultToolkit()
        val main = CountDownLatch(1)
        MacSharePicker.runOnMain { main.countDown() }
        if (!main.await(5, TimeUnit.SECONDS)) return println("No main thread here: video frames were not checked.")
        val copy = File.createTempFile("memory", "landscape.mp4").apply { deleteOnExit() }
        copy.writeBytes(javaClass.getResourceAsStream("/video/landscape.mp4")!!.readBytes())
        fun frame(player: MacVideoPlayer): SkiaImage? {
            var image: SkiaImage? = null
            EventQueue.invokeAndWait { image = player.shownFrame }
            return image
        }
        fun waitFor(what: String, done: () -> Boolean) {
            val until = System.currentTimeMillis() + 10_000
            while (!done()) {
                assertTrue(System.currentTimeMillis() < until, what)
                Thread.sleep(20)
            }
        }
        val player = MacVideoPlayer(copy.path)
        player.play()
        waitFor("no frame") { frame(player) != null }
        assertEquals(64, frame(player)!!.width)
        player.pause()
        player.showAt(32)
        waitFor("no smaller frame while paused") { frame(player)?.width == 32 }
        assertEquals(64f / 36, player.aspect, 0.01f)
        player.showAt(64)
        waitFor("no larger frame while paused") { frame(player)?.width == 64 }
        val last = frame(player)!!
        player.close()
        waitFor("a frame stays after close") { frame(player) == null }
        assertTrue(last.isClosed)
    }
}
