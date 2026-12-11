package com.nadi2.client.ui.photo

import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/** A sideways phone photo with EXIF orientation shows upright in the chat and the viewer (desktop). */
class RotatedPhotoMacTest {
    @Test
    fun aRotatedPhotoDecodesUpright() = RotatedPhotoChecks.decodesUpright()

    @Test
    fun aRotatedPhotoIsUprightInTheChatAndTheViewer() = runTest { RotatedPhotoChecks.chatPictureAndViewerAreUpright() }
}
