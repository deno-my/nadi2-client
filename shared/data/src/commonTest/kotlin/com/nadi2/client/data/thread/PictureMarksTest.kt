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

    private fun three() = PictureMarks().plus(PictureMark.Pin(at(0.1f, 0.1f))).plus(PictureMark.Pin(at(0.2f, 0.2f))).plus(PictureMark.Pin(at(0.3f, 0.3f)))
        .withNote(0, "One").withNote(1, "Two").withNote(2, "Three")

    @Test
    fun anyMarkCanBeDeletedAndTheOthersKeepTheirNotes() {
        val marks = three()
        assertEquals("1. Two\n2. Three", marks.without(marks.all[0].key).message())
        assertEquals("1. One\n2. Three", marks.without(marks.all[1].key).message())
        assertEquals("1. One\n2. Two", marks.without(marks.all[2].key).message())
        assertEquals(listOf(at(0.1f, 0.1f), at(0.3f, 0.3f)), marks.without(marks.all[1].key).all.map { it.mark.anchor })

        val only = PictureMarks().plus(PictureMark.Pin(at(0.1f, 0.1f)))
        assertTrue(only.without(only.all.single().key).isEmpty)
        assertEquals(marks, marks.without(MarkKey()), "a mark that is gone")
    }

    @Test
    fun aMarkKeepsItsKeyWhileItsNoteAndNumberChange() {
        val marks = three()
        val (first, second, third) = marks.all.map { it.key }
        assertEquals(3, setOf(first, second, third).size)
        val fewer = marks.without(first)
        assertEquals(listOf(second, third), fewer.all.map { it.key })
        assertEquals("1. Two\n2. Last", fewer.withNote(third, "Last").message())
        assertEquals(fewer, fewer.withNote(first, "Late"), "a note of a mark that is gone")
        assertFalse(fewer.undone().plus(PictureMark.Pin(at(0.3f, 0.3f))).all.any { it.key === third }, "a new mark is another one")
    }

    @Test
    fun theKeyIsNoPartOfWhatIsSent() {
        assertEquals(three(), three())
        assertEquals("""[{"kind":"pin","at":[0.5,0.5]}]""", PictureMarks().plus(PictureMark.Pin(at(0.5f, 0.5f))).json().toString())
    }

    @Test
    fun deletingFromAFullPictureMakesRoom() {
        var marks = PictureMarks()
        repeat(PictureMarks.MAX) { marks = marks.plus(PictureMark.Pin(at(0.5f, 0.5f))) }
        val fewer = marks.without(marks.all[7].key)
        assertEquals(19, fewer.all.size, "only one of the equal marks goes")
        assertFalse(fewer.full)
        assertTrue(fewer.plus(PictureMark.Pin(at(0.1f, 0.1f))).full)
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
