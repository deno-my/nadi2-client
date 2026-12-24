package com.nadi2.client.ui.quotes

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString

/*
 * What a selection is sent as. The server looks a quoted passage up in its own rendering of the
 * message and drops one it cannot find, so a passage has to be the text the server shows. Where
 * the app draws something else, an annotation on the drawn text says what the server has there.
 */

/** Drawn text the server shows as the annotation's item, or not at all when that is empty. */
internal const val SHOWN_AS = "nadi2.shownAs"

/** Text the server shows before, and after, the drawn range, which does not have it. */
internal const val SHOWN_BEFORE = "nadi2.shownBefore"
internal const val SHOWN_AFTER = "nadi2.shownAfter"

/** Which text of the message this is: its part, then its place among that part's texts. */
private const val PLACE = "nadi2.place"

/** The part of the message being drawn, by its place among the message's parts. */
internal val LocalQuotePart = compositionLocalOf { 0 }

/** Text [index] of the message's part [part]. */
internal data class TextPlace(val part: Int, val index: Int)

/** [this] at its [place] in the message. Only text with a place can be quoted. */
internal fun AnnotatedString.placed(place: TextPlace?): AnnotatedString =
    if (place == null || isEmpty()) this else buildAnnotatedString {
        append(this@placed)
        addStringAnnotation(PLACE, "${place.part}:${place.index}", 0, this@placed.length)
    }

/** Which of the message's texts this is, or was selected from; null for one that cannot be quoted. */
internal fun AnnotatedString.placeInMessage(): String? = getStringAnnotations(PLACE, 0, length).firstOrNull()?.item

/** The drawn text as the server shows it. */
internal fun AnnotatedString.asServerShows(): String {
    val shownAs = getStringAnnotations(SHOWN_AS, 0, length).filter { it.end > it.start }.associateBy { it.start }
    val before = getStringAnnotations(SHOWN_BEFORE, 0, length).groupBy { it.start }
    val after = getStringAnnotations(SHOWN_AFTER, 0, length).groupBy { it.end }
    if (shownAs.isEmpty() && before.isEmpty() && after.isEmpty()) return text
    val out = StringBuilder(length)
    var i = 0
    while (i < length) {
        before[i]?.forEach { out.append(it.item) }
        val shown = shownAs[i]
        val end = shown?.end ?: (i + 1)
        if (shown != null) out.append(shown.item) else out.append(text[i])
        for (at in i + 1..end) after[at]?.forEach { out.append(it.item) }
        i = end
    }
    return out.toString()
}

/**
 * The passages to quote for the [selected] texts, one for each part of the message they are from:
 * the server looks for a passage inside one part. [textsOf] gives all the texts of a part as the
 * server shows them, for what lies inside the selection but is drawn as a picture. Empty when
 * nothing selected is text the server can find, such as a notice's.
 */
internal fun passagesOf(selected: List<AnnotatedString>, textsOf: (part: Int) -> List<String>): List<String> {
    val byPart = LinkedHashMap<Int, MutableMap<Int, String>>()
    for (text in selected) {
        val (part, index) = text.getStringAnnotations(PLACE, 0, text.length).firstOrNull()?.item?.split(':')?.map { it.toInt() } ?: continue
        byPart.getOrPut(part) { HashMap() }[index] = text.asServerShows()
    }
    return byPart.mapNotNull { (part, texts) ->
        val all = if (texts.size > 1) textsOf(part) else emptyList()
        (texts.keys.min()..texts.keys.max()).mapNotNull { texts[it] ?: all.getOrNull(it) }.joinToString("\n").trim().ifEmpty { null }
    }
}

/** The drawn text without the spaces that only pad it, as inline code's do. */
internal fun AnnotatedString.withoutPadding(): String {
    val padding = getStringAnnotations(SHOWN_AS, 0, length).filter { it.item.isEmpty() && text.substring(it.start, it.end).isBlank() }
    return if (padding.isEmpty()) text else text.filterIndexed { i, _ -> padding.none { i >= it.start && i < it.end } }
}
