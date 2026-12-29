package com.nadi2.client.data.point

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Which of the things at a place is picked, as in the earlier desktop app. */
class PointRuleTest {
    private val window = ScreenBox(100, 100, 1000, 800)
    private val place = ScreenPlace(200.0, 200.0)

    private fun thing(role: String, text: String, width: Int, height: Int, x: Int = 190, y: Int = 190) = PointedElement(role, name = text, box = ScreenBox(x, y, width, height))

    private fun pick(vararg elements: PointedElement, title: String = "Shop costs", page: Pair<String, String>? = null) =
        pickAt(PointedAt(7, "Numbers", title, window, elements.toList(), page?.first, page?.second), place)

    @Test
    fun aWordInARowPicksTheRow() {
        val pick = pick(thing("AXStaticText", "RM 640", 60, 20), thing("AXRow", "Electricity RM 640", 700, 40), thing("AXTable", "", 900, 700, 110, 110))
        assertEquals(PointRole.ROW to ScreenBox(190, 190, 700, 40), pick.source.role to pick.box)
        assertEquals("Electricity RM 640", pick.source.text)
    }

    @Test
    fun aCellIsPickedWithItsRowAroundIt() {
        val pick = pick(thing("AXStaticText", "RM 640", 60, 20), thing("AXCell", "", 100, 30), thing("AXRow", "Electricity RM 640", 700, 40))
        assertEquals(PointRole.CELL, pick.source.role)
        assertEquals("RM 640" to "Electricity RM 640", pick.source.text to pick.source.context, "a cell without words has those in it")
    }

    @Test
    fun wordsInAParagraphPickAllOfIt() {
        val pick = pick(thing("AXStaticText", "due", 30, 20), thing("paragraph", "The rent is due.", 600, 60), thing("AXGroup", "", 700, 500))
        assertEquals(PointRole.PARAGRAPH to "The rent is due.", pick.source.role to pick.source.text)
    }

    @Test
    fun aTextInAPaneIsPickedByItself() {
        val pick = pick(thing("AXStaticText", "Total", 60, 20), thing("AXRow", "All of the page", 900, 700, 110, 110))
        assertEquals(PointRole.TEXT to "Total", pick.source.role to pick.source.text)
        assertNull(pick.source.context, "a row as big as the window says nothing of the text")
    }

    @Test
    fun withoutWordsItIsAnAreaToLookAt() {
        val pane = pick(thing("AXImage", "", 300, 200), thing("AXGroup", "Chart", 500, 400))
        assertEquals(PointRole.REGION to ScreenBox(190, 190, 300, 200), pane.source.role to pane.box)
        assertNull(pane.source.text)
        assertEquals("Shop costs" to window, pick().let { it.source.label to it.box })
        val whole = pick(thing("AXWebArea", "", 1000, 800, 100, 100))
        assertEquals(window, whole.box, "all of the window is not a part of it")
    }

    @Test
    fun aPictureSaysWhichWindowItIsOf() {
        val wanted = PointPick(PointSource("Numbers", PointRole.REGION, "Shelf"), ScreenBox(0, 0, 90, 60), 7)
        val picture = PointPicture(ByteArray(3), 180, 120)
        fun of(taken: PointTaken.Picture, marked: Boolean = true) = picturePick(wanted.copy(marked = marked), taken, PointWords("Kawasan", "Skrin"))
        val one = of(PointTaken.Picture(picture, "Safari", 9, "Shop costs", "Costs", "https://example.com/costs"))
        assertEquals(PointSource("Safari", PointRole.REGION, "Kawasan", windowTitle = "Shop costs", pageTitle = "Costs", pageUrl = "https://example.com/costs", picture = picture), one.source.copy(windowTitle = "Shop costs"))
        assertEquals(Triple(wanted.box, 9L, true), Triple(one.box, one.processId, one.marked))
        assertEquals("December", of(PointTaken.Picture(picture, "Numbers", 7, "December")).source.windowTitle)
        val several = of(PointTaken.Picture(picture, null, null))
        assertEquals(PointSource("Skrin", PointRole.REGION, "Kawasan", picture = picture) to null, several.source to several.processId)
        assertEquals("Shelf", of(PointTaken.Picture(picture, "Numbers", 7, ""), marked = false).source.label)
        assertEquals("Kawasan", of(PointTaken.Picture(picture, "Numbers", 7), marked = false).source.label, "with another window in it")
        val long = of(PointTaken.Picture(picture, "N".repeat(100), 7, "t".repeat(300), "p".repeat(300), "https://example.com/" + "u".repeat(2_048))).source
        assertEquals(listOf(80, 200, 200, null), listOf(long.app.length, long.windowTitle?.length, long.pageTitle?.length, long.pageUrl?.length), "within the server's limits")
    }

    @Test
    fun whatIsOutsideTheWindowIsCutOff() {
        val pick = pick(PointedElement("AXCell", "Rent", box = ScreenBox(50, 190, 200, 30)))
        assertEquals(ScreenBox(100, 190, 150, 30), pick.box)
    }

    @Test
    fun theTitleIsLeftOutWhereItSaysNothingNew() {
        fun title(title: String, page: Pair<String, String>?) = pick(thing("AXCell", "Rent", 100, 30), title = title, page = page).source.windowTitle
        assertEquals("Shop costs", title("Shop costs", null))
        assertNull(title("Numbers", null))
        assertNull(title("Rent, Safari", "Rent" to "https://example.com"))
    }

    @Test
    fun longTextsAreCutToWhatTheServerTakes() {
        val long = "word ".repeat(2_000)
        val source = pick(thing("AXCell", long, 100, 30), thing("AXRow", "x$long", 700, 40)).source
        assertEquals(4_000 to 2_000, source.text?.length to source.context?.length)
        assertTrue(source.label.length <= 160 && source.label.endsWith("word\u2026"))
        assertEquals("word word word word\u2026", source.shownLabel)
        assertEquals("Rent", pick(thing("AXCell", "Rent", 100, 30)).source.shownLabel)
        val smiles = pick(thing("AXCell", "a" + "\uD83D\uDE00".repeat(3_000), 100, 30)).source.text!!
        assertTrue(!smiles.last().isHighSurrogate(), "no half of a character")
        val page = pick(thing("AXCell", "Rent", 100, 30), title = "x$long", page = long to "https://example.com/" + "a".repeat(2_029)).source
        assertEquals(Triple(200, 200, null), Triple(page.windowTitle?.length, page.pageTitle?.length, page.pageUrl), "half an address leads nowhere")
    }

    @Test
    fun aPickSaysNothingOfTheScreenInALog() {
        val question = PointQuestion(PointBot("a", "Shop helper", "s"), listOf(pick(thing("AXCell", "Rent", 100, 30), page = "Bank" to "https://example.com")))
        for (text in listOf("Rent", "Shop costs", "Bank", "example.com")) assertTrue(text !in question.toString(), text)
    }

    @Test
    fun theKindsHaveTheSystemsNames() {
        val roles = mapOf(
            "AXRow" to PointRole.ROW, "tree_item" to PointRole.ROW, "AXCell" to PointRole.CELL, "column-header" to PointRole.CELL, "list item" to PointRole.MESSAGE, "AXHeading" to PointRole.HEADING,
            "AXLink" to PointRole.LINK, "AXButton" to PointRole.CONTROL, "AXMenuItem" to PointRole.CONTROL, "AXTextArea" to PointRole.PARAGRAPH, "AXImage" to PointRole.IMAGE, "AXTable" to PointRole.TEXT,
        )
        for ((role, kind) in roles) assertEquals(kind, pointRole(role), role)
    }
}
