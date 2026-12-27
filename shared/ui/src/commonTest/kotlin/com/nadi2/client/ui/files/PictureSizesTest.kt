package com.nadi2.client.ui.files

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How large a message's only picture shows in the chat, with room for 288 points across. */
class PictureSizesTest {
    private fun place(width: Int, height: Int) = singlePlace(IntSize(width, height), 288.dp)

    @Test
    fun aSmallPictureShowsAtItsOwnSize() {
        assertEquals(SinglePlace(DpSize(64.dp, 64.dp), DpSize(64.dp, 64.dp)), place(64, 64))
        assertEquals(SinglePlace(DpSize(200.dp, 120.dp), DpSize(200.dp, 120.dp)), place(200, 120))
    }

    @Test
    fun aTinyOneKeepsItsSizeInATileThatCanBeTapped() =
        assertEquals(SinglePlace(DpSize(SMALLEST_TILE, SMALLEST_TILE), DpSize(16.dp, 16.dp)), place(16, 16))

    @Test
    fun oneALittleTooWideShrinksWhole() {
        val place = place(300, 120)
        assertEquals(288.dp, place.tile.width)
        assertTrue(abs(place.tile.height.value - 115.2f) < 0.1f, "${place.tile}")
        assertEquals(place.tile, place.picture)
    }

    @Test
    fun aLargePictureFillsItsTileAsBefore() {
        val photo = place(2400, 1600)
        assertNull(photo.picture)
        assertEquals(288.dp, photo.tile.width)
        assertTrue(abs(photo.tile.height.value - 192f) < 0.1f)
        // Between its tall and wide limits.
        assertEquals(160f, place(6000, 1000).tile.height.value, 0.1f)
        assertEquals(480f, place(1000, 6000).tile.height.value, 0.1f)
    }

    @Test
    fun noneIsEverEnlargedOrLargerThanItsRoom() {
        for (width in listOf(1, 16, 64, 287, 288, 289, 300, 500, 2000)) for (height in listOf(1, 20, 48, 120, 160, 161, 479, 481, 2000)) {
            val (tile, picture) = place(width, height)
            val drawn = picture ?: tile
            assertTrue(drawn.width.value <= width + 0.01f && drawn.height.value <= height + 0.01f, "$width by $height shows at $drawn")
            assertTrue(tile.width <= 288.dp && tile.height.value <= 480.01f && tile.width >= SMALLEST_TILE && tile.height >= SMALLEST_TILE, "$width by $height in $tile")
        }
    }

    @Test
    fun beforeItsSizeIsKnownItHasTheUsualTile() = assertEquals(SinglePlace(DpSize(288.dp, 216.dp)), singlePlace(null, 288.dp))
}
