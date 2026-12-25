package com.nadi2.client.data.thread

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PictureMarksTest {
    private fun at(x: Float, y: Float) = MarkPoint(x, y)

    @Test
    fun aPlaceStaysInsideThePicture() {
        assertEquals(at(0.5f, 0.25f), MarkPoint.at(100f, 50f, 200f, 200f))
        assertEquals(at(0f, 1f), MarkPoint.at(-5f, 900f, 200f, 200f))
        assertEquals(at(1f, 0f), MarkPoint.at(3f, 0f, 0f, 0f))
    }

    @Test
    fun aLineTakesPointsThatAddToIt() {
        var line = PictureMark.begin(MarkTool.DRAW, at(0.1f, 0.1f))
        assertNull(line.finished(), "a tap is no line")
        line = line.extended(at(0.101f, 0.101f))
        assertEquals(1, (line as PictureMark.Line).points.size)
        line = line.extended(at(0.2f, 0.1f))
        assertEquals(line, line.finished())
        assertEquals(at(0.1f, 0.1f), line.anchor)

        var long: PictureMark = PictureMark.begin(MarkTool.DRAW, at(0f, 0f))
        repeat(700) { long = long.extended(at(if (it % 2 == 0) 0.5f else 0f, 0.5f)) }
        assertEquals(PictureMark.MAX_POINTS, (long as PictureMark.Line).points.size)
    }

    @Test
    fun aBoxIsTheSameFromEveryCorner() {
        val box = PictureMark.begin(MarkTool.BOX, at(0.8f, 0.7f)).extended(at(0.2f, 0.3f)) as PictureMark.Box
        assertEquals(at(0.2f, 0.3f), box.start)
        assertEquals(at(0.8f, 0.3f), box.anchor)
        assertEquals(at(0.8f, 0.7f), box.end)
        assertEquals(box, box.finished())
        assertNull(PictureMark.Box(at(0.2f, 0.2f), at(0.9f, 0.205f)).finished(), "a flat one was a line")
    }

    @Test
    fun aPinStaysWhereItWasPut() {
        val pin = PictureMark.begin(MarkTool.PIN, at(0.3f, 0.3f))
        assertEquals(pin, pin.extended(at(0.9f, 0.9f)).finished())
    }

    @Test
    fun theNotesMakeTheMessageUnderTheirNumbers() {
        val marks = PictureMarks().plus(PictureMark.Pin(at(0.1f, 0.1f))).plus(PictureMark.Pin(at(0.2f, 0.2f))).plus(PictureMark.Pin(at(0.3f, 0.3f)))
        assertFalse(marks.noted)
        val noted = marks.withNote(0, " Shorter title ").withNote(2, "x".repeat(600))
        assertTrue(noted.noted)
        assertEquals("1. Shorter title\n3. ${"x".repeat(500)}", noted.message())
        assertEquals("1. Shorter title", noted.undone().message())
        assertTrue(noted.undone().undone().undone().undone().isEmpty)
    }

    @Test
    fun aPictureTakesTwentyMarks() {
        var marks = PictureMarks()
        repeat(25) { marks = marks.plus(PictureMark.Pin(at(0.5f, 0.5f))) }
        assertEquals(20, marks.all.size)
        assertTrue(marks.full)
    }

    @Test
    fun aGifCannotBeMarked() {
        assertTrue(canMark("image/png"))
        assertFalse(canMark("image/gif"))
        assertFalse(canMark("application/pdf"))
    }
}
