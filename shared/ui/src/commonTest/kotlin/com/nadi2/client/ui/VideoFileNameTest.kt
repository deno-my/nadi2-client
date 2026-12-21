package com.nadi2.client.ui

import com.nadi2.client.ui.video.videoFileName
import kotlin.test.Test
import kotlin.test.assertEquals

/** The systems' players tell a video by its file name's ending. */
class VideoFileNameTest {
    @Test
    fun aVideoKeepsTheEndingItHas() {
        assertEquals("Jetty walk.mp4", videoFileName("Jetty walk.mp4", "video/mp4"))
        assertEquals("IMG_0042.MOV", videoFileName("IMG_0042.MOV", "video/mp4"))
    }

    @Test
    fun aVideoWithoutOneGetsTheEndingOfItsType() {
        assertEquals("Jetty walk.mp4", videoFileName("Jetty walk", "video/mp4"))
        assertEquals("Jetty walk v1.2.mov", videoFileName("Jetty walk v1.2", "video/quicktime"))
        assertEquals("clip.webm", videoFileName("clip", "video/webm; codecs=vp9"))
        assertEquals("video.mp4", videoFileName("", "video/mp4"))
        assertEquals("b.mp4", videoFileName("a/b", "video/unknown"))
    }
}
