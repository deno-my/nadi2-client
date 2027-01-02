package com.nadi2.client.data.artifacts

/**
 * The words of a text or Markdown file. [shown] is its start, as more gets slow to lay out, and [cut] says that it goes
 * on. [whole] is all of it, to copy, or null for a file over [MAX_BYTES].
 */
class FileWords private constructor(val shown: String, val cut: Boolean, val whole: String?) {
    companion object {
        /** The largest file that is read whole. */
        const val MAX_BYTES: Int = 2 * 1024 * 1024

        /** How much of a file to give [read]: one byte past [MAX_BYTES], which tells that there is more. */
        const val READ_BYTES: Int = MAX_BYTES + 1

        const val MAX_CHARS: Int = 100_000
        const val MAX_LINES: Int = 5_000

        /**
         * Reads the [start] of a file, its first [READ_BYTES] bytes or all of it when it is shorter. Null for one
         * that is no text. A byte that is not UTF-8 shows as a replacement character.
         */
        fun read(start: ByteArray): FileWords? {
            val text = start.decodeToString().removePrefix("\uFEFF")
            // No text has this one. A program, a picture, or text in UTF-16 is full of them.
            if ('\u0000' in text) return null
            var end = minOf(text.length, MAX_CHARS)
            var lines = 0
            for (at in 0 until end) if (text[at] == '\n' && ++lines == MAX_LINES) {
                end = at
                break
            }
            if (end < text.length && end > 0 && text[end - 1].isHighSurrogate()) end--
            val whole = start.size <= MAX_BYTES
            return FileWords(text.substring(0, end).replace("\r\n", "\n"), cut = !whole || end < text.length, whole = text.takeIf { whole })
        }
    }
}
