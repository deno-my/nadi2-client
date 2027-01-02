package com.nadi2.client.ui.photo

import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.ui.files.ChatFiles
import kotlin.io.encoding.Base64
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Checks that a phone photo stored sideways, with an EXIF orientation that says how to turn it,
 * shows upright. The Mac and iPhone tests call them: there pictures decode with Skia, which turns
 * them. Android decodes with its own decoder, which does not read EXIF orientation, so the
 * Android host tests do not call them.
 */
object RotatedPhotoChecks {
    /**
     * A JPEG stored 64 wide and 32 high in four coloured quarters (red top left, blue top right,
     * green bottom left, yellow bottom right), with EXIF orientation 6 (turn 90 degrees clockwise)
     * in an APP1 segment straight after the start, as a camera writes it. Upright it is 32 wide and
     * 64 high: green top left, red top right, yellow bottom left, blue bottom right.
     */
    val SAMPLE: ByteArray = Base64.decode(
        "/9j/4QAkRXhpZgAATU0AKgAAAAgAAQESAAMAAAABAAYAAAAAAAAAAP/bAEMACAYGBwYFCAcHBwkJCAoMFA0MCwsMGRITDxQdGh8e" +
            "HRocHCAkLicgIiwjHBwoNyksMDE0NDQfJzk9ODI8LjM0Mv/bAEMBCQkJDAsMGA0NGDIhHCEyMjIyMjIyMjIyMjIyMjIyMjIyMjIy" +
            "MjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMv/AABEIACAAQAMBIgACEQEDEQH/xAAfAAABBQEBAQEBAQAAAAAAAAAAAQIDBAUG" +
            "BwgJCgv/xAC1EAACAQMDAgQDBQUEBAAAAX0BAgMABBEFEiExQQYTUWEHInEUMoGRoQgjQrHBFVLR8CQzYnKCCQoWFxgZGiUmJygp" +
            "KjQ1Njc4OTpDREVGR0hJSlNUVVZXWFlaY2RlZmdoaWpzdHV2d3h5eoOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6" +
            "wsPExcbHyMnK0tPU1dbX2Nna4eLj5OXm5+jp6vHy8/T19vf4+fr/xAAfAQADAQEBAQEBAQEBAAAAAAAAAQIDBAUGBwgJCgv/xAC1" +
            "EQACAQIEBAMEBwUEBAABAncAAQIDEQQFITEGEkFRB2FxEyIygQgUQpGhscEJIzNS8BVictEKFiQ04SXxFxgZGiYnKCkqNTY3ODk6" +
            "Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqCg4SFhoeIiYqSk5SVlpeYmZqio6Slpqeoqaqys7S1tre4ubrCw8TFxsfI" +
            "ycrS09TV1tfY2dri4+Tl5ufo6ery8/T19vf4+fr/2gAMAwEAAhEDEQA/AOLooor5k/cQooooA5Ciiiv6XP57CiiigD3miiiv5DPz" +
            "MKKKKAPTKKKK+YP3IKKKKAP/2Q==",
    )

    fun decodesUpright() {
        assertUpright(assertNotNull(decodePhoto(SAMPLE)))
    }

    suspend fun chatPictureAndViewerAreUpright() {
        val target = ChatTarget(botId = "b1")
        val files = ChatFiles(
            ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
                onChunk(SAMPLE, SAMPLE.size)
                Nadi2Result.Success("image/jpeg")
            }),
        )
        assertUpright(assertNotNull(files.thumbnail("art_rot6", target)).value)
        assertUpright(assertNotNull(files.image("art_rot6", target)).value)
    }

    private fun assertUpright(image: ImageBitmap) {
        val width = 32
        val height = 64
        assertEquals(width to height, image.width to image.height, "upright size")
        val pixels = IntArray(width * height)
        image.readPixels(pixels)
        fun at(x: Int, y: Int) = pixels[y * width + x]
        val inset = 4
        assertColour("top left", GREEN, at(inset, inset))
        assertColour("top right", RED, at(width - 1 - inset, inset))
        assertColour("bottom left", YELLOW, at(inset, height - 1 - inset))
        assertColour("bottom right", BLUE, at(width - 1 - inset, height - 1 - inset))
    }

    private fun assertColour(where: String, expected: Int, actual: Int) {
        val close = listOf(16, 8, 0).all { shift -> abs((expected shr shift and 0xff) - (actual shr shift and 0xff)) <= 24 }
        assertTrue(close, "$where: expected ${expected.toUInt().toString(16)}, got ${actual.toUInt().toString(16)}")
    }

    private const val RED = 0xFFFF0000.toInt()
    private const val GREEN = 0xFF00FF00.toInt()
    private const val BLUE = 0xFF0000FF.toInt()
    private const val YELLOW = 0xFFFFFF00.toInt()
}
