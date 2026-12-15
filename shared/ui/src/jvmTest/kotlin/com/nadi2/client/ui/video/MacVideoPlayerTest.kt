package com.nadi2.client.ui.video

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
}
