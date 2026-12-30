package com.nadi2.client.data.thread

/** What a bot is named by with `@`. One without a name goes by "Bot". */
val ChatMember.mentionName: String get() = name.trim().ifEmpty { "Bot" }

/**
 * The word that names every bot of a group with `@`. The server reads it in the message's text, in
 * any language of the app, so it is always this one and no bot goes with it.
 */
const val EVERYONE = "everyone"

/** A bot picked with `@`: its `@Name` stands in the message box's text from [start] to [end]. */
data class BotTag(val start: Int, val end: Int, val bot: ChatMember)

/**
 * These tags of the text [before] in the text [now], with the caret at [caret] when nothing is
 * selected. A tag the edit reached into is gone, also when the same name is typed again: which bot
 * was meant is known only from the pick, as two bots can share a name.
 */
fun List<BotTag>.after(before: CharSequence, now: CharSequence, caret: Int? = null): List<BotTag> {
    if (isEmpty() || before.contentEquals(now)) return this
    val (start, end) = changed(before, now, caret)
    return moved(start, end, now.length - before.length, now)
}

/** These tags once [bot] was picked in place of [from] until [to] of the text they stand in, which made it [now]. */
fun List<BotTag>.picking(bot: ChatMember, from: Int, to: Int, before: CharSequence, now: CharSequence): List<BotTag> =
    (moved(from, to, now.length - before.length, now) + BotTag(from, from + bot.mentionName.length + 1, bot)).sortedBy { it.start }

private fun List<BotTag>.moved(start: Int, end: Int, by: Int, now: CharSequence): List<BotTag> = mapNotNull { tag ->
    when {
        tag.end <= start -> tag
        tag.start >= end -> tag.copy(start = tag.start + by, end = tag.end + by)
        else -> null
    }?.takeIf { it.stands(now) }
}

private fun BotTag.stands(text: CharSequence): Boolean =
    end <= text.length && text.substring(start, end) == "@${bot.mentionName}" && standsAlone(text, start, end)

/** The range of [before] that an edit replaced. The [caret] after it tells which of two equal names was deleted. */
private fun changed(before: CharSequence, now: CharSequence, caret: Int?): Pair<Int, Int> {
    val shorter = minOf(before.length, now.length)
    var head = 0
    while (head < shorter && before[head] == now[head]) head++
    var tail = 0
    while (tail < shorter - head && before[before.length - 1 - tail] == now[now.length - 1 - tail]) tail++
    if (caret == null || caret !in 0..now.length) return head to before.length - tail
    var after = 0
    while (after < minOf(now.length - caret, before.length) && before[before.length - 1 - after] == now[now.length - 1 - after]) after++
    var ahead = 0
    while (ahead < minOf(caret, before.length - after) && before[ahead] == now[ahead]) ahead++
    // As small an edit, ending at the caret: that is the one made.
    return if (ahead + after == head + tail) ahead to before.length - after else head to before.length - tail
}

/** Where a text names one of some names with `@`, and which. */
data class MentionSpan(val start: Int, val end: Int, val name: String)

/** Where [text] names one of [names], each time by the longest that fits, so a full name is not also its shorter start. */
fun mentionSpans(text: CharSequence, names: Collection<String>): List<MentionSpan> {
    val longestFirst = names.filter { it.isNotBlank() }.distinct().sortedByDescending { it.length }
    val spans = ArrayList<MentionSpan>()
    if (longestFirst.isEmpty()) return spans
    var at = text.indexOf('@')
    while (at >= 0) {
        val name = longestFirst.firstOrNull { text.startsWith(it, at + 1, ignoreCase = true) && standsAlone(text, at, at + 1 + it.length) }
        val end = if (name == null) at + 1 else at + 1 + name.length
        if (name != null) spans += MentionSpan(at, end, name)
        at = text.indexOf('@', end)
    }
    return spans
}

/**
 * Whether a mention from [start] to [end] is apart from the words around it. Chinese, Japanese and
 * Korean run straight on from a name ("@Writer你看下"), except from one that ends in them itself.
 */
private fun standsAlone(text: CharSequence, start: Int, end: Int): Boolean {
    if (start > 0 && text[start - 1].joins && !text[start - 1].isCjk) return false
    val next = text.getOrNull(end) ?: return true
    return !next.joins || (next.isCjk && !text[end - 1].isCjk)
}

private val Char.joins: Boolean get() = isLetterOrDigit() || this == '_' || this == '-' || isCjk

private val Char.isCjk: Boolean
    get() = this in '\u2E80'..'\u2FDF' || this in '\u3005'..'\u3007' || this in '\u3041'..'\u3096' || this in '\u309D'..'\u309F' ||
        this in '\u30A1'..'\u30FA' || this in '\u30FC'..'\u30FF' || this in '\u3131'..'\u318E' || this in '\u31F0'..'\u31FF' ||
        this in '\u3400'..'\u4DBF' || this in '\u4E00'..'\u9FFF' || this in '\u1100'..'\u11FF' || this in '\uAC00'..'\uD7AF' ||
        this in '\uF900'..'\uFAFF' || this in '\uFF66'..'\uFF9F'

/**
 * The [bots] a sent [text] names, each with where. A name two bots share stays plain text, as the
 * text alone does not say which was meant, and so does "everyone" in a [group], which names them all.
 */
fun namedBots(text: CharSequence, bots: Collection<ChatMember>, group: Boolean = false): List<BotTag> {
    if ('@' !in text) return emptyList()
    val byName = bots.groupBy { it.mentionName.lowercase() }
    // Shared names are looked for too, so that a shorter name does not take their place.
    return mentionSpans(text, byName.keys).mapNotNull { span ->
        val bot = byName.getValue(span.name).singleOrNull()
        if (bot == null || (group && span.name == EVERYONE)) null else BotTag(span.start, span.end, bot)
    }
}
