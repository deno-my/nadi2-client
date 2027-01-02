package com.nadi2.client.ui.video

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ImageInfo

class MacVideoPlayerTest {
    private fun resource(name: String): String {
        val copy = File.createTempFile("video", name)
        copy.deleteOnExit()
        copy.writeBytes(javaClass.getResourceAsStream("/video/$name")!!.readBytes())
        // AVFoundation tells a video by its file name, as the app's named copy keeps it.
        return File(copy.parentFile, "${copy.nameWithoutExtension}-$name").also { copy.renameTo(it); it.deleteOnExit() }.path
    }

    @Test
    fun aPhoneVideoIsTurnedAQuarterClockwise() {
        assertEquals(0, quarterTurns(1.0, 0.0))
        assertEquals(1, quarterTurns(0.0, 1.0))
        assertEquals(2, quarterTurns(-1.0, 0.0))
        assertEquals(3, quarterTurns(0.0, -1.0))
        assertEquals(1, quarterTurns(0.01, 0.99))
        assertEquals(0, quarterTurns(0.0, 0.0))
    }

    @Test
    fun videosThisMacPlaysHaveATrack() {
        if (!MacVideo.available) return
        assertEquals(VideoTrack(64.0, 36.0, 0), MacVideo.pool { MacVideo.videoTrack(resource("landscape.mp4")) })
        assertEquals(VideoTrack(64.0, 36.0, 0), MacVideo.pool { MacVideo.videoTrack(resource("clip.mov")) })
        assertEquals(1, MacVideo.pool { MacVideo.videoTrack(resource("phone.mp4")) }?.turns?.let { it % 2 })
    }

    @Test
    fun aFileWithNoPictureToPlayHasNoTrack() {
        if (!MacVideo.available) return
        // Each of these once had a video composition of no size set on it, which raised and ended the app.
        for (name in listOf("sound.mp4", "cut-short.mp4")) assertNull(MacVideo.pool { MacVideo.videoTrack(resource(name)) }, name)
        assertNull(MacVideo.pool { MacVideo.videoTrack("/no/such/video.mp4") })
    }

    @Test
    fun aPlayerForAFileWithNoPictureFailsInsteadOfEndingTheApp() {
        if (!MacVideo.available) return
        val player = MacVideoPlayer(resource("cut-short.mp4"))
        player.play()
        player.seek(-5)
        player.setSpeed(-1f)
        val until = System.currentTimeMillis() + 5_000
        while (!player.failed && System.currentTimeMillis() < until) Thread.sleep(20)
        assertTrue(player.failed)
        assertEquals(0f, player.aspect)
        player.close()
    }

    @Test
    fun aPosterIsReadBackAsItWasMade() {
        if (!MacVideo.available) return
        val folder = Files.createTempDirectory("poster").toFile()
        val video = File(folder, "clip.mp4").apply { writeBytes(File(resource("landscape.mp4")).readBytes()) }
        try {
            assertNull(keptPoster(video))
            val made = assertNotNull(MacVideo.poster(video.path))
            keepPoster(video, made)
            val kept = assertNotNull(keptPoster(video))
            assertEquals(made.durationMillis, kept.durationMillis)
            fun pixels(poster: VideoPoster) = IntArray(poster.image.width * poster.image.height).also { poster.image.readPixels(it) }
            assertContentEquals(pixels(made), pixels(kept))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Suppress("FunctionName")
    private interface PixelBuffers : Library {
        fun CVPixelBufferCreate(allocator: Pointer?, width: Long, height: Long, format: Int, attributes: Pointer?, made: PointerByReference): Int
        fun CVPixelBufferRetain(buffer: Pointer): Pointer
        fun CVPixelBufferRelease(buffer: Pointer)
        fun CVPixelBufferLockBaseAddress(buffer: Pointer, flags: Long): Int
        fun CVPixelBufferUnlockBaseAddress(buffer: Pointer, flags: Long): Int
        fun CVPixelBufferGetBaseAddress(buffer: Pointer): Pointer
        fun CVPixelBufferGetBytesPerRow(buffer: Pointer): Long
    }

    /** AVFoundation writes the next frame over one it has back, or frees it, while the screen may still draw the picture. */
    @Test
    fun aFramesPictureHasPixelsOfItsOwn() {
        if (!MacVideo.available) return
        val buffers = Native.load("CoreVideo", PixelBuffers::class.java)
        val made = PointerByReference()
        assertEquals(0, buffers.CVPixelBufferCreate(null, 62, 20, 0x42475241, null, made))
        val buffer = made.value
        fun fill(value: Byte) {
            buffers.CVPixelBufferLockBaseAddress(buffer, 0)
            buffers.CVPixelBufferGetBaseAddress(buffer).setMemory(0, buffers.CVPixelBufferGetBytesPerRow(buffer) * 20, value)
            buffers.CVPixelBufferUnlockBaseAddress(buffer, 0)
        }
        fill(-1)
        buffers.CVPixelBufferRetain(buffer)
        val picture = MacVideo.image(buffer)
        fill(0)
        buffers.CVPixelBufferRelease(buffer)
        val drawn = Bitmap().apply { allocPixels(ImageInfo.makeN32(62, 20, ColorAlphaType.PREMUL)) }
        picture.readPixels(null, drawn, 0, 0, false)
        for (at in listOf(0 to 0, 61 to 19)) assertEquals(0xFFFFFFFF.toInt(), drawn.getColor(at.first, at.second))
    }

    @Test
    fun framesAreNoLargerThanWhatShowsThem() {
        val film = VideoTrack(3840.0, 2160.0, 0)
        assertEquals(FrameSize(1280, 720), film.fitting(1280))
        assertEquals(FrameSize(1000, 562), film.fitting(1000))
        assertNull(film.fitting(3840))
        assertNull(film.fitting(5000))
        assertEquals(FrameSize(720, 1280), VideoTrack(2160.0, 3840.0, 0).fitting(1280))
    }
}
