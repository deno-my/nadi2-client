package com.nadi2.client.data.calls

import com.nadi2.client.data.thread.LiveRun

/**
 * What of the bot's replies is still to be said aloud. A call speaks each sentence as soon as it is
 * written, and once the reply is saved only what is left of it.
 */
class ReplySpeech {
    /** What was said of the text a run writes now. The next text of the run starts anew. */
    private class Said {
        val sentences = ArrayList<String>()
        var chars = 0

        /** The rest waits for the saved reply. */
        var held = false
    }

    private val runs = HashMap<String, Said>()

    /** The sentences of [run] that were finished since the last time; empty when there are none. */
    fun take(run: LiveRun): String {
        // Only text that the person will also read. Anything else can still be changed or taken back.
        if (!run.shown || run.text.isBlank()) return ""
        val said = runs.getOrPut(run.runId) { Said() }
        if (said.held) return ""
        val written = finishedSentences(run)
        val keys = written.map { it.key }
        val same = keys.zip(said.sentences).takeWhile { (now, before) -> now == before }.size
        // Written again from the start and not yet as far as it was.
        if (same == keys.size) return ""
        if (same < said.sentences.size) {
            said.sentences.clear()
            said.sentences += keys.take(same)
        }
        var end = same
        for (sentence in written.drop(same)) {
            if (sentence.fence || said.chars + sentence.length > MOST_CHARS) {
                said.held = true
                break
            }
            said.chars += sentence.length
            said.sentences += sentence.key
            end++
        }
        return if (end == same) "" else run.text.substring(written[same].from, written[end - 1].to)
    }

    /** What is left to say of [text], a message that [runId] wrote. */
    fun finish(runId: String, text: String): String {
        val said = runs.remove(runId)?.sentences.orEmpty()
        val sentences = sentencesOf(text)
        var next = 0
        var missed = 0
        for (key in said) {
            // It can be worded a little differently, or have a line in between, but the order stays.
            val at = (next..minOf(next + missed + 1, sentences.lastIndex)).firstOrNull { sentences[it].key == key }
            if (at == null) missed++ else {
                next = at + 1
                missed = 0
            }
        }
        return if (next == sentences.size) "" else text.substring(sentences[next].from).trim()
    }

    /** Saying a part of [runId]'s reply failed: the whole of it is said once it is saved. */
    fun forget(runId: String) {
        runs[runId] = Said().also { it.held = true }
    }

    private fun finishedSentences(run: LiveRun): List<Sentence> {
        val all = sentencesOf(run.text)
        // More can be added to the last one, unless the bot went on to a tool after it.
        return if (run.textAtStep >= run.text.trimEnd().length) all else all.dropLast(1)
    }

    private companion object {
        /** How much of one text is said before it is saved. */
        const val MOST_CHARS = 300
    }
}

/** A sentence of a text, from [from] up to [to]. [key] is how it is known again when it is formatted differently. */
internal class Sentence(val from: Int, val to: Int, val key: String, val fence: Boolean) {
    val length: Int get() = to - from
}

/** The sentences and lines of [text], without those that have no letter or digit. */
internal fun sentencesOf(text: String): List<Sentence> = buildList {
    var from = 0
    fun end(to: Int) {
        val part = text.substring(from, to)
        val start = from + (part.length - part.trimStart().length)
        val stop = from + part.trimEnd().length
        val key = part.filter { it.isLetterOrDigit() }.lowercase()
        // The number of a list goes with its line.
        if (key.isNotEmpty() && key.all { it.isDigit() } && to < text.length && text[to - 1] != '\n') return
        if (key.isNotEmpty() || "```" in part) add(Sentence(start, stop, key, "```" in part))
        from = to
    }
    var at = 0
    while (at < text.length) {
        val char = text[at++]
        if (char == '\n' || char in WIDE_ENDS) {
            end(at)
        } else if (char in ENDS) {
            val stop = at - 1
            while (at < text.length && text[at] in AFTER_END) at++
            if (at < text.length && text[at].isWhitespace() && !(char == '.' && isShortened(text.substring(from, stop)))) end(at)
        }
    }
    if (from < text.length) end(text.length)
}

/** The point after [text] belongs to its last word, as in "e.g." and "Dr.", and does not end the sentence. */
private fun isShortened(text: String): Boolean {
    val word = text.takeLastWhile { !it.isWhitespace() }.trimStart { !it.isLetterOrDigit() }.lowercase()
    return word.length == 1 && word[0].isLetter() || word in TITLES || word.length <= 5 && word.contains('.') && word.all { it == '.' || it.isLetter() }
}

private val TITLES = setOf("mr", "mrs", "ms", "dr", "prof", "vs")
private const val ENDS = ".!?…"
private const val WIDE_ENDS = "。！？"
private const val AFTER_END = ".!?…\"'”’)]*_"
