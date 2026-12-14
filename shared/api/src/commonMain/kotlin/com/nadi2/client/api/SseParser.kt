package com.nadi2.client.api

/** One Server-Sent Event: its type (`message` when the stream names none) and its data. */
data class SseEvent(
    val event: String,
    val data: String,
    val id: String? = null,
    val retryMillis: Long? = null,
)

/**
 * Turns the lines of a `text/event-stream` body into [SseEvent]s, following the WHATWG
 * event-stream rules: `field: value` lines build an event, a blank line sends it, lines starting
 * with `:` are comments (keep-alives), and several `data` lines join with a newline.
 *
 * Feed it one line at a time without the line ending.
 */
class SseParser {
    private var event: String? = null
    private val data = StringBuilder()
    private var hasData = false
    private var lastEventId: String? = null
    private var retryMillis: Long? = null

    /** Reads one line and returns the event it completes, if any. */
    fun feed(line: String): SseEvent? {
        if (line.isEmpty()) return dispatch()
        if (line.startsWith(':')) return null
        val colon = line.indexOf(':')
        val field = if (colon < 0) line else line.substring(0, colon)
        var value = if (colon < 0) "" else line.substring(colon + 1)
        if (value.startsWith(' ')) value = value.substring(1)
        when (field) {
            "event" -> event = value
            "data" -> {
                if (hasData) data.append('\n')
                data.append(value)
                hasData = true
            }
            "id" -> if ('\u0000' !in value) lastEventId = value
            "retry" -> if (value.isNotEmpty() && value.all { it.isDigit() }) retryMillis = value.toLongOrNull()
        }
        return null
    }

    private fun dispatch(): SseEvent? {
        // An event with neither data nor a type is nothing; oRPC's `done` may come without data.
        val result = if (hasData || event != null) {
            SseEvent(event?.ifEmpty { null } ?: "message", data.toString(), lastEventId, retryMillis)
        } else {
            null
        }
        event = null
        data.clear()
        hasData = false
        return result
    }
}
