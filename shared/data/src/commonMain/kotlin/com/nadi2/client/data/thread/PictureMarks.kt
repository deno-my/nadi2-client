package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.hypot

/** A place on a picture as parts of its width and height, from 0 to 1, so it holds at any size. */
data class MarkPoint(val x: Float, val y: Float) {
    internal fun json(): JsonElement = JsonArray(listOf(JsonPrimitive(x), JsonPrimitive(y)))

    companion object {
        /** Where ([x], [y]) is in a picture shown [width] by [height], kept inside it. */
        fun at(x: Float, y: Float, width: Float, height: Float): MarkPoint = MarkPoint(share(x, width), share(y, height))

        private fun share(value: Float, size: Float) = (value / if (size > 0f) size else 1f).coerceIn(0f, 1f)
    }
}

/** What a mark is made with. */
enum class MarkTool { DRAW, BOX, PIN }

/** One mark on a picture: a line drawn by hand, a region, or a pin. */
sealed interface PictureMark {
    /** Where its number sits: the line's start, the region's top right corner, or the pin. */
    val anchor: MarkPoint

    data class Line(val points: List<MarkPoint>) : PictureMark {
        override val anchor: MarkPoint get() = points.firstOrNull() ?: MarkPoint(0f, 0f)
    }

    data class Box(val from: MarkPoint, val to: MarkPoint) : PictureMark {
        override val anchor: MarkPoint get() = MarkPoint(end.x, start.y)
        val start: MarkPoint get() = MarkPoint(minOf(from.x, to.x), minOf(from.y, to.y))
        val end: MarkPoint get() = MarkPoint(maxOf(from.x, to.x), maxOf(from.y, to.y))
    }

    data class Pin(val at: MarkPoint) : PictureMark {
        override val anchor: MarkPoint get() = at
    }

    /** The mark while it is drawn, moved on to [at]: a line gains a point, a region's far corner follows. */
    fun extended(at: MarkPoint): PictureMark = when (this) {
        is Box -> copy(to = at)
        is Pin -> this
        is Line -> {
            val last = points.lastOrNull()
            if (points.size >= MAX_POINTS || last != null && hypot(at.x - last.x, at.y - last.y) < STEP) this else Line(points + at)
        }
    }

    /** The mark once the finger or pointer lifts; null when it is too small to mean anything. */
    fun finished(): PictureMark? = when (this) {
        is Line -> takeIf { points.size >= 2 }
        is Box -> takeIf { abs(to.x - from.x) >= MIN_BOX && abs(to.y - from.y) >= MIN_BOX }
        is Pin -> this
    }

    /** As the server reads it. */
    fun json(): JsonObject = JsonObject(
        when (this) {
            is Line -> mapOf("kind" to JsonPrimitive("stroke"), "points" to JsonArray(points.map { it.json() }))
            is Box -> mapOf("kind" to JsonPrimitive("box"), "from" to from.json(), "to" to to.json())
            is Pin -> mapOf("kind" to JsonPrimitive("pin"), "at" to at.json())
        },
    )

    companion object {
        /** Points in one line. */
        const val MAX_POINTS = 500

        /** Points closer than this, as a part of the picture, add nothing to a line. */
        private const val STEP = 0.004f

        /** A region narrower than this either way was a tap or a straight line. */
        private const val MIN_BOX = 0.01f

        /** What [tool] begins at [at]. */
        fun begin(tool: MarkTool, at: MarkPoint): PictureMark = when (tool) {
            MarkTool.DRAW -> Line(listOf(at))
            MarkTool.BOX -> Box(at, at)
            MarkTool.PIN -> Pin(at)
        }
    }
}

/** Tells one mark from the others while their numbers change. It stays on the device. */
class MarkKey

/** A mark with what the person wrote about it. */
data class NotedMark(val mark: PictureMark, val note: String = "") {
    /** Stays the same when the note changes. Two marks that look and say the same are equal, but have keys of their own. */
    var key: MarkKey = MarkKey()
        private set

    internal fun withNote(note: String): NotedMark = copy(note = note).also { it.key = key }
}

/** The marks on one picture, in the order of their numbers from 1. */
data class PictureMarks(val all: List<NotedMark> = emptyList()) {
    val isEmpty: Boolean get() = all.isEmpty()
    val full: Boolean get() = all.size >= MAX
    val noted: Boolean get() = all.any { it.note.isNotBlank() }

    fun plus(mark: PictureMark): PictureMarks = if (full) this else PictureMarks(all + NotedMark(mark))

    /** Without the last mark and its note. */
    fun undone(): PictureMarks = PictureMarks(all.dropLast(1))

    /** Without the mark [key] and its note. The marks after it move up a number and keep their notes. */
    fun without(key: MarkKey): PictureMarks = PictureMarks(all.filterNot { it.key === key })

    fun withNote(index: Int, note: String): PictureMarks =
        PictureMarks(all.mapIndexed { i, mark -> if (i == index) mark.withNote(note.take(MAX_NOTE)) else mark })

    /** With [note] on the mark [key], whatever its number is now; the same when it is gone. */
    fun withNote(key: MarkKey, note: String): PictureMarks = withNote(all.indexOfFirst { it.key === key }, note)

    /** The message the notes make: each written one under its mark's number. */
    fun message(): String = all.withIndex().filter { it.value.note.isNotBlank() }.joinToString("\n") { (i, mark) -> "${i + 1}. ${mark.note.trim()}" }

    fun json(): JsonArray = JsonArray(all.map { it.mark.json() })

    companion object {
        const val MAX = 20
        const val MAX_NOTE = 500
    }
}

/** Whether marks can go on a picture of [mimeType]. A GIF may move, and marks are placed on one frame. */
fun canMark(mimeType: String): Boolean = isAttachmentImage(mimeType) && !mimeType.equals("image/gif", ignoreCase = true)

/** [text] for a group chat, where an `@` in a note must not call a bot. */
fun withoutMentions(text: String): String = text.replace("@", "@\u200B")
