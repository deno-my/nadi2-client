package com.nadi2.client.data.point

/*
 * Which of the things at a place is picked, and what is said of it. It is the earlier desktop app's rule, so a
 * pick is the same thing in both. The reader has refused already what may not be read.
 */

/** The kinds of things the server knows. */
enum class PointRole { MESSAGE, CELL, ROW, PARAGRAPH, EVENT, HEADING, LINK, CONTROL, TEXT, IMAGE, REGION }

/** What a bot gets of a picked thing, within the server's limits. Without [text] there is nothing to read in it, only to see. */
data class PointSource(
    val app: String,
    val role: PointRole,
    val label: String,
    val text: String? = null,
    /** The text of what it is in, such as the row of a cell. */
    val context: String? = null,
    val windowTitle: String? = null,
    val pageTitle: String? = null,
    val pageUrl: String? = null,
) {
    /** Without the texts, which are of the person's screen, so that none is ever in a log or an error report. */
    override fun toString() = "PointSource($role)"
}

/** A thing that can be picked, and the [box] around it. */
data class PointPick(val source: PointSource, val box: ScreenBox, val processId: Long) {
    fun isSameThing(other: PointPick) = processId == other.processId && box == other.box
}

private const val MOST_APP = 80
private const val MOST_LABEL = 160
private const val MOST_TEXT = 4_000
private const val MOST_CONTEXT = 2_000
private const val MOST_TITLE = 200
private const val MOST_URL = 2_048

/** A box with more of the window than this is a pane, not a thing in it. */
private const val PANE_SHARE = 0.6

/** A row, a button and the like with more of the window than this only hold the thing. */
private const val HOLDER_SHARE = 0.25
private const val WHOLE_WINDOW = 0.95

private val ROLES = listOf(
    PointRole.CELL to Regex("^(ax)?cell$|^(table ?|grid ?)cell$|^dataitem$|^(table )?(column|row) ?header$"),
    PointRole.ROW to Regex("^(ax)?row$|^table ?row$|^tree ?item$|^axoutlinerow$"),
    PointRole.MESSAGE to Regex("^article$|^list ?item$|^axlistitem$|^comment$"),
    PointRole.EVENT to Regex("^calendar ?event$|^event$"),
    PointRole.HEADING to Regex("^(ax)?heading$|^header$"),
    PointRole.PARAGRAPH to Regex("^paragraph$|^section$|^document ?text$|^axtextarea$|^block ?quote$"),
    PointRole.LINK to Regex("^(ax)?link$|^hyperlink$"),
    PointRole.IMAGE to Regex("^(ax)?image$|^graphic$|^figure$"),
    PointRole.CONTROL to Regex("button|check ?box|radio|menu ?item|combo ?box|slider|tab$|switch"),
)

internal fun pointRole(role: String): PointRole {
    val words = role.trim().lowercase().replace(Regex("[_-]+"), " ")
    return ROLES.firstOrNull { (_, pattern) -> pattern.containsMatchIn(words) }?.first ?: PointRole.TEXT
}

/** What says something of the thing inside it. */
private val SURROUNDINGS = setOf(PointRole.MESSAGE, PointRole.CELL, PointRole.ROW, PointRole.PARAGRAPH, PointRole.EVENT)

/** What may be only a part of the thing the person means. */
private val PARTS = setOf(PointRole.TEXT, PointRole.HEADING, PointRole.PARAGRAPH, PointRole.IMAGE)
private val HOLDERS = setOf(PointRole.MESSAGE, PointRole.CELL, PointRole.ROW, PointRole.EVENT, PointRole.LINK, PointRole.CONTROL)

private class Meant(val element: PointedElement, val box: ScreenBox, val text: String, val around: String?)

