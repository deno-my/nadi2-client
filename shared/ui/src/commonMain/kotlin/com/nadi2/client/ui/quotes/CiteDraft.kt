package com.nadi2.client.ui.quotes

import com.nadi2.client.data.thread.QuotedPassage
import com.nadi2.client.data.thread.asMarkdownQuote

/*
 * Quoted passages as chips inside the composer's text.
 *
 * The field's text is plain text in which each chip is ONE character from Unicode's private use
 * area (U+E000 to U+F8FF). The character is the chip's identity: [CiteDraft] maps it to its
 * passage. Because a chip is a single character, the text field itself already moves the caret
 * over it as one unit, deletes it with one Backspace, selects it, cuts and pastes it and undoes
 * its removal, on every platform and with every keyboard, without any chip-specific key handling.
 * What [CiteDraft.filter] adds on top is only the rules: unknown or duplicated chip characters
 * are dropped (pasted from elsewhere), and an answer may not grow past [ANSWER_LIMIT].
 */

/** The longest answer to one passage, as the server takes it (`comment`, 500 characters). */
const val ANSWER_LIMIT: Int = 500

/** From this answer length the composer shows a counter. */
const val ANSWER_COUNTER_FROM: Int = 450

/** The most passages in one message (`MAX_REPLY_QUOTES` on the server). */
const val MAX_CITES: Int = 10

/** A cited passage: the text picked in a message, and where it came from. */
data class Passage(
    val text: String,
    val messageId: String = "",
    /** Shown over the passage in the chip's popover, such as "Travel planner, 9:41 AM". */
    val source: String = "",
)

/** The draft as it is sent: the text before the first chip, then each passage with what was typed after its chip. */
data class CitedMessage(val text: String, val quotes: List<QuotedPassage>)

/** The field's text and selection, independent of Compose so the rules can be tested alone. */
data class DraftText(val text: String, val selectionStart: Int, val selectionEnd: Int = selectionStart) {
    val cursor: Int get() = maxOf(selectionStart, selectionEnd)
}

/** Where a chip sits and the range of its answer: from after the chip up to the next chip or the end. */
data class ChipSpan(val chip: Char, val index: Int, val answerStart: Int, val answerEnd: Int) {
    val answerLength: Int get() = answerEnd - answerStart
}

fun isChipChar(c: Char): Boolean = c in CHIP_FIRST..CHIP_LAST

private const val CHIP_FIRST = '\uE000'
private const val CHIP_LAST = '\uF8FF'

/**
 * The passages a draft has cited. It only grows: a chip removed by Backspace or Cut keeps its
 * passage here, so Undo or Paste brings the chip back whole.
 */
class CiteDraft {
    private val passages = LinkedHashMap<Char, Passage>()
    private var next = CHIP_FIRST

    fun passage(chip: Char): Passage? = passages[chip]

    /** The chips in [text], in text order, each with its answer's range. */
    fun spans(text: CharSequence): List<ChipSpan> {
        val chips = ArrayList<Int>()
        for (i in text.indices) if (isChipChar(text[i]) && text[i] in passages) chips += i
        return chips.mapIndexed { n, i ->
            ChipSpan(text[i], i, i + 1, if (n + 1 < chips.size) chips[n + 1] else text.length)
        }
    }

    fun chipCount(text: CharSequence): Int = spans(text).size

    /** The chip whose answer holds [cursor], if any. */
    fun spanAt(text: CharSequence, cursor: Int): ChipSpan? =
        spans(text).lastOrNull { cursor >= it.answerStart && cursor <= it.answerEnd }

    /**
     * Puts a chip for [passage] at the caret (after a selection, which is kept), with a space
     * before it when a word would otherwise touch it, so a line can break there. No space goes
     * after it: the chip draws its own gap, and the caret sits right after it, where its answer
     * is typed and one Backspace removes it. Null when the draft already has [MAX_CITES] chips.
     */
    fun insert(current: DraftText, passage: Passage): DraftText? {
        if (chipCount(current.text) >= MAX_CITES) return null
        val chip = next
        require(chip <= CHIP_LAST) { "Out of chip characters" }
        next = chip + 1
        passages[chip] = passage
        val at = current.cursor
        val text = current.text
        val before = if (at > 0 && !text[at - 1].isWhitespace()) " " else ""
        val result = text.substring(0, at) + before + chip + text.substring(at)
        return DraftText(result, at + before.length + 1)
    }

    /** The text with the chip at [index] taken out; its answer stays where it was. */
    fun remove(current: DraftText, index: Int): DraftText {
        val text = current.text
        if (index !in text.indices || !isChipChar(text[index])) return current
        fun shift(p: Int) = if (p > index) p - 1 else p
        return DraftText(text.removeRange(index, index + 1), shift(current.selectionStart), shift(current.selectionEnd))
    }

    /**
     * Applies the draft's rules to an edit of [original] that produced [proposed]: chip
     * characters this draft does not know, and second copies of a chip, are dropped; an edit that
     * makes any answer longer than [ANSWER_LIMIT] is refused (null). Answers already over the
     * limit (they cannot be, but a draft could be restored that way) may still shrink.
     */
    fun filter(original: CharSequence, proposed: DraftText): DraftText? {
        val cleaned = dropStrayChips(proposed)
        val before = spans(original).associate { it.chip to it.answerLength }
        for (span in spans(cleaned.text)) {
            if (span.answerLength > ANSWER_LIMIT && span.answerLength > (before[span.chip] ?: 0)) return null
        }
        return cleaned
    }

    private fun dropStrayChips(value: DraftText): DraftText {
        val text = value.text
        if (text.none(::isChipChar)) return value
        val seen = HashSet<Char>()
        val out = StringBuilder(text.length)
        var start = value.selectionStart
        var end = value.selectionEnd
        for (i in text.indices) {
            val c = text[i]
            val keep = !isChipChar(c) || (c in passages && seen.add(c))
            if (keep) {
                out.append(c)
            } else {
                if (i < value.selectionStart) start--
                if (i < value.selectionEnd) end--
            }
        }
        return DraftText(out.toString(), start, end)
    }

    /** The draft as it is sent: text before the first chip, then each chip with its trimmed answer. */
    fun serialise(text: CharSequence): CitedMessage {
        val spans = spans(text)
        val lead = if (spans.isEmpty()) text.toString() else text.substring(0, spans.first().index)
        return CitedMessage(
            text = lead.withoutStrayChips().trim(),
            quotes = spans.map {
                val passage = passages.getValue(it.chip)
                QuotedPassage(passage.messageId, passage.text, text.substring(it.answerStart, it.answerEnd).trim().ifEmpty { null })
            },
        )
    }

    /** [text] with the chips taken out and everything typed left in place. */
    fun withoutChips(text: CharSequence): String = text.toString().withoutStrayChips()

    /** What copying [text] takes to another app: each passage as a Markdown quote on lines of its own. */
    fun copied(text: CharSequence): String {
        val spans = spans(text)
        if (spans.isEmpty()) return text.toString().withoutStrayChips()
        val lead = text.substring(0, spans.first().index).trimEnd()
        return (listOf(lead) + spans.flatMap { listOf(passages.getValue(it.chip).text.asMarkdownQuote(), text.substring(it.answerStart, it.answerEnd).trim()) })
            .filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    private fun String.withoutStrayChips(): String = filterNot(::isChipChar)
}
