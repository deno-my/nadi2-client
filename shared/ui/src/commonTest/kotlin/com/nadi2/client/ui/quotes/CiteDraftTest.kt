package com.nadi2.client.ui.quotes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CiteDraftTest {
    private val jetties = Passage("Start at the Clan Jetties at 8 AM.", "m1")
    private val lunch = Passage("Nasi kandar at Line Clear on Penang Road.", "m1")

    /** What a text field does on Backspace: the character before the caret goes, or the selection. */
    private fun backspace(value: DraftText): DraftText {
        val lo = minOf(value.selectionStart, value.selectionEnd)
        val hi = maxOf(value.selectionStart, value.selectionEnd)
        return if (lo != hi) DraftText(value.text.removeRange(lo, hi), lo)
        else if (lo == 0) value
        else DraftText(value.text.removeRange(lo - 1, lo), lo - 1)
    }

    private fun type(draft: CiteDraft, value: DraftText, typed: String): DraftText? {
        val at = value.cursor
        val proposed = DraftText(value.text.substring(0, at) + typed + value.text.substring(at), at + typed.length)
        return draft.filter(value.text, proposed)
    }

    @Test
    fun insertPutsTheChipAtTheCaretWithSpacesAndTheCaretAfterIt() {
        val draft = CiteDraft()
        val value = draft.insert(DraftText("Hi", 2), jetties)!!
        assertEquals(4, value.text.length) // "Hi" + " " + chip
        assertEquals("Hi ", value.text.substring(0, 3))
        assertTrue(isChipChar(value.text[3]))
        assertEquals(4, value.cursor)
        // At the start of a word no space is added.
        val front = draft.insert(DraftText("Hi", 0), lunch)!!
        assertEquals(3, front.text.length)
        assertEquals(1, front.cursor)
    }

    @Test
    fun insertInTheMiddleSplitsAnAnswer() {
        val draft = CiteDraft()
        var value = draft.insert(DraftText("", 0), jetties)!!
        value = type(draft, value, "one two")!!
        // Caret between "one" and " two".
        value = draft.insert(value.copy(selectionStart = value.text.indexOf(" two"), selectionEnd = value.text.indexOf(" two")), lunch)!!
        val sent = draft.serialise(value.text)
        assertEquals(listOf("one", "two"), sent.quotes.map { it.comment })
        assertEquals(listOf(jetties.text, lunch.text), sent.quotes.map { it.text })
    }

    @Test
    fun serialiseGivesLeadingTextThenEachChipInTextOrder() {
        val draft = CiteDraft()
        var value = DraftText("About lunch:", 12)
        value = draft.insert(value, lunch)!!
        value = type(draft, value, "Is there somewhere quieter?")!!
        // Now cite the earlier passage before the lunch chip: text order wins over picking order.
        val chipAt = value.text.indexOfFirst(::isChipChar)
        value = draft.insert(DraftText(value.text, chipAt), jetties)!!
        value = type(draft, value, "Can we make it 9?")!!
        val sent = draft.serialise(value.text)
        assertEquals("About lunch:", sent.text)
        assertEquals(listOf(jetties.text, lunch.text), sent.quotes.map { it.text })
        assertEquals(listOf("Can we make it 9?", "Is there somewhere quieter?"), sent.quotes.map { it.comment })
    }

    @Test
    fun noChipsIsPlainText() {
        val sent = CiteDraft().serialise("  just text ")
        assertEquals(CitedMessage("just text", emptyList()), sent)
    }

    @Test
    fun oneBackspaceRightAfterAChipRemovesTheWholeChip() {
        val draft = CiteDraft()
        var value = draft.insert(DraftText("", 0), jetties)!!
        value = type(draft, value, "x")!!
        value = backspace(value) // x: the caret is now right after the chip
        value = draft.filter(value.text, backspace(value))!! // one Backspace: the whole chip
        assertEquals(0, draft.chipCount(value.text))
        assertEquals(emptyList(), draft.serialise(value.text).quotes)
    }

    @Test
    fun removeKeepsTheAnswer() {
        val draft = CiteDraft()
        var value = DraftText("Hello", 5)
        value = draft.insert(value, jetties)!!
        value = type(draft, value, "answer")!!
        val removed = draft.remove(value, value.text.indexOfFirst(::isChipChar))
        assertEquals("Hello answer", removed.text)
        assertEquals("Hello answer".length, removed.cursor)
    }

    @Test
    fun selectAllAndDeleteEmptiesTheDraft() {
        val draft = CiteDraft()
        var value = draft.insert(DraftText("", 0), jetties)!!
        value = draft.insert(type(draft, value, "a")!!, lunch)!!
        val cleared = draft.filter(value.text, backspace(value.copy(selectionStart = 0, selectionEnd = value.text.length)))!!
        assertEquals("", cleared.text)
        assertEquals(CitedMessage("", emptyList()), draft.serialise(cleared.text))
    }

    @Test
    fun cutAndPasteMovesAChipAndUndoBringsItBack() {
        val draft = CiteDraft()
        var value = draft.insert(DraftText("ab", 1), jetties)!!
        val chip = value.text.first(::isChipChar)
        val without = value.text.replace(chip.toString(), "")
        // Pasting it back at the end keeps the passage: the draft still knows the character.
        val pasted = draft.filter(without, DraftText(without + chip, without.length + 1))!!
        assertEquals(jetties.text, draft.serialise(pasted.text).quotes.single().text)
    }

    @Test
    fun pastedUnknownOrDuplicatedChipCharactersAreDropped() {
        val draft = CiteDraft()
        val value = draft.insert(DraftText("", 0), jetties)!!
        val chip = value.text.first(::isChipChar)
        val proposed = DraftText(value.text + "x\uF000y$chip", value.text.length + 4)
        val cleaned = draft.filter(value.text, proposed)!!
        assertEquals(value.text + "xy", cleaned.text)
        assertEquals(value.text.length + 2, cleaned.cursor)
    }

    @Test
    fun anImeReplacingTheChipsNeighbourLeavesTheChip() {
        // Autocorrect replaces the word after the chip: "teh" becomes "the".
        val draft = CiteDraft()
        var value = draft.insert(DraftText("", 0), jetties)!!
        value = type(draft, value, "teh")!!
        val start = value.text.length - 3
        val fixed = draft.filter(value.text, DraftText(value.text.replaceRange(start, value.text.length, "the "), start + 4))!!
        assertEquals("the", draft.serialise(fixed.text).quotes.single().comment)
    }

    @Test
    fun answersStopAt500Characters() {
        val draft = CiteDraft()
        var value = draft.insert(DraftText("", 0), jetties)!!
        value = type(draft, value, "a".repeat(ANSWER_LIMIT))!!
        assertEquals(ANSWER_LIMIT, draft.spans(value.text).single().answerLength)
        assertNull(type(draft, value, "b"), "typing past 500 is refused")
        assertNull(type(draft, value.copy(selectionStart = 2, selectionEnd = 2), "a long paste"), "pasting past 500 is refused")
        // Deleting is allowed, and typing again up to the limit.
        val shorter = backspace(value)
        assertNotNull(type(draft, shorter, "c"))
    }

    @Test
    fun theLimitIsPerAnswerAndNotForLeadingText() {
        val draft = CiteDraft()
        val lead = "x".repeat(800)
        var value = draft.insert(DraftText(lead, lead.length), jetties)!!
        value = type(draft, value, "short")!!
        assertEquals(lead, draft.serialise(value.text).text)
        assertNotNull(type(draft, value.copy(selectionStart = 0, selectionEnd = 0), "more lead"))
    }

    @Test
    fun spanAtFindsTheAnswerUnderTheCaret() {
        val draft = CiteDraft()
        var value = draft.insert(DraftText("lead", 4), jetties)!!
        value = type(draft, value, "first")!!
        value = draft.insert(value, lunch)!!
        value = type(draft, value, "second")!!
        assertNull(draft.spanAt(value.text, 2))
        assertEquals(jetties, draft.passage(draft.spanAt(value.text, value.text.indexOf("first") + 2)!!.chip))
        assertEquals(lunch, draft.passage(draft.spanAt(value.text, value.text.length)!!.chip))
    }

    @Test
    fun atMostTenChips() {
        val draft = CiteDraft()
        var value = DraftText("", 0)
        repeat(MAX_CITES) { value = draft.insert(value, Passage("p$it"))!! }
        assertNull(draft.insert(value, Passage("eleventh")))
    }

    @Test
    fun copyingGivesOtherAppsThePassagesAsQuotes() {
        val draft = CiteDraft()
        var value = draft.insert(DraftText("Two things.", 11), Passage("One line\nand another", "m1"))!!
        value = type(draft, value, "At 9?")!!
        value = draft.insert(value, lunch)!!
        assertEquals("Two things.\n\n> One line\n> and another\n\nAt 9?\n\n> ${lunch.text}", draft.copied(value.text))
        assertEquals("plain", draft.copied("plain"))
        assertEquals("Two things. At 9? ", draft.withoutChips(value.text))
    }
}