/** What the person means at [place]: the thing itself, the cell, row or button it is part of, or the window where nothing can be read. */
fun pickAt(at: PointedAt, place: ScreenPlace): PointPick {
    val app = at.app.oneLine().ifEmpty { "App" }.start(MOST_APP)
    val title = at.windowTitle.oneLine().takeIf { it.isNotEmpty() }
    val pageTitle = at.pageTitle?.start(MOST_TITLE)
    // Half an address leads nowhere.
    val pageUrl = at.pageUrl?.takeIf { it.length <= MOST_URL }
    val meant = meantAt(at, place)
    if (meant != null) return PointPick(
        PointSource(
            app, pointRole(meant.element.role), short(meant.text, MOST_LABEL), meant.text.start(MOST_TEXT),
            context = meant.around?.start(MOST_CONTEXT),
            windowTitle = title?.takeIf { it != app && (at.pageTitle.isNullOrEmpty() || at.pageTitle !in it) }?.start(MOST_TITLE),
            pageTitle = pageTitle, pageUrl = pageUrl,
        ),
        meant.box, at.processId,
    )
    val pane = at.elements.firstNotNullOfOrNull { element -> element.box?.within(at.window)?.takeIf { place in it }?.let { element to it } }
        ?.takeIf { (_, box) -> box.area < at.window.area * WHOLE_WINDOW }
    val label = pane?.first?.name?.oneLine()?.ifEmpty { null } ?: title ?: app
    return PointPick(PointSource(app, PointRole.REGION, short(label, MOST_LABEL), pageTitle = pageTitle, pageUrl = pageUrl), pane?.second ?: at.window, at.processId)
}

private fun meantAt(at: PointedAt, place: ScreenPlace): Meant? {
    val around = at.elements.filter { it.box != null && it.box.area > 0 && place in it.box }
    if (around.isEmpty()) return null
    fun area(index: Int) = around.getOrNull(index)?.box?.area ?: 0
    val most = at.window.area * PANE_SHARE
    val roles = around.map { pointRole(it.role) }
    val nearest = roles.indexOfFirst { it !in PARTS }
    val holds = nearest >= 0 && roles[nearest] in HOLDERS && area(nearest) <= at.window.area * HOLDER_SHARE
    val paragraph = roles.take(if (nearest < 0) roles.size else nearest).withIndex().indexOfFirst { (index, role) -> role == PointRole.PARAGRAPH && area(index) <= most }
    val index = if (holds) nearest else maxOf(paragraph, 0)
    if (area(index) > most) return null
    val element = around[index]
    val box = element.box?.within(at.window)?.takeIf { place in it } ?: return null
    // A cell without words of its own has those of the thing in it.
    val first = at.elements.first()
    val text = element.text.ifEmpty { if (first.box?.contains(place) == true) first.text else "" }.ifEmpty { return null }
    val outer = around.getOrNull(index + 1)?.takeIf { area(index + 1) <= most && pointRole(it.role) in SURROUNDINGS }
    return Meant(element, box, text, outer?.text?.takeIf { it.isNotEmpty() && it != text })
}

private val PointedElement.text: String get() = listOf(name, value, description).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")

private fun String.oneLine() = replace(Regex("\\s+"), " ").trim()

/** The start of a text, without half of a character that takes two. */
private fun String.start(most: Int): String = if (length <= most) this else take(if (this[most - 1].isHighSurrogate()) most - 1 else most)

/** A text on one line, cut between words where it can be. */
private fun short(text: String, most: Int): String {
    val line = text.oneLine()
    if (line.length <= most) return line
    val cut = line.start(most - 1)
    val space = cut.lastIndexOf(' ')
    return (if (space > most / 2) cut.take(space) else cut) + "\u2026"
}

private const val SHOWN_WORDS = 4
private const val SHOWN_LETTERS = 36

/** The start of the label, for beside the outline. */
val PointSource.shownLabel: String
    get() {
        val start = label.split(' ').take(SHOWN_WORDS).joinToString(" ").start(SHOWN_LETTERS).trimEnd()
        return if (start.length < label.length) start.removeSuffix("\u2026") + "\u2026" else start
    }
